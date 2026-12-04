package mvsedit.diff;

import mvsedit.model.Buffer;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lettura del file su disco per il confronto: testo libero oppure record fissi
 * (LRECL), con un limite di byte e di righe. Pura rispetto alla UI e
 * headless-testabile; un errore o un file troppo grande non lancia, torna in
 * {@link Result#error} / {@link Result#tooLarge}.
 *
 * <p>Il testo e' diviso come {@code BufferedReader.readLine} ({@code \r\n},
 * {@code \n} e {@code \r} sono terminatori) e la riga vuota dopo l'ultimo
 * terminatore non conta. Per i record fissi ogni record e' esattamente
 * {@code lrecl} byte, decodificato con lo stesso charset e senza i {@code 0x00}
 * di riempimento finali.
 */
public final class DiffSource {
  /** Oltre questa dimensione il file non viene letto per il confronto. */
  public static final long MAX_BYTES = 32L * 1024 * 1024;

  /** Esito della lettura: righe, errore o "troppo grande". */
  public static final class Result {
    public final List<String> lines;
    public final String error;
    public final boolean tooLarge;

    private Result(List<String> lines, String error, boolean tooLarge) {
      this.lines = lines;
      this.error = error;
      this.tooLarge = tooLarge;
    }

    public boolean ok() { return error == null && !tooLarge && lines != null; }
  }

  private DiffSource() {}

  /**
   * Righe del lato editor per il confronto, con gli stessi limiti del file su
   * disco: oltre {@link Diff#MAX_LINES} righe o {@link #MAX_BYTES} caratteri
   * restituisce {@code null}. Il controllo e' fatto riga per riga, cosi' un
   * buffer enorme non viene materializzato solo per essere poi rifiutato.
   */
  public static List<String> fromBuffer(Buffer buffer) {
    return fromBuffer(buffer, Diff.MAX_LINES, MAX_BYTES);
  }

  /** Variante con limiti espliciti (test). {@code null} = troppo grande. */
  public static List<String> fromBuffer(Buffer buffer, int maxLines, long maxChars) {
    if (buffer == null) return List.of();
    int n = buffer.size();
    if (n > maxLines) return null;
    List<String> out = new ArrayList<>(Math.min(n, 4096));
    long used = 0;
    for (int i = 0; i < n; i++) {
      String s = buffer.text(i);
      if (s == null) s = "";
      used += s.length();
      if (used > maxChars) return null;
      out.add(s);
    }
    return out;
  }

  public static Result read(Path file, Charset charset, int lrecl) {
    if (file == null) return new Result(null, "no file", false);
    Charset cs = charset == null ? Charset.defaultCharset() : charset;
    try {
      if (Files.size(file) > MAX_BYTES) return new Result(null, null, true);
      byte[] bytes = Files.readAllBytes(file);
      return lrecl > 0 ? fixed(bytes, cs, lrecl) : text(bytes, cs);
    } catch (IOException | RuntimeException e) {
      return new Result(null, e.getMessage() == null ? e.toString() : e.getMessage(), false);
    }
  }

  private static Result text(byte[] bytes, Charset cs) {
    String s = new String(bytes, cs);
    List<String> out = new ArrayList<>();
    int start = 0;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '\n' || c == '\r') {
        out.add(s.substring(start, i));
        if (c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n') i++;
        start = i + 1;
        if (out.size() > Diff.MAX_LINES) return new Result(null, null, true);
      }
    }
    if (start < s.length()) out.add(s.substring(start));
    return new Result(out, null, false);
  }

  private static Result fixed(byte[] bytes, Charset cs, int lrecl) {
    int lines = (bytes.length + lrecl - 1) / lrecl;
    if (lines > Diff.MAX_LINES) return new Result(null, null, true);
    List<String> out = new ArrayList<>(lines);
    for (int i = 0; i < lines; i++) {
      int off = i * lrecl;
      int len = Math.min(lrecl, bytes.length - off);
      String s = new String(bytes, off, len, cs);
      int end = s.length();
      while (end > 0 && s.charAt(end - 1) == '\u0000') end--;
      out.add(s.substring(0, end));
    }
    return new Result(out, null, false);
  }
}
