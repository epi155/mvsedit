package mvsedit.io.view;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/**
 * {@link LineReader} su file: {@link FileChannel} con una finestra riusabile,
 * indice sparso costruito da {@link LineIndexer} e lettura nei due versi.
 *
 * <p>Per una pagina di righe contigue conviene {@link #readNextLine(long)} in
 * sequenza (una sola lettura grande, niente seek per riga); {@link #readLine(int)}
 * risolve l'àncora dell'indice e scorre al massimo un blocco (256 KB o 512
 * righe). Un cursore ricorda l'ultima riga risolta: le righe in sequenza non
 * ripagano la ricerca.
 *
 * <p>Il charset deve essere ASCII-compatibile (ISO-8859-1 o UTF-8): i terminatori
 * di riga sono cercati nei byte (LF/CR), quindi un charset dove '\n' occupa più
 * byte non è supportato e viene rifiutato con {@link IllegalArgumentException}.
 */
public final class FileLineReader implements LineReader {
  private static final byte LF = '\n', CR = '\r';
  private static final int DEFAULT_WINDOW = 64 * 1024;

  private final Path path;
  private final Charset charset;
  private final FileChannel ch;
  private final long size;
  private final LineIndex index;
  private final byte[] win;
  private long winStart = -1;
  private int winLen;
  // Cursore dell'ultima riga risolta: senza, leggere le righe in ordine
  // ripartirebbe ogni volta dall'àncora (O(n²) su un file corto con una sola
  // àncora). Avanti si continua da qui; indietro di poche righe si torna con
  // readPrevLine; per salti grandi si riparte dall'àncora.
  private int curRow = -1;
  private long curPos;
  private static final int NEAR_ROWS = 64;

  private FileLineReader(Path path, Charset charset, FileChannel ch, long size,
                         LineIndex index, int windowBytes) {
    this.path = path;
    this.charset = charset;
    this.ch = ch;
    this.size = size;
    this.index = index;
    this.win = new byte[Math.max(1, windowBytes)];
  }

  public static FileLineReader open(Path file, Charset charset) throws IOException {
    return open(file, charset, LineIndexer.DEFAULT_ENTRY_BYTES,
        LineIndexer.DEFAULT_MAX_LINES_PER_BLOCK, DEFAULT_WINDOW, null);
  }

  public static FileLineReader open(Path file, Charset charset, LineIndexer.Progress progress)
      throws IOException {
    return open(file, charset, LineIndexer.DEFAULT_ENTRY_BYTES,
        LineIndexer.DEFAULT_MAX_LINES_PER_BLOCK, DEFAULT_WINDOW, progress);
  }

  /** Variante con parametri espliciti: la usano i test (blocchi e finestra piccoli). */
  static FileLineReader open(Path file, Charset charset, int entryBytes,
                             int maxLinesPerBlock, int windowBytes) throws IOException {
    return open(file, charset, entryBytes, maxLinesPerBlock, windowBytes, null);
  }

  private static FileLineReader open(Path file, Charset charset, int entryBytes,
                                     int maxLinesPerBlock, int windowBytes,
                                     LineIndexer.Progress progress) throws IOException {
    if (!LineIndexer.asciiCompatible(charset))
      throw new IllegalArgumentException("charset non ASCII-compatibile: " + charset);
    LineIndex idx = LineIndexer.build(file, entryBytes, maxLinesPerBlock, progress);
    FileChannel ch = FileChannel.open(file, StandardOpenOption.READ);
    return new FileLineReader(file, charset, ch, ch.size(), idx, windowBytes);
  }

  @Override public long size() { return size; }
  @Override public Charset charset() { return charset; }
  @Override public int lineCount() { return index.lineCount(); }
  @Override public int maxLineBytes() { return index.maxLineBytes(); }
  public LineIndex index() { return index; }
  public Path path() { return path; }

  @Override public RawLine readLine(int row) throws IOException {
    if (row < 0 || row >= index.lineCount()) return null;
    long pos = lineStart(row);
    RawLine r = readNextLine(pos);
    if (r == null) return null;
    return new RawLine(r.bytes, row, r.start, r.end, r.last);
  }

