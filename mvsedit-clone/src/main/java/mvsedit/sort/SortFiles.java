package mvsedit.sort;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

/**
 * File temporanei del merge esterno del SORT.
 *
 * <p>I run e l'ordine finale non contengono testo in chiaro: ogni record e'
 * cifrato con AES-128-GCM e una chiave casuale di sessione, come il
 * {@code RowJournal} dell'EDIT su disco. La nonce (12 byte) e' l'offset del
 * record nel file: i file sono solo append (o a pagine fisse) e vengono
 * cancellati alla chiusura, quindi una nonce non viene mai riusata. L'header in
 * chiaro (lunghezza del record, oppure indice di pagina) fa da AAD.
 *
 * <p>I file si chiamano {@code sort-<pid>-<random>.run} / {@code .ord} nella
 * cartella di swap: un nome costruito a mano sarebbe prevedibile in una
 * cartella condivisa, quindi la creazione usa {@link Files#createTempFile}
 * ({@code O_EXCL}). I file di processi morti vengono rimossi all'apertura.
 *
 * <p>Headless-testabile: nessuna dipendenza da Swing o dal buffer.
 */
public final class SortFiles {
  /** Tag GCM: 128 bit. */
  public static final int TAG = 16;
  /** Nonce GCM: 12 byte. */
  public static final int NONCE = 12;

  private static final String DIR_PERMS = "rwx------";
  private static final String FILE_PERMS = "rw-------";

  private SortFiles() {}

  /** Crea un file temporaneo {@code sort-<pid>-*.suffix} nella cartella di swap. */
  public static Path create(Path dir, String suffix) throws IOException {
    Files.createDirectories(dir);
    secureDir(dir);
    String prefix = "sort-" + ProcessHandle.current().pid() + "-";
    Path f;
    try {
      f = Files.createTempFile(dir, prefix, "." + suffix, posix(FILE_PERMS));
    } catch (UnsupportedOperationException e) {
      f = Files.createTempFile(dir, prefix, "." + suffix);
    }
    secureFile(f);
    return f;
  }

  /** Chiave AES casuale di 16 byte per un file. */
  public static byte[] newKey() {
    byte[] key = new byte[16];
    new SecureRandom().nextBytes(key);
    return key;
  }

  /** Cifra o decifra un blocco con la nonce e l'AAD indicati. */
  public static byte[] cipher(byte[] key, int mode, byte[] nonce, byte[] aad, byte[] data)
      throws GeneralSecurityException {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG * 8, nonce));
    c.updateAAD(aad);
    return c.doFinal(data);
  }

  /** Nonce di 12 byte: 4 byte fissi + gli 8 byte dell'offset (big-endian). */
  public static byte[] nonce(long pos) {
    byte[] n = new byte[NONCE];
    for (int i = NONCE - 1; i >= 4; i--) {
      n[i] = (byte) pos;
      pos >>>= 8;
    }
    return n;
  }

  /** AAD di 8 byte: l'indice di pagina dell'order store. */
  public static byte[] pageAad(long page) {
    return ByteBuffer.allocate(8).putLong(page).array();
  }

  /** Riallinea la cartella di swap a 0700, se il filesystem lo supporta. */
  public static void secureDir(Path dir) {
    if (dir == null) return;
    try {
      Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString(DIR_PERMS));
    } catch (IOException | RuntimeException ignored) { /* Windows o FS senza POSIX */ }
  }

  /** Riallinea il file a 0600. */
  public static void secureFile(Path f) {
    try {
      Files.setPosixFilePermissions(f, PosixFilePermissions.fromString(FILE_PERMS));
    } catch (IOException | RuntimeException ignored) { /* idem */ }
  }

  public static void deleteQuietly(Path p) {
    if (p == null) return;
    try { Files.deleteIfExists(p); } catch (IOException | RuntimeException ignored) { /* best effort */ }
  }

  /** Apre il canale di scrittura (crea il file se serve). */
  public static FileChannel openWrite(Path file) throws IOException {
    FileChannel c;
    try {
      c = FileChannel.open(file, StandardOpenOption.WRITE,
          StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.CREATE);
    } catch (UnsupportedOperationException | IllegalArgumentException e) {
      c = FileChannel.open(file, StandardOpenOption.WRITE,
          StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.CREATE);
    }
    secureFile(file);
    return c;
  }

  /** Cancella i run e gli order store rimasti da processi morti. */
  public static void cleanStale(Path dir) {
    if (dir == null) return;
    String[] patterns = {"sort-*.run", "sort-*.ord"};
    for (String pattern : patterns) {
      try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, pattern)) {
        long me = ProcessHandle.current().pid();
        for (Path p : ds) {
          String n = p.getFileName().toString();
          int dash = n.indexOf('-');
          int dash2 = dash < 0 ? -1 : n.indexOf('-', dash + 1);
          if (dash2 < 0) continue;
          try {
            long pid = Long.parseLong(n.substring(dash + 1, dash2));
            if (pid != me && !ProcessHandle.of(pid).isPresent()) deleteQuietly(p);
          } catch (NumberFormatException ignored) { /* nome non nostro */ }
        }
      } catch (IOException | RuntimeException ignored) { /* best effort */ }
    }
  }

  private static FileAttribute<?> posix(String perms) {
    return PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(perms));
  }
}
