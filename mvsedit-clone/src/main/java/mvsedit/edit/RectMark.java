package mvsedit.edit;

/**
 * Rectangular selection over data cells (buffer row, data column).
 * Immutable; {@link #withCaret} follows the cursor. Headless-testable.
 */
public final class RectMark implements Selection {
  private final int anchorRow, anchorCol, caretRow, caretCol;
  private final boolean trimTrailing;

  private RectMark(int aR, int aC, int cR, int cC) {
    this(aR, aC, cR, cC, false);
  }

  private RectMark(int aR, int aC, int cR, int cC, boolean trimTrailing) {
    this.anchorRow = aR; this.anchorCol = Math.max(0, aC);
    this.caretRow = cR; this.caretCol = Math.max(0, cC);
    this.trimTrailing = trimTrailing;
  }

  public static RectMark of(int anchorRow, int anchorCol, int caretRow, int caretCol) {
    return new RectMark(anchorRow, anchorCol, caretRow, caretCol);
  }

  /**
   * Whole-file selection (Ctrl+A): from (0,0) to the last row/first free
   * column. {@code trimTrailing} makes copy and cut stop at the last non-blank
   * character of every row instead of padding the rectangle with spaces; it is
   * off for fixed records, where every cell up to LRECL is real data.
   */
  public static RectMark all(int lastRow, int lastCol, boolean trimTrailing) {
    return new RectMark(0, 0, Math.max(0, lastRow), Math.max(0, lastCol), trimTrailing);
  }

  /** New mark anchored where selection starts (caret initially on anchor). */
  public static RectMark start(int row, int col) {
    return new RectMark(row, Math.max(0, col), row, Math.max(0, col));
  }

  /** Stesso intervallo/ancora con l'opzione di trim (conversione Text -> Block). */
  static RectMark withTrim(int aR, int aC, int cR, int cC, boolean trimTrailing) {
    return new RectMark(aR, aC, cR, cC, trimTrailing);
  }

  /**
   * Lo stesso intervallo (stessi estremi e ancora) come selezione di flusso,
   * per il passaggio Block -> Text in {@code Settings > Selection}.
   */
  public FlowMark asText() {
    return FlowMark.withTrim(anchorRow, anchorCol, caretRow, caretCol, trimTrailing);
  }

  public RectMark withCaret(int row, int col) {
    return new RectMark(anchorRow, anchorCol, row, Math.max(0, col)); // extended = normal
  }

  /** True when copy/cut drop the trailing blanks of every row (Ctrl+A). */
  public boolean trimsTrailing() { return trimTrailing; }

  /**
   * True when the caret end is still on this cell. After a scroll the cursor
   * moves over the text while the selection stays anchored, so this becomes
   * false: the next Shift+arrow starts a new selection instead of stretching
   * the old one.
   */
  public boolean caretAt(int row, int col) {
    return caretRow == row && caretCol == Math.max(0, col);
  }

  /** Normalized [r0, c0, r1, c1] inclusive. */
  public int[] normalized() {
    return new int[] {
        Math.min(anchorRow, caretRow), Math.min(anchorCol, caretCol),
        Math.max(anchorRow, caretRow), Math.max(anchorCol, caretCol)};
  }

  public boolean contains(int row, int col) {
    int[] n = normalized();
    return row >= n[0] && row <= n[2] && col >= n[1] && col <= n[3];
  }

  public int height() { int[] n = normalized(); return n[2] - n[0] + 1; }
  public int width() { int[] n = normalized(); return n[3] - n[1] + 1; }

  @Override public int firstRow() { return normalized()[0]; }

  @Override public int lastRow() { return normalized()[2]; }

  @Override public int[] bounds() { return normalized(); }

  @Override public int[] span(int row, String text) {
    int[] n = normalized();
    if (row < n[0] || row > n[2]) return null;
    int to = n[3];
    if (trimTrailing) to = Math.min(to, RectBlock.trimmedLength(text) - 1);
    return to < n[1] ? null : new int[] { n[1], to };
  }

  @Override public boolean isBlock() { return true; }

  @Override public boolean isSingleCell() { return height() == 1 && width() == 1; }
}