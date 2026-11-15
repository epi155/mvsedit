package mvsedit.io.view;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/**
 * Lettura a <b>record di lunghezza fissa</b> ({@code --lrecl}): la riga
 * {@code n} e' il blocco di {@code lrecl} byte che comincia a
 * {@code n * lrecl}, decodificato con un charset single-byte (EBCDIC o
 * Latin-1). La spezzatura e' per passo byte: i terminatori di riga non hanno
 * alcun ruolo, quindi un byte 0x0A o 0x0D dentro un record e' un byte come gli
 * altri (e in EBCDIC il "a capo" nemmeno esiste come 0x0A).
 *
 * <p>Non c'e' indice: la posizione di una riga e' un'aritmetica, percio'
 * l'apertura e' istantanea anche su file enormi e {@link #readLine(int)} costa
 * una sola lettura. Il numero di righe e' {@code ceil(size / lrecl)} (zero per
 * un file vuoto).
 *
 * <p>L'ultima riga piu' corta viene completata con il <b>byte di spazio del
 * charset</b> (0x40 in EBCDIC, 0x20 in Latin-1): ogni record ha esattamente
 * {@code lrecl} byte, il padding si vede come spazi e le righe esadecimali
 * mostrano i byte veri, padding compreso.
 *
 * <p>Il charset deve essere single-byte (un byte = un carattere): con un
 * charset a lunghezza variabile il passo in byte non sarebbe un passo in
 * caratteri e la griglia 3270 non avrebbe senso.
 */
public final class FixedLineReader implements LineReader {
  private final Path path;
  private final Charset charset;
  private final FileChannel ch;
  private final long size;
  private final int lrecl;
  private final byte pad;
  private final int lineCount;
  /** Buffer del record riusabile (uso single-thread): una scansione non alloca
   *  un record solo per trasformarlo in {@code String}. Allocato alla prima
   *  lettura (una LRECL enorme non pesa all'apertura) e cresciuto se serve. */
  private ByteBuffer rec;
  private byte[] recBytes;

  private FixedLineReader(Path path, Charset charset, FileChannel ch, long size,
                          int lrecl, byte pad) {
    this.path = path;
    this.charset = charset;
    this.ch = ch;
    this.size = size;
    this.lrecl = lrecl;
    this.pad = pad;
    long n = size <= 0 ? 0 : (size + lrecl - 1) / lrecl;
    this.lineCount = (int) Math.min(Integer.MAX_VALUE, n);
  }

  /** Prepara il buffer riusabile per una lettura di {@code len} byte. */
  private void ensure(int len) {
    if (recBytes != null && recBytes.length >= len) return;
    rec = ByteBuffer.allocate(Math.max(len, 64));
    recBytes = rec.array();
  }

  /**
   * Apre {@code file} a record di {@code lrecl} byte.
   *
   * @throws IllegalArgumentException se {@code lrecl} non e' positivo o il
   *         charset non e' single-byte
   */
  public static FixedLineReader open(Path file, Charset charset, int lrecl) throws IOException {
    if (lrecl < 1) throw new IllegalArgumentException("lrecl non positivo: " + lrecl);
    Charset cs = charset == null ? StandardCharsets.ISO_8859_1 : charset;
    if (cs.newEncoder().maxBytesPerChar() > 1.0f)
      throw new IllegalArgumentException("charset non single-byte: " + cs.name());
    FileChannel ch = FileChannel.open(file, StandardOpenOption.READ);
    try {
      return new FixedLineReader(file, cs, ch, ch.size(), lrecl, spaceByte(cs));
    } catch (RuntimeException e) {
      ch.close();
      throw e;
    }
  }

  /**
   * Il byte che rappresenta lo spazio nel charset: 0x40 in EBCDIC, 0x20 in
   * Latin-1. E' il byte del padding dei record corti (e delle celle oltre il
   * testo nelle righe esadecimali).
   */
  public static byte spaceByte(Charset cs) {
    Charset use = cs == null ? StandardCharsets.ISO_8859_1 : cs;
    try {
      byte[] b = " ".getBytes(use);
      if (b.length == 1) return b[0];
    } catch (RuntimeException ignored) {
      // charset senza spazio: si ripiega sul blank ASCII
    }
    return 0x20;
  }

  /** Larghezza del record in byte. */
  public int lrecl() { return lrecl; }
  /** Il byte usato per completare l'ultimo record corto. */
  public byte padByte() { return pad; }

  @Override public long size() { return size; }
  @Override public Charset charset() { return charset; }
  @Override public int lineCount() { return lineCount; }
  @Override public int maxLineBytes() { return lrecl; }

  @Override public RawLine readLine(int row) throws IOException {
    if (row < 0 || row >= lineCount) return null;
    long start = (long) row * lrecl;
    byte[] b = readBytes(start, lrecl);
    long end = Math.min(size, start + lrecl);
    return new RawLine(b, row, start, end, row == lineCount - 1);
  }

  @Override public byte[] readLinePrefix(int row, int maxBytes) throws IOException {
    if (row < 0 || row >= lineCount || maxBytes <= 0) return new byte[0];
    return readBytes((long) row * lrecl, Math.min(lrecl, maxBytes));
  }

  /**
   * Il testo del record decodificato da un buffer riusabile: una scansione di
   * un file a record fissi non alloca il record solo per trasformarlo in
   * {@code String}. Il buffer e' per uso single-thread, come tutto il lettore.
   */
  @Override public String readText(int row, int maxBytes) throws IOException {
    int max = Math.max(0, maxBytes);
    if (row < 0 || row >= lineCount || max <= 0) return "";
    int len = Math.min(lrecl, max + 1);
    fill((long) row * lrecl, len);
    return RowText.decode(recBytes, 0, len, max, charset);
  }

  @Override public long lineStart(int row) {
    if (row <= 0) return 0;
    if (row >= lineCount) return size;
    return (long) row * lrecl;
  }

  @Override public RawLine readNextLine(long pos) throws IOException {
    if (pos < 0 || pos >= size) return null;
    return readLine((int) (pos / lrecl));
  }

  @Override public RawLine readPrevLine(long pos) throws IOException {
    if (pos <= 0 || pos > size) return null;
    return readLine((int) ((pos - 1) / lrecl));
  }

  /** {@code len} byte da {@code pos}, completati col padding se il file finisce. */
  private byte[] readBytes(long pos, int len) throws IOException {
    fill(pos, len);
    return Arrays.copyOf(recBytes, len);
  }

  /**
   * Riempe i primi {@code len} byte del buffer riusabile con il record che
   * comincia a {@code pos}, completando col padding se il file finisce prima.
   * {@code len} non supera mai {@link #lrecl}; il buffer cresce quando serve.
   */
  private void fill(long pos, int len) throws IOException {
    ensure(len);
    rec.clear();
    rec.limit((int) Math.min(len, Math.max(0, size - pos)));
    while (rec.hasRemaining()) {
      int r = ch.read(rec, pos + rec.position());
      if (r <= 0) break;
    }
    int got = rec.position();
    if (got < len) Arrays.fill(recBytes, got, len, pad);
  }

  @Override public void close() throws IOException { ch.close(); }

  @Override public String toString() {
    return "FixedLineReader[" + path + " " + size + "B lrecl=" + lrecl
        + " righe=" + lineCount + " " + charset.name() + "]";
  }
}
