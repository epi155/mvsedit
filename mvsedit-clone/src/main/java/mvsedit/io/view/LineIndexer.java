package mvsedit.io.view;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/**
 * Costruisce un {@link LineIndex} leggendo il file una sola volta, in streaming,
 * con un buffer da 1 MiB: non tiene mai in memoria il contenuto delle righe.
 *
 * <p>Le àncore sono aggiunte ogni {@code entryBytes} byte di file oppure ogni
 * {@code maxLinesPerBlock} righe (il primo che capita): con i valori di default
 * (256 KB / 512 righe) una pagina non paga più di ~256 KB di scansione e un file
 * da 1 GiB resta sotto le ~24.000 àncore (288 KB di indice). Il conteggio segue esattamente
 * {@code BufferedReader.readLine}: LF, CRLF e CR isolato; un CRLF spezzato fra
 * due letture non viene contato due volte.
 *
 * <p>Funziona sui charset ASCII-compatibili (LF = 0x0A, CR = 0x0D): ISO-8859-1
 * e UTF-8, cioè quelli con cui i file vengono letti. La decodifica non viene
 * fatta qui: l'indice è solo di byte.
 */
public final class LineIndexer {
  /** Passo di default fra due àncore: 256 KB (una pagina non paga più di così). */
  public static final int DEFAULT_ENTRY_BYTES = 256 * 1024;
  /** Righe massime coperte da un'àncora: con record stretti il passo in byte non
   *  basta (512 righe × 80 B = 41 KB), con quelli larghi vince il passo in byte.
   *  L'indice resta minuscolo: un file da 1 GiB ha al più ~24.000 àncore (288 KB). */
  public static final int DEFAULT_MAX_LINES_PER_BLOCK = 512;
  private static final int READ_BYTES = 1 << 20;
  private static final byte LF = '\n', CR = '\r';

  /** Avanzamento della scansione (per la barra di stato della VIEW). */
  public interface Progress {
    /** @param bytesRead byte scanditi finora, {@code total} dimensione del file */
    void update(long bytesRead, long total, int lines);
  }

  private LineIndexer() {}

  public static LineIndex build(Path file) throws IOException {
    return build(file, DEFAULT_ENTRY_BYTES, DEFAULT_MAX_LINES_PER_BLOCK, null);
  }

  public static LineIndex build(Path file, Progress progress) throws IOException {
    return build(file, DEFAULT_ENTRY_BYTES, DEFAULT_MAX_LINES_PER_BLOCK, progress);
  }

  /** Variante con parametri espliciti (i test usano blocchi piccoli). */
  public static LineIndex build(Path file, int entryBytes, int maxLinesPerBlock,
                                Progress progress) throws IOException {
    if (entryBytes < 1) throw new IllegalArgumentException("entryBytes");
    if (maxLinesPerBlock < 1) throw new IllegalArgumentException("maxLinesPerBlock");
    try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
      long size = ch.size();
      long[] offs = new long[256];
      int[] rws = new int[256];
      int n = 0;
      long lastOffset = 0;
      int lastLine = 0;
      if (size > 0) { offs[n] = 0; rws[n] = 0; n++; }

      byte[] buf = new byte[READ_BYTES];
      long pos = 0;
      long lineStart = 0;
      int lines = 0;
      int maxLen = 0;
      boolean ascii = true;
      boolean pendingCr = false;
      long pendingCrAt = -1;

      while (true) {
        int len = readAt(ch, pos, buf);
        if (len <= 0) break;
        int i = 0;
        if (pendingCr) {
          pendingCr = false;
          int bodyLen = clampLen(pendingCrAt - lineStart);
          if (bodyLen > maxLen) maxLen = bodyLen;
          lines++;
          long next = buf[0] == LF ? pos + 1 : pos;
          lineStart = next;
          // (next > pos solo quando il LF a inizio buffer chiude il CRLF)
          if (next - lastOffset >= entryBytes || lines - lastLine >= maxLinesPerBlock) {
            if (next > lastOffset) {
              if (n == offs.length) { offs = Arrays.copyOf(offs, n * 2); rws = Arrays.copyOf(rws, n * 2); }
              offs[n] = next; rws[n] = lines; n++;
              lastOffset = next; lastLine = lines;
            }
          }
          if (next > pos) i = 1; // il primo LF era la seconda metà del CRLF
        }
        for (; i < len; i++) {
          byte b = buf[i];
          if (b < 0) ascii = false;
          long at = pos + i;
          if (b == LF) {
            int bodyLen = clampLen(at - lineStart);
            if (bodyLen > maxLen) maxLen = bodyLen;
            lines++;
            lineStart = at + 1;
          } else if (b == CR) {
            if (i + 1 < len) {
              int bodyLen = clampLen(at - lineStart);
              if (bodyLen > maxLen) maxLen = bodyLen;
              lines++;
              lineStart = buf[i + 1] == LF ? at + 2 : at + 1;
              if (buf[i + 1] == LF) i++;
            } else {
              pendingCr = true; // CR a fine buffer: si decide alla lettura dopo
              pendingCrAt = at;
              continue;
            }
          } else {
            continue;
          }
          if (lineStart - lastOffset >= entryBytes || lines - lastLine >= maxLinesPerBlock) {
            if (lineStart > lastOffset) {
              if (n == offs.length) { offs = Arrays.copyOf(offs, n * 2); rws = Arrays.copyOf(rws, n * 2); }
              offs[n] = lineStart; rws[n] = lines; n++;
              lastOffset = lineStart; lastLine = lines;
            }
          }
        }
        pos += len;
        if (progress != null) progress.update(pos, size, lines);
      }
      if (pendingCr) {
        int bodyLen = clampLen(pendingCrAt - lineStart);
        if (bodyLen > maxLen) maxLen = bodyLen;
        lines++;
        lineStart = pendingCrAt + 1;
      }
      boolean lastTerminated = lineStart == size; // prima di contare un'eventuale riga aperta
      if (lineStart < size) { // ultima riga senza terminatore
        int bodyLen = clampLen(size - lineStart);
        if (bodyLen > maxLen) maxLen = bodyLen;
        lines++;
      }
      return new LineIndex(size, lines, maxLen, ascii, lastTerminated,
          Arrays.copyOf(offs, n), Arrays.copyOf(rws, n));
    }
  }

  private static int clampLen(long n) { return n > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(0, n); }

  private static int readAt(FileChannel ch, long pos, byte[] buf) throws IOException {
    ByteBuffer bb = ByteBuffer.wrap(buf);
    int n = 0;
    while (n < buf.length) {
      int r = ch.read(bb, pos + n);
      if (r < 0) break;
      if (r == 0) break;
      n += r;
    }
    return n;
  }

  /** True quando il charset e' ASCII-compatibile (terminatori a 1 byte). */
  public static boolean asciiCompatible(Charset cs) {
    try {
      byte[] lf = "\n".getBytes(cs);
      byte[] cr = "\r".getBytes(cs);
      return lf.length == 1 && lf[0] == LF && cr.length == 1 && cr[0] == CR;
    } catch (RuntimeException e) {
      return false;
    }
  }
}
