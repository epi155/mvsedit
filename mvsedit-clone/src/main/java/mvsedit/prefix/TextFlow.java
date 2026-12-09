package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;

import java.util.ArrayList;
import java.util.List;

/**
 * ISPF {@code TF} (Text Flow): restructures the paragraph that starts on the
 * marked line ("this is sometimes necessary after deletions, insertions, or
 * splitting"). The paragraph runs from the marked line to the first blank line
 * and its text is joined and re-wrapped at word boundaries inside the current
 * BOUNDS, up to the requested column.
 *
 * <p>As ISPF does, {@code TFn} flows to column {@code n}, a number past the
 * right bound is clamped to it and a bare {@code TF} uses the right bound.
 * Text outside the bounds stays on its line (aligned by position, so a sequence
 * number field outside the bounds survives); the lines after the paragraph are
 * never touched.
 *
 * <p>Pure data helper: no Swing, headless-testable.
 */
public final class TextFlow {
  private TextFlow() {}

  /** Outcome of a flow. */
  public static final class Result {
    /** Caret row (0-based): the first line of the flowed paragraph. */
    public final int row;
    /** Caret data column (0-based): the left bound. */
    public final int col;
    /** Status message ("Text flowed to column 50"); empty when nothing ran. */
    public final String message;
    /** Lines produced by the flow (0 = nothing to flow). */
    public final int lines;

    Result(int row, int col, String message, int lines) {
      this.row = row;
      this.col = col;
      this.message = message;
      this.lines = lines;
    }
  }

  /**
   * Column where {@code TF} flows: the typed number when given, the right bound
   * otherwise; a number past the right bound is clamped down to it (ISPF: "If a
   * number greater than the right boundary is specified, the right boundary is
   * used"). The flow always leaves at least one column for the text.
   */
  public static int column(int requested, boolean hasCount, int leftBound, int rightBound) {
    int left = Math.max(1, leftBound);
    int right = Math.max(left, rightBound);
    if (!hasCount || requested < 1) return right;
    return Math.max(left + 1, Math.min(requested, right));
  }

  /**
   * Flows the paragraph that starts on {@code startRow}.
   *
   * @param column last column of the flowed text (1-based, see {@link #column});
   *               the wrap width is {@code column - leftBound + 1}
   */
  public static Result flow(Buffer b, int startRow, int leftBound, int rightBound, int column) {
    int left = Math.max(1, leftBound);
    int right = Math.max(left, rightBound);
    int col = Math.max(left + 1, Math.min(column, right));
    if (b == null || startRow < 0 || startRow >= b.size())
      return new Result(Math.max(0, startRow), left - 1, "", 0);
    List<Integer> src = new ArrayList<>();
    for (int i = startRow; i < b.size(); i++) {
      if (blank(b.line(i).getText(), left, right)) break;
      src.add(i);
    }
    if (src.isEmpty()) return new Result(startRow, left - 1, "No text to flow", 0);
    List<String> segments = new ArrayList<>();
    for (int i : src) segments.add(segment(b.line(i).getText(), left, right));
    List<String> out = wrap(join(segments), col - left + 1);
    if (out.isEmpty()) return new Result(startRow, left - 1, "", 0);
    // the paragraph lines keep their position: the first ones are rewritten, the
    // extra output lines are inserted after them and the leftovers removed
    for (int k = 0; k < out.size(); k++) {
      String srcText = k < src.size() ? b.line(src.get(k)).getText() : "";
      String text = rebuild(out.get(k), srcText, left, right);
      if (k < src.size()) b.setText(src.get(k), text);
      else b.getLines().add(src.get(0) + k, new Line(text));
    }
    // Le righe del paragrafo sono contigue: quelle che avanzano si tolgono in
    // un solo intervallo (una operazione undo, un solo removeRange in EDIT su
    // disco), non una `getLines().remove` per riga.
    if (out.size() < src.size())
      b.removeRows(src.get(out.size()), src.size() - out.size());
    return new Result(startRow, left - 1,
        "Text flowed to column " + col + " (" + out.size()
            + (out.size() == 1 ? " line)" : " lines)"), out.size());
  }

