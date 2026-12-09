package mvsedit.sort;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * Un run del merge esterno: righe gia' ordinate, cifrate, lette in streaming.
 *
 * <p>Il file e' una sequenza di blocchi {@code [int len][ciphertext + tag]};
 * ogni blocco contiene molti record e viene cifrato con AES-128-GCM (nonce =
 * offset del blocco, AAD = la lunghezza in chiaro). Il payload di un record e'
 * {@code varint(pos)} seguito, quando il run conserva le chiavi, da un
 * {@code varint(len)} e dai valori varint di ogni campo. Raggruppare i record
 * in blocchi amortizza il costo di inizializzazione della cifratura: un sort da
 * milioni di righe resta veloce.
 *
 * <p>{@code pos} e' la posizione locale nel range (0..n-1): con le chiavi nel
 * run il merge non rilegge il testo; senza chiavi (file troppo grandi) il merge
 * le ricalcola dal buffer tramite
 * {@link mvsedit.primary.ExternalSort.Rows ExternalSort.Rows}.
 */
public final class SortRun implements AutoCloseable {
  /** Dimensione del blocco in chiaro (molti record per cifratura). */
  static final int BLOCK_BYTES = 64 * 1024;

  private final Path file;
  private final byte[] key;
  private final int fieldCount;
  private final boolean withKeys;
  private FileChannel out;
  private FileChannel in;
  private long written;
  private final ByteArrayOutputStream page = new ByteArrayOutputStream(BLOCK_BYTES + 1024);
  private boolean closed;

  private SortRun(Path file, byte[] key, int fieldCount, boolean withKeys) {
    this.file = file;
    this.key = key;
    this.fieldCount = fieldCount;
    this.withKeys = withKeys;
  }

  /** Crea un run vuoto; {@code fieldCount} e' il numero di campi di SORT. */
  public static SortRun create(Path dir, int fieldCount, boolean withKeys) throws IOException {
    Path f = SortFiles.create(dir, "run");
    SortRun r = new SortRun(f, SortFiles.newKey(), fieldCount, withKeys);
    try {
      r.out = SortFiles.openWrite(f);
    } catch (IOException e) {
      SortFiles.deleteQuietly(f);
      throw e;
    }
    return r;
  }

  public Path path() { return file; }

  public boolean hasKeys() { return withKeys; }

  public long bytes() { return written + page.size(); }

  /** Aggiunge una riga (indici crescenti di posizione non necessari: il run e' gia' ordinato). */
  public void write(int pos, int[][] keys) throws IOException {
    if (out == null || closed) throw new IOException("run not writable");
    byte[] rec = encode(pos, keys);
    if (page.size() > 0 && page.size() + rec.length > BLOCK_BYTES) flush();
    if (rec.length > BLOCK_BYTES) {
      // record enorme: lo si scrive da solo in un blocco dedicato
      page.write(rec, 0, rec.length);
      flush();
    } else {
      page.write(rec, 0, rec.length);
    }
  }

  /**
   * Chiude la scrittura. Il canale di lettura non viene aperto qui: un SORT
   * esterno puo' creare migliaia di run e tenerli aperti tutti insieme
   * esaurirebbe i descrittori di file. {@link #cursor()} lo apre al momento
   * del merge, quando i run di un gruppo sono al massimo
   * {@code ExternalSort.MAX_FANIN}.
   */
  public void finishWriting() throws IOException {
    if (out == null) return;
    flush();
    out.close();
    out = null;
  }

  private void flush() throws IOException {
    if (page.size() == 0) return;
    byte[] plain = page.toByteArray();
    page.reset();
    byte[] aad = ByteBuffer.allocate(4).putInt(plain.length).array();
    long pos = written;
    try {
      byte[] ct = SortFiles.cipher(key, Cipher.ENCRYPT_MODE,
          SortFiles.nonce(pos), aad, plain);
      ByteBuffer block = ByteBuffer.allocate(4 + ct.length);
      block.put(aad).put(ct).flip();
      while (block.hasRemaining()) out.write(block);
      written += 4L + ct.length;
    } catch (GeneralSecurityException e) {
      throw new IOException("sort run encryption failed", e);
    }
  }

  /** Cursore di lettura sequenziale; va chiuso. */
  public Cursor cursor() throws IOException {
    if (out != null) finishWriting();
    if (closed) throw new IOException("sort run closed");
    if (in == null || !in.isOpen())
      in = FileChannel.open(file, StandardOpenOption.READ);
    return new Cursor(in, key, fieldCount, withKeys, written);
  }