  @Override public byte[] readLinePrefix(int row, int maxBytes) throws IOException {
    if (row < 0 || row >= index.lineCount() || maxBytes <= 0) return new byte[0];
    return readPrefix(lineStart(row), maxBytes);
  }

  /**
   * Decodifica diretta dalla finestra: la riga di un file di testo e' quasi
   * sempre dentro i 64 KB gia' letti, quindi il testo si costruisce dai byte
   * della finestra senza copiarli prima in un array di appoggio. Le righe piu'
   * lunghe del limite (o a cavallo di due finestre) passano dal percorso
   * generico, che taglia al limite come sempre.
   */
  @Override public String readText(int row, int maxBytes) throws IOException {
    int max = Math.max(0, maxBytes);
    if (row < 0 || row >= index.lineCount() || max <= 0) return "";
    long pos = lineStart(row);
    if (pos >= size) return "";
    int limit = max + 1;
    ensureWindow(pos);
    int from = (int) (pos - winStart);
    if (from >= 0 && from < winLen) { // finestra che contiene l'inizio della riga
      int avail = Math.min(winLen - from, limit);
      int idx = indexOfTerm(win, from, from + avail);
      if (idx >= 0) return RowText.decode(win, from, idx - from, max, charset);
    }
    byte[] b = readPrefix(pos, limit);
    return RowText.decode(b, 0, b.length, max, charset);
  }

  /** Primi {@code maxBytes} byte della riga che inizia a {@code pos}. */
  private byte[] readPrefix(long pos, int maxBytes) throws IOException {
    if (pos < 0 || pos >= size) return new byte[0];
    long cursor = pos;
    int remaining = maxBytes;
    ByteArrayOutputStream acc = null;
    while (cursor < size && remaining > 0) {
      ensureWindow(cursor);
      int from = (int) (cursor - winStart);
      if (from >= winLen) break;
      int avail = Math.min(winLen - from, remaining);
      int idx = indexOfTerm(win, from, from + avail);
      if (idx >= 0) {
        if (acc == null) return Arrays.copyOfRange(win, from, idx);
        acc.write(win, from, idx - from);
        return acc.toByteArray();
      }
      if (acc == null) acc = new ByteArrayOutputStream(Math.max(64, avail));
      acc.write(win, from, avail);
      remaining -= avail;
      cursor = winStart + winLen;
    }
    return acc == null ? new byte[0] : acc.toByteArray();
  }

  @Override public long lineStart(int row) throws IOException {
    if (row <= 0) return 0;
    if (row >= index.lineCount()) return size;
    long pos;
    int at;
    if (curRow >= 0 && curRow <= row && row - curRow <= NEAR_ROWS) {
      pos = curPos; at = curRow;              // avanti dal cursore (poche righe)
    } else if (curRow > row && curRow - row <= NEAR_ROWS) {
      pos = curPos; at = curRow;              // indietro di poco
      while (at > row) {
        long prev = startOfPrevLine(pos);
        if (prev < 0) break;
        pos = prev; at--;
      }
      if (at != row) {                        // non ci si è arrivati: àncora
        int k = index.blockOf(row);
        pos = index.offsetAt(k); at = index.rowAt(k);
      }
    } else {
      int k = index.blockOf(row);             // salto: dall'àncora più vicina
      pos = index.offsetAt(k); at = index.rowAt(k);
    }
    while (at < row) {
      long next = endOfLine(pos);
      if (next <= pos) { curRow = at; curPos = size; return size; }
      pos = next; at++;
    }
    curRow = row; curPos = pos;
    return pos;
  }

