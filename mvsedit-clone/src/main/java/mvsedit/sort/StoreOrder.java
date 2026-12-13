package mvsedit.sort;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Permutazione su disco: pagine di {@value #PAGE_INTS} interi cifrate con
 * AES-128-GCM, lette a richiesta con una cache LRU limitata.
 *
 * <p>Serve quando l'ordine non sta nel budget di memoria (file da decine di
 * milioni di righe). Ogni pagina e' un record a lunghezza fissa: nonce = offset
 * della pagina, AAD = indice di pagina, quindi una pagina spostata non supera
 * la verifica del tag. L'ultima pagina e' completata con -1. La cache evita di
 * decifrare la stessa pagina a ogni riga dipinta, senza legare la memoria alla
 * dimensione del file.
 */
public final class StoreOrder implements Order {
  /** Interi per pagina: 4 KiB di plaintext. */
  public static final int PAGE_INTS = 1024;
  static final int PAGE_BYTES = PAGE_INTS * 4;
  /** Pagine in cache (256 KiB al massimo). */
  static final int CACHE_PAGES = 64;

  private final Path file;
  private final byte[] key;
  private final int size;
  private final long recordBytes = PAGE_BYTES + SortFiles.TAG;
  private FileChannel in;
  private final Map<Integer, int[]> cache = new LinkedHashMap<Integer, int[]>(16, 0.75f, true) {
    @Override protected boolean removeEldestEntry(Map.Entry<Integer, int[]> e) {
      return size() > CACHE_PAGES;
    }
  };
  private boolean closed;

  private StoreOrder(Path file, byte[] key, int size) {
    this.file = file;
    this.key = key;
    this.size = size;
  }

  @Override public int size() { return size; }

  @Override public boolean isStored() { return true; }

  @Override public long memoryBytes() { return (long) cache.size() * PAGE_BYTES; }

  @Override public int get(int index) {
    if (index < 0 || index >= size || closed) return -1;
    int page = index / PAGE_INTS;
    int[] ints = cache.get(page);
    if (ints == null) {
      ints = readPage(page);
      if (ints == null) return -1;
      cache.put(page, ints);
    }
    return ints[index % PAGE_INTS];
  }

  @Override public int indexOf(int value) {
    if (closed) return -1;
    int pages = (size + PAGE_INTS - 1) / PAGE_INTS;
    for (int p = 0; p < pages; p++) {
      int[] ints = readPage(p);
      if (ints == null) return -1;
      int base = p * PAGE_INTS;
      int n = Math.min(PAGE_INTS, size - base);
      for (int i = 0; i < n; i++) if (ints[i] == value) return base + i;
    }
    return -1;
  }

  private int[] readPage(int page) {
    FileChannel src = reader();
    if (src == null) return null;
    try {
      ByteBuffer b = ByteBuffer.allocate((int) recordBytes);
      long pos = page * recordBytes;
      long p = pos;
      while (b.hasRemaining()) {
        int n = src.read(b, p);
        if (n <= 0) return null;
        p += n;
      }
      b.flip();
      byte[] ct = new byte[PAGE_BYTES + SortFiles.TAG];
      b.get(ct);
      byte[] aad = SortFiles.pageAad(page);
      byte[] pt = SortFiles.cipher(key, Cipher.DECRYPT_MODE,
          SortFiles.nonce(pos), aad, ct);
      if (pt.length != PAGE_BYTES) return null;
      int[] ints = new int[PAGE_INTS];
      ByteBuffer.wrap(pt).asIntBuffer().get(ints);
      return ints;
    } catch (AEADBadTagException e) {
      return null;
    } catch (IOException | GeneralSecurityException | RuntimeException e) {
      return null;
    }
  }

  private FileChannel reader() {
    if (in != null) return in;
    if (closed) return null;
    try {
      in = FileChannel.open(file, StandardOpenOption.READ);
    } catch (IOException e) {
      return null;
    }
    return in;
  }

  @Override public void close() {
    if (closed) return;
    closed = true;
    cache.clear();
    if (in != null) {
      try { in.close(); } catch (IOException ignored) { /* best effort */ }
      in = null;
    }
    Arrays.fill(key, (byte) 0);
    SortFiles.deleteQuietly(file);
  }

  /** Scrittore sequenziale: riempie una pagina e la cifra appena e' completa. */
  static final class Writer implements Order.Writer {
    private final Path file;
    private final byte[] key;
    private final int size;
    private final long recordBytes = PAGE_BYTES + SortFiles.TAG;
    private FileChannel out;
    private final int[] page = new int[PAGE_INTS];
    private int pageFill;
    private int pageIndex;
    private int next;
    private boolean done;

    Writer(Path dir, int size) throws IOException {
      this.file = SortFiles.create(dir, "ord");
      this.key = SortFiles.newKey();
      this.size = size;
      try {
        this.out = SortFiles.openWrite(file);
      } catch (IOException e) {
        SortFiles.deleteQuietly(file);
        throw e;
      }
    }

    @Override public void set(int index, int value) throws IOException {
      if (done || out == null) throw new IllegalStateException("order writer closed");
      if (index != next) throw new IllegalStateException(
          "order writer expects " + next + ", got " + index);
      if (index >= size) throw new IOException("order write past its size");
      page[pageFill++] = value;
      next++;
      if (pageFill == PAGE_INTS) flushPage();
    }

    private void flushPage() throws IOException {
      Arrays.fill(page, pageFill, PAGE_INTS, -1);
      byte[] plain = new byte[PAGE_BYTES];
      ByteBuffer.wrap(plain).asIntBuffer().put(page);
      long pos = pageIndex * recordBytes;
      try {
        byte[] ct = SortFiles.cipher(key, Cipher.ENCRYPT_MODE,
            SortFiles.nonce(pos), SortFiles.pageAad(pageIndex), plain);
        ByteBuffer block = ByteBuffer.allocate(ct.length);
        block.put(ct).flip();
        while (block.hasRemaining()) out.write(block);
      } catch (GeneralSecurityException e) {
        throw new IOException("sort order encryption failed", e);
      }
      pageIndex++;
      pageFill = 0;
      Arrays.fill(page, 0);
    }

    @Override public Order finish() throws IOException {
      return finish(size);
    }

    @Override public Order finish(int actualSize) throws IOException {
      if (done) throw new IllegalStateException("order writer already finished");
      if (actualSize != next) throw new IOException(
          "order incomplete: " + next + " of " + actualSize);
      if (pageFill > 0) flushPage();
      out.close();
      out = null;
      done = true;
      return new StoreOrder(file, key, actualSize);
    }

    @Override public void abort() {
      done = true;
      if (out != null) {
        try { out.close(); } catch (IOException ignored) { /* best effort */ }
        out = null;
      }
      Arrays.fill(key, (byte) 0);
      SortFiles.deleteQuietly(file);
    }

    @Override public void close() { if (!done) abort(); }
  }
}