  private byte[] encode(int pos, int[][] keys) {
    ByteArrayOutputStream b = new ByteArrayOutputStream(64);
    putVarint(b, pos);
    if (withKeys) {
      int fields = Math.min(fieldCount, keys == null ? 0 : keys.length);
      for (int f = 0; f < fields; f++) {
        int[] k = keys[f] == null ? new int[0] : keys[f];
        putVarint(b, k.length);
        for (int v : k) putVarint(b, v);
      }
      // campi mancanti: chiave vuota, cosi' il merge resta allineato
      for (int f = fields; f < fieldCount; f++) putVarint(b, 0);
    }
    return b.toByteArray();
  }

  static void putVarint(ByteArrayOutputStream b, int value) {
    int v = value;
    while ((v & ~0x7F) != 0) {
      b.write((v & 0x7F) | 0x80);
      v >>>= 7;
    }
    b.write(v);
  }

  static int getVarint(ByteBuffer b) {
    int v = 0, shift = 0;
    while (b.hasRemaining()) {
      int x = b.get() & 0xFF;
      v |= (x & 0x7F) << shift;
      if ((x & 0x80) == 0) return v;
      shift += 7;
      if (shift > 28) return v; // varint corrotto: valore parziale
    }
    return v;
  }

  @Override public void close() {
    if (closed) return;
    closed = true;
    if (out != null) {
      try { out.close(); } catch (IOException ignored) { /* best effort */ }
      out = null;
    }
    if (in != null) {
      try { in.close(); } catch (IOException ignored) { /* best effort */ }
      in = null;
    }
    Arrays.fill(key, (byte) 0);
    SortFiles.deleteQuietly(file);
  }

  /** Il record letto dal cursore. */
  public static final class Record {
    public int pos;
    public int[][] keys; // null quando il run non conserva le chiavi
  }

  /** Lettura sequenziale di un run (un blocco alla volta). */
  public static final class Cursor implements AutoCloseable {
    private final FileChannel in;
    private final byte[] key;
    private final int fieldCount;
    private final boolean withKeys;
    private final long end;
    private long offset;
    private ByteBuffer page = ByteBuffer.allocate(0);
    private boolean eof;
    private boolean broken;

    Cursor(FileChannel in, byte[] key, int fieldCount, boolean withKeys, long end) {
      this.in = in;
      this.key = key;
      this.fieldCount = fieldCount;
      this.withKeys = withKeys;
      this.end = end;
    }

    /** Prossimo record, oppure null a fine run (o su un blocco illeggibile). */
    public Record next() throws IOException {
      while (!page.hasRemaining()) {
        if (eof || !load()) return null;
      }
      Record r = new Record();
      r.pos = SortRun.getVarint(page);
      if (withKeys) {
        r.keys = new int[fieldCount][];
        for (int f = 0; f < fieldCount; f++) {
          int n = SortRun.getVarint(page);
          if (n < 0 || n > page.remaining()) { broken = true; return null; }
          int[] k = new int[n];
          for (int i = 0; i < n; i++) k[i] = SortRun.getVarint(page);
          r.keys[f] = k;
        }
      }
      return r;
    }

    private boolean load() throws IOException {
      if (offset >= end) { eof = true; return false; }
      ByteBuffer head = ByteBuffer.allocate(4);
      while (head.hasRemaining()) {
        int n = in.read(head, offset + head.position());
        if (n <= 0) { eof = true; return false; }
      }
      head.flip();
      int len = head.getInt();
      if (len < 0 || len > (1 << 30)) { broken = true; eof = true; return false; }
      long blockPos = offset;
      int total = 4 + len + SortFiles.TAG;
      ByteBuffer block = ByteBuffer.allocate(total);
      long p = offset;
      while (block.hasRemaining()) {
        int n = in.read(block, p);
        if (n <= 0) break;
        p += n;
      }
      if (block.position() != total) { broken = true; eof = true; return false; }
      block.flip();
      byte[] aad = new byte[4];
      block.get(aad);
      byte[] ct = new byte[len + SortFiles.TAG];
      block.get(ct);
      try {
        byte[] pt = SortFiles.cipher(key, Cipher.DECRYPT_MODE,
            SortFiles.nonce(blockPos), aad, ct);
        if (pt.length != len) { broken = true; eof = true; return false; }
        page = ByteBuffer.wrap(pt);
      } catch (AEADBadTagException e) {
        broken = true; eof = true; return false;
      } catch (GeneralSecurityException e) {
        broken = true; eof = true; return false;
      }
      offset += total;
      return true;
    }

    public boolean isBroken() { return broken; }

    @Override public void close() { /* il canale appartiene al run */ }
  }
}
