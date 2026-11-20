package mvsedit.io.disk;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Journal append-only delle righe modificate di un EDIT su disco.
 *
 * <p>Il file originale non viene mai toccato mentre si edita: il testo delle
 * righe che non stanno piu' in memoria viene scritto qui, in UTF-16BE (senza
 * perdita per qualunque {@code char} Java). Un record e' composto da
 * {@code long id}, {@code int byteLength} e dai byte del testo; la posizione
 * del payload viene conservata dalla cella che l'ha scritto e riletta a
 * accesso casuale.
 *
 * <p>Ogni record e' cifrato con AES-128-GCM e una chiave casuale di sessione:
 * il testo utente non resta mai in chiaro su disco, nemmeno se il processo
 * termina senza {@link #close()} (crash, kill) e il journal resta fino alla
 * pulizia successiva. L'header in chiaro ({@code id} e lunghezza) fa da AAD,
 * quindi un record spostato o alterato non supera la verifica del tag. La nonce
 * (12 byte) e' derivata dall'offset del record: il journal e' append-only e
 * viene troncato all'apertura con una chiave nuova, quindi non viene mai
 * riusata e non serve salvarla.
 *
 * <p>Il journal non e' un meccanismo di recovery: alla chiusura del buffer
 * viene cancellato. Serve solo a tenere la memoria dell'editor proporzionale
 * al testo <b>modificato</b>, non alla dimensione del file.
 *
 * <p>Sicuro per uso single-thread (l'editor modifica sull'EDT). Gli errori di
 * I/O non interrompono l'editing: il testo resta in memoria e il journal viene
 * considerato non disponibile (vedi {@link #available()}).
 */
final class RowJournal implements AutoCloseable {
  /** Tetto di default: oltre, il testo resta in memoria invece di finire su disco. */
  static final long DEFAULT_CAP = 512L * 1024 * 1024;

  /** Header in chiaro: {@code long id} + {@code int byteLength}. Fa anche da AAD. */
  private static final int HEADER = 12;
  /** Tag di autenticazione GCM: 128 bit. */
  private static final int TAG = 16;
  /** Nonce GCM: 4 byte fissi + 8 byte di offset. */
  private static final int NONCE = 12;
  /** Permessi della cartella di swap e del journal. */
  private static final String DIR_PERMS = "rwx------";
  private static final String FILE_PERMS = "rw-------";

  private final Path file;
  private final long cap;
  private final byte[] key;
  private final SecretKeySpec keySpec;
  private final Cipher enc;
  private final Cipher dec;
  private FileChannel out;
  private FileChannel in; // canale di lettura, aperto alla prima read
  private long written;
  private int lastPayloadLen;
  private boolean broken;
  private boolean closed;

  private RowJournal(Path file, long cap, byte[] key) {
    this.file = file;
    this.cap = Math.max(0, cap);
    this.key = key;
    this.keySpec = new SecretKeySpec(key, "AES");
    Cipher e = null;
    Cipher d = null;
    try {
      e = Cipher.getInstance("AES/GCM/NoPadding");
      d = Cipher.getInstance("AES/GCM/NoPadding");
    } catch (GeneralSecurityException ignored) {
      // piattaforma senza AES/GCM: il journal resta inutilizzabile, si continua in memoria
    }
    this.enc = e;
    this.dec = d;
  }

  /** Apre (o crea) {@code file}; {@code cap} e' il massimo numero di byte scritti. */
  static RowJournal open(Path file, long cap) throws IOException {
    if (file.getParent() != null) {
      Files.createDirectories(file.getParent());
      secureDir(file.getParent());
    }
    createExclusive(file);
    return openExisting(file, cap);
  }

  /**
   * Crea il journal in {@code dir} con un nome nuovo ({@code edit-<pid>-*.jrnl},
   * pattern riconosciuto da {@code DiskEditSession.cleanStaleJournals}) e lo
   * apre in scrittura. Nella cartella condivisa di sistema un nome costruito a
   * mano sarebbe prevedibile: {@link Files#createTempFile} crea il file con
   * {@code O_EXCL} e un nome casuale, quindi nessun altro puo' preparare in
   * anticipo un file o un symlink con quel nome.
   */
  static RowJournal create(Path dir, long cap) throws IOException {
    Files.createDirectories(dir);
    secureDir(dir);
    String prefix = "edit-" + ProcessHandle.current().pid() + "-";
    Path f;
    try {
      f = Files.createTempFile(dir, prefix, ".jrnl", posix(FILE_PERMS));
    } catch (UnsupportedOperationException e) {
      f = Files.createTempFile(dir, prefix, ".jrnl");
    }
    secureFile(f);
    return openExisting(f, cap);
  }

  /** Crea {@code file} se manca (esclusivo), poi lascia 0600. */
  private static void createExclusive(Path file) throws IOException {
    try {
      Files.createFile(file, posix(FILE_PERMS));
    } catch (java.nio.file.FileAlreadyExistsException e) {
      // gia' presente: viene troncato dall'apertura
    } catch (UnsupportedOperationException e) {
      try {
        Files.createFile(file);
      } catch (java.nio.file.FileAlreadyExistsException ignored) { /* idem */ }
    }
  }

  /** Apre un file gia' creato, troncandolo; richiude la chiave se l'apertura fallisce. */
  private static RowJournal openExisting(Path file, long cap) throws IOException {
    byte[] key = new byte[16];
    new SecureRandom().nextBytes(key);
    RowJournal j = new RowJournal(file, cap, key);
    try {
      j.out = FileChannel.open(file,
          java.util.EnumSet.of(StandardOpenOption.TRUNCATE_EXISTING,
              StandardOpenOption.WRITE));
    } catch (UnsupportedOperationException | IllegalArgumentException e) {
      // Windows o FS senza permessi POSIX: permessi di default del sistema
      j.out = FileChannel.open(file, StandardOpenOption.TRUNCATE_EXISTING,
          StandardOpenOption.WRITE);
    }
    secureFile(file);
    return j;
  }

  /** True finche' si puo' ancora scrivere (c'e' spazio nel cap e nessun errore). */
  boolean available() {
    return !closed && !broken && out != null && enc != null && dec != null;
  }

  /** True quando il cap e' stato raggiunto: si smette di spostare testo su disco. */
  boolean full() { return written >= cap; }

  long written() { return written; }

  /** Lunghezza (byte UTF-16BE) del testo dell'ultima {@link #write}. */
  int lastPayloadLen() { return lastPayloadLen; }

  /**
   * Scrive una riga e restituisce l'offset del payload, oppure -1 quando il
   * journal non e' piu' utilizzabile (cap raggiunto o errore di I/O): in quel
   * caso il chiamante tiene il testo in memoria.
   */
  long write(long id, String text) {
    if (!available()) return -1;
    String t = text == null ? "" : text;
    byte[] payload = t.getBytes(StandardCharsets.UTF_16BE);
    long need = HEADER + payload.length + TAG;
    if (written + need > cap) return -1;
    ByteBuffer head = ByteBuffer.allocate(HEADER);
    head.putLong(id).putInt(payload.length);
    byte[] aad = head.array();
    long pos = written;
    try {
      byte[] ct = cipher(Cipher.ENCRYPT_MODE, nonce(pos), aad, payload);
      if (ct.length != payload.length + TAG) throw new GeneralSecurityException("bad tag length");
      ByteBuffer rec = ByteBuffer.allocate(HEADER + ct.length);
      rec.put(aad).put(ct);
      rec.flip();
      writeFully(rec);
      written += need;
      lastPayloadLen = payload.length;
      return pos + HEADER; // offset del solo testo (cifrato+tag in coda)
    } catch (IOException | GeneralSecurityException e) {
      broken = true;
      closeQuietly();
      return -1;
    }
  }

  /** Rilegge il testo scritto a {@code offset} (lunghezza in byte UTF-16BE). */
  String read(long offset, int byteLength) {
    if (offset < HEADER || byteLength < 0 || byteLength > (1 << 30)) return null;
    long pos = offset - HEADER;
    int total = HEADER + byteLength + TAG;
    if (pos < 0 || pos + total > written) return null;
    FileChannel src = reader();
    if (src == null) return null;
    try {
      ByteBuffer b = ByteBuffer.allocate(total);
      long p = pos;
      while (b.hasRemaining()) {
        int r = src.read(b, p);
        if (r <= 0) break;
        p += r;
      }
      if (b.position() != total) return null; // record troncato: dato perso
      b.flip();
      byte[] aad = new byte[HEADER];
      b.get(aad);
      if (ByteBuffer.wrap(aad).getInt(8) != byteLength) return null;
      byte[] ct = new byte[byteLength + TAG];
      b.get(ct);
      byte[] pt = cipher(Cipher.DECRYPT_MODE, nonce(pos), aad, ct);
      if (pt.length != byteLength) return null;
      return new String(pt, StandardCharsets.UTF_16BE);
    } catch (AEADBadTagException e) {
      return null; // dato alterato o chiave sbagliata: come record troncato
    } catch (IOException | GeneralSecurityException e) {
      return null;
    }
  }

  /** Cifra o decifra un record con la nonce GCM del suo offset. */
  private byte[] cipher(int mode, byte[] nonce, byte[] aad, byte[] data)
      throws GeneralSecurityException {
    Cipher c = mode == Cipher.ENCRYPT_MODE ? enc : dec;
    if (c == null) throw new GeneralSecurityException("AES/GCM not available");
    c.init(mode, keySpec, new GCMParameterSpec(TAG * 8, nonce));
    c.updateAAD(aad);
    return c.doFinal(data);
  }

  /** Nonce di 12 byte: 4 byte fissi + gli 8 byte dell'offset (big-endian). */
  private static byte[] nonce(long pos) {
    byte[] n = new byte[NONCE];
    for (int i = NONCE - 1; i >= 4; i--) {
      n[i] = (byte) pos;
      pos >>>= 8;
    }
    return n;
  }

  private FileChannel reader() {
    if (in != null) return in;
    if (closed || out == null) return null;
    try {
      in = FileChannel.open(file, StandardOpenOption.READ);
    } catch (IOException e) {
      return null;
    }
    return in;
  }

  private void writeFully(ByteBuffer b) throws IOException {
    while (b.hasRemaining()) out.write(b);
  }

  private static FileAttribute<?> posix(String perms) {
    return PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(perms));
  }

  /** Crea (o riallinea) la cartella di swap con permessi 0700, se il FS li supporta. */
  static void secureDir(Path dir) {
    if (dir == null) return;
    try {
      Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString(DIR_PERMS));
    } catch (IOException | RuntimeException ignored) { /* Windows o FS senza POSIX */ }
  }

  /** Riallinea il journal a 0600 (l'attributo alla creazione si applica solo ai file nuovi). */
  private static void secureFile(Path f) {
    try {
      Files.setPosixFilePermissions(f, PosixFilePermissions.fromString(FILE_PERMS));
    } catch (IOException | RuntimeException ignored) { /* idem */ }
  }

  private void closeQuietly() {
    FileChannel c = out;
    out = null;
    if (c != null) {
      try { c.close(); } catch (IOException ignored) { /* best effort */ }
    }
    FileChannel r = in;
    in = null;
    if (r != null) {
      try { r.close(); } catch (IOException ignored) { /* best effort */ }
    }
  }

  @Override public void close() {
    if (closed) return;
    closed = true;
    closeQuietly();
    Arrays.fill(key, (byte) 0); // best effort: SecretKeySpec ha una sua copia
    try { Files.deleteIfExists(file); } catch (IOException ignored) { /* best effort */ }
  }

  Path path() { return file; }
}
