package mvsedit.edit;

/**
 * Rectangular selection over data cells (buffer row, data column).
 *
 * <p>Anchor and caret are <b>boundaries</b>, exactly like the cursor of a text
 * editor: the cells of the rectangle are {@code [minCol, maxCol)}. So
 * {@code Shift+Right} on a cell selects that one cell and leaves the caret on
 * the next one; a pure vertical move (equal columns) selects the cursor column
 * for every row. {@link #cells} builds the same mark from inclusive endpoints
 * (find marks, word selection). {@link #span} still returns inclusive cells,
 * so the paint and the clipboard code do not change.
 *
 * <p>Immutable; {@link #withCaret} follows the cursor. Headless-testable.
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

  /** Mark from two boundaries: the caret boundary is not a selected cell. */
  public static RectMark of(int anchorRow, int anchorCol, int caretRow, int caretCol) {
    return new RectMark(anchorRow, anchorCol, caretRow, caretCol);
  }

  /**
   * Mark from inclusive cell endpoints: {@code (r0,c0)..(r1,c1)} are all
   * selected, whichever is the anchor. The direction is preserved, so a
   * backward range keeps its anchor at the bottom/right corner.
   */
  public static RectMark cells(int r0, int c0, int r1, int c1) {
    int aC = c0 <= c1 ? c0 : c0 + 1;
    int cC = c1 >= c0 ? c1 + 1 : c1;
    return new RectMark(r0, aC, r1, cC);
  }

  /**
   * Whole-file selection (Ctrl+A): from (0,0) to the last row and the first
   * free column ({@code lastCol} is exclusive, so the last selected column is
   * {@code lastCol - 1}). {@code trimTrailing} makes copy and cut stop at the
   * last non-blank character of every row instead of padding the rectangle
   * with spaces; it is off for fixed records, where every cell up to LRECL is
   * real data.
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

  @Override public boolean isEmpty() {
    return anchorRow == caretRow && anchorCol == caretCol;
  }

  /**
   * Normalized inclusive cells [r0, c0, r1, c1]. The columns follow the caret
   * boundary ({@code maxCol - 1}); equal boundaries keep one column, so a
   * vertical Shift+Down is a real one-column block.
   */
  public int[] normalized() {
    int r0 = Math.min(anchorRow, caretRow), r1 = Math.max(anchorRow, caretRow);
    int c0 = Math.min(anchorCol, caretCol), c1 = Math.max(c0, Math.max(anchorCol, caretCol) - 1);
    return new int[] { r0, c0, r1, c1 };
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
    if (isEmpty()) return null;
    int[] n = normalized();
    if (row < n[0] || row > n[2]) return null;
    int to = n[3];
    if (trimTrailing) to = Math.min(to, RectBlock.trimmedLength(text) - 1);
    return to < n[1] ? null : new int[] { n[1], to };
  }

  @Override public boolean isBlock() { return true; }

  @Override public boolean isSingleCell() { return height() == 1 && width() == 1; }
}