  /** True when the text is all blanks inside the bounds window. */
  static boolean blank(String text, int leftBound, int rightBound) {
    int from = Math.min(text.length(), Math.max(0, leftBound - 1));
    int to = Math.min(text.length(), Math.max(from, rightBound));
    for (int i = from; i < to; i++) if (text.charAt(i) != ' ') return false;
    return true;
  }

  /** Text inside the bounds window. */
  static String segment(String text, int leftBound, int rightBound) {
    int from = Math.min(text.length(), Math.max(0, leftBound - 1));
    int to = Math.min(text.length(), Math.max(from, rightBound));
    return text.substring(from, to);
  }

  /**
   * Joins the lines of a paragraph into one logical line: the first line keeps
   * its own indentation, continuation lines lose theirs and every line break
   * becomes a single blank; blanks inside a line are preserved as they are
   * (ISPF: "any embedded blanks are preserved").
   */
  static String join(List<String> segments) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < segments.size(); i++) {
      String s = i == 0 ? rtrim(segments.get(i)) : rtrim(ltrim(segments.get(i)));
      if (s.isEmpty()) continue;
      if (sb.length() > 0) sb.append(' ');
      sb.append(s);
    }
    return sb.toString();
  }

  /**
   * Joins the rows of a text-entry paragraph, reconnecting a word split by the
   * display wrap: a segment that fills the whole bounds window and ends on a
   * non-blank continues on the next row, so no blank is inserted between them
   * ({@code "oscura ch"} + {@code "e la ..."} becomes {@code "oscura che la ..."}).
   * Every other line break becomes a single blank, like {@link #join(List)}.
   *
   * @param width number of columns of the bounds window
   */
  static String joinWrapped(List<String> segments, int width) {
    // width 0/1 (bounds degenerate) non deve far leggere charAt(-1): il
    // chiamante reale lo clampa gia', ma la classe e' un helper puro.
    int w = Math.max(1, width);
    StringBuilder sb = new StringBuilder();
    boolean split = false;
    for (int i = 0; i < segments.size(); i++) {
      String raw = segments.get(i);
      String s = i == 0 ? rtrim(raw) : rtrim(ltrim(raw));
      if (s.isEmpty()) { split = false; continue; }
      boolean continuesWord = split && !raw.isEmpty() && raw.charAt(0) != ' ';
      if (sb.length() > 0 && !continuesWord) sb.append(' ');
      sb.append(s);
      split = raw.length() >= w && raw.charAt(w - 1) != ' ';
    }
    return sb.toString();
  }

  /**
   * Greedy word wrap at the blanks: each line takes as many words as fit in
   * {@code width} columns; a word longer than the width is cut at the edge and
   * the blanks at a line break are dropped.
   */
  public static List<String> wrap(String text, int width) {
    List<String> out = new ArrayList<>();
    if (text == null || width < 1) return out;
    String s = rtrim(text);
    int n = s.length(), i = 0;
    while (i < n) {
      if (i + width >= n) { out.add(s.substring(i)); break; }
      int end = i + width;
      int br = s.lastIndexOf(' ', end);
      if (br <= i) { // no blank to break at: a word longer than the width
        out.add(s.substring(i, end));
        i = end;
      } else {
        out.add(rtrim(s.substring(i, br)));
        i = br;
      }
      while (i < n && s.charAt(i) == ' ') i++; // the break blanks are dropped
    }
    return out;
  }

  /** Puts the flowed text back in its window, keeping the text outside it. */
  static String rebuild(String content, String source, int leftBound, int rightBound) {
    StringBuilder sb = new StringBuilder();
    int pre = Math.min(source.length(), Math.max(0, leftBound - 1));
    sb.append(source, 0, pre);
    while (sb.length() < leftBound - 1) sb.append(' ');
    sb.append(content);
    if (source.length() > rightBound) {
      while (sb.length() < rightBound) sb.append(' ');
      sb.append(source.substring(rightBound));
    }
    return sb.toString();
  }

  private static String rtrim(String s) {
    int i = s.length();
    while (i > 0 && s.charAt(i - 1) == ' ') i--;
    return s.substring(0, i);
  }

  private static String ltrim(String s) {
    int i = 0;
    while (i < s.length() && s.charAt(i) == ' ') i++;
    return s.substring(i);
  }
}
