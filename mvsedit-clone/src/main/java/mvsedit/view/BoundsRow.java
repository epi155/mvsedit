package mvsedit.view;

/**
 * The virtual {@code =BNDS>} row: the boundary definition line of the BOUNDS
 * line command (ISPF "BOUNDS - Define Boundary Columns").
 *
 * <p>On the mainframe the line is a real line of the data set, with
 * {@code =BNDS>} in the line-command field, a {@code '<'} on the left BOUNDS
 * column and a {@code '>'} on the right one. Here it is a virtual row (like
 * the {@code =COLS>} ruler): it is never part of the file and never dirties
 * the buffer.
 *
 * <p>Pure and headless-testable: the cells of the two markers depend only on
 * the bounds and on the horizontal scroll.
 */
public final class BoundsRow {
  /** Label of the row, in the 6-cell line-command field. */
  public static final String LABEL = "=BNDS>";
  /** Left bound marker (on the left BOUNDS column). */
  public static final char LEFT = '<';
  /** Right bound marker (on the right BOUNDS column). */
  public static final char RIGHT = '>';

  private BoundsRow() {}

  /**
   * Cells of the two markers inside the visible window (0-based, like
   * {@link ScreenGrid#screenCol(int)} expects), or -1 when the bound is
   * scrolled out of sight.
   *
   * @param leftBound left BOUNDS column (1-based data column)
   * @param rightBound right BOUNDS column (1-based data column)
   * @param leftCol first visible file column (0-based)
   * @param visCols number of visible text columns
   */
  public static int[] cells(int leftBound, int rightBound, int leftCol, int visCols) {
    return new int[] { cell(leftBound, leftCol, visCols), cell(rightBound, leftCol, visCols) };
  }

  /** 0-based cell of a bound inside the visible window (-1 = not visible). */
  public static int cell(int bound, int leftCol, int visCols) {
    int c = bound - 1 - leftCol; // bound columns are 1-based data columns
    return (c >= 0 && c < visCols) ? c : -1;
  }

  /**
   * The bounds after typing a marker on the {@code =BNDS>} row: {@code '<'}
   * moves the left bound to {@code col}, {@code '>'} moves the right bound.
   *
   * <p>The line is not part of the file, so only the two markers mean
   * something: every other character is ignored. A marker that would cross the
   * other bound (the {@code '<'} must stay left of the {@code '>'}) is refused.
   *
   * @param col 1-based data column of the typed marker
   * @param width record width (the right bound cannot go past it)
   * @return the new {left, right} bounds, or null when the character is ignored
   */
  public static int[] withMarker(int leftBound, int rightBound, char marker, int col, int width) {
    int max = Math.max(1, width);
    if (marker == LEFT) {
      if (col < 1 || col >= rightBound) return null; // must stay left of the right bound
      return new int[] { col, rightBound };
    }
    if (marker == RIGHT) {
      if (col > max || col <= leftBound) return null; // must stay right of the left bound
      return new int[] { leftBound, col };
    }
    return null; // every other character is ignored
  }

  /**
   * The text of the row in the data area: blanks with the two markers on the
   * bound columns (the markers are simply missing when the bound is out of the
   * visible window).
   */
  public static String text(int leftBound, int rightBound, int leftCol, int visCols) {
    int w = Math.max(0, visCols);
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < w; i++) sb.append(' ');
    int[] cells = cells(leftBound, rightBound, leftCol, w);
    if (cells[0] >= 0) sb.setCharAt(cells[0], LEFT);
    if (cells[1] >= 0) sb.setCharAt(cells[1], RIGHT);
    return sb.toString();
  }
}