  @Override public RawLine readNextLine(long pos) throws IOException {
    if (pos < 0 || pos >= size) return null;
    long cursor = pos;
    ByteArrayOutputStream acc = null;
    while (cursor < size) {
      ensureWindow(cursor);
      int from = (int) (cursor - winStart);
      if (from >= winLen) break;
      int idx = indexOfTerm(win, from, winLen);
      if (idx < 0) {
        if (acc == null) acc = new ByteArrayOutputStream(Math.max(64, winLen - from));
        acc.write(win, from, winLen - from);
        cursor = winStart + winLen;
        continue;
      }
      byte[] body;
      if (acc == null) {
        body = Arrays.copyOfRange(win, from, idx);
      } else {
        acc.write(win, from, idx - from);
        body = acc.toByteArray();
      }
      byte term = win[idx];
      long termAt = winStart + idx;
      long end;
      if (term == CR) {
        long q = termAt + 1;
        end = (q < size && byteAt(q) == LF) ? q + 1 : q;
      } else {
        end = termAt + 1;
      }
      return new RawLine(body, -1, pos, end, end >= size);
    }
    return new RawLine(acc == null ? new byte[0] : acc.toByteArray(), -1, pos, size, true);
  }

  /** Fine della riga che inizia a {@code pos}, senza copiarne il contenuto. */
  private long endOfLine(long pos) throws IOException {
    long cursor = pos;
    while (cursor < size) {
      ensureWindow(cursor);
      int from = (int) (cursor - winStart);
      if (from >= winLen) break;
      int idx = indexOfTerm(win, from, winLen);
      if (idx < 0) { cursor = winStart + winLen; continue; }
      byte term = win[idx];
      long termAt = winStart + idx;
      if (term == CR) {
        long q = termAt + 1;
        return (q < size && byteAt(q) == LF) ? q + 1 : q;
      }
      return termAt + 1;
    }
    return size;
  }

  @Override public RawLine readPrevLine(long pos) throws IOException {
    long start = startOfPrevLine(pos);
    return start < 0 ? null : readNextLine(start);
  }

  /** Inizio della riga che finisce a {@code pos} (-1 quando non c'e'). */
  private long startOfPrevLine(long pos) throws IOException {
    if (pos <= 0 || pos > size) return -1;
    byte last = byteAt(pos - 1);
    long termLen;
    if (last == LF) termLen = (pos >= 2 && byteAt(pos - 2) == CR) ? 2 : 1;
    else if (last == CR) termLen = 1;
    else termLen = 0; // pos non è un inizio riga: si ripiega sull'ultima riga che finisce prima
    return prevStart(pos - termLen);
  }

  /** Inizio della riga il cui corpo finisce a {@code bodyEnd} (0 se e' la prima). */
  private long prevStart(long bodyEnd) throws IOException {
    long j = bodyEnd - 1;
    while (j >= 0) {
      byte b = byteAt(j);
      if (b == LF || b == CR) {
        if (b == LF && j > 0 && byteAt(j - 1) == CR) return j + 1;
        if (b == CR && j + 1 < bodyEnd && byteAt(j + 1) == LF) return j + 2;
        return j + 1;
      }
      j--;
    }
    return 0;
  }

  private static int indexOfTerm(byte[] b, int from, int len) {
    for (int i = Math.max(0, from); i < len; i++) {
      byte x = b[i];
      if (x == LF || x == CR) return i;
    }
    return -1;
  }

  /** Assicura che la finestra contenga {@code pos}; rilegge solo quando serve. */
  private void ensureWindow(long pos) throws IOException {
    if (pos >= winStart && pos < winStart + winLen) return;
    fill(pos);
  }

  private void fill(long pos) throws IOException {
    ByteBuffer bb = ByteBuffer.wrap(win);
    int n = 0;
    while (n < win.length) {
      int r = ch.read(bb, pos + n);
      if (r < 0 || r == 0) break;
      n += r;
    }
    winStart = pos;
    winLen = n;
  }

  private byte byteAt(long q) throws IOException {
    if (q < winStart) fill(Math.max(0, q + 1 - win.length)); // finestra che finisce a q+1
    else if (q >= winStart + winLen) fill(q);
    if (q < winStart || q >= winStart + winLen) return 0; // fuori file (non dovrebbe capitare)
    return win[(int) (q - winStart)];
  }

  @Override public void close() throws IOException { ch.close(); }

  @Override public String toString() {
    return "FileLineReader[" + path + " " + size + "B " + index.lineCount() + " righe]";
  }
}
