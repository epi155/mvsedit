package mvsedit.edit;

/**
 * Rectangular selection over data cells (buffer row, data column).
 * Immutable; {@link #withCaret} follows the cursor. Headless-testable.
 */
public final class RectMark {
  private final int anchorRow, anchorCol, caretRow, caretCol;

  private RectMark(int aR, int aC, int cR, int cC) {
    this.anchorRow = aR; this.anchorCol = Math.max(0, aC);
    this.caretRow = cR; this.caretCol = Math.max(0, cC);
  }

  public static RectMark of(int anchorRow, int anchorCol, int caretRow, int caretCol) {
    return new RectMark(anchorRow, anchorCol, caretRow, caretCol);
  }

  /** New mark anchored where selection starts (caret initially on anchor). */
  public static RectMark start(int row, int col) {
    return new RectMark(row, Math.max(0, col), row, Math.max(0, col));
  }

  public RectMark withCaret(int row, int col) {
    return new RectMark(anchorRow, anchorCol, row, Math.max(0, col));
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
}
