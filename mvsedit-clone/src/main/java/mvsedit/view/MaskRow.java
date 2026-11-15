package mvsedit.view;

import mvsedit.model.Mask;

/**
 * The virtual {@code =MASK>} row: the mask-definition line of the MASK line
 * command.
 *
 * <p>On the mainframe the line is a real line of the data set with
 * {@code =MASK>} in the line-command field; here it is a virtual row (like the
 * {@code =COLS>} ruler and the {@code =BNDS>} boundary line): it is never part
 * of the file and never dirties the buffer. The label and the mask text are
 * painted in the same red as the other virtual rows
 * ({@link ColorTheme3270#KEYWORD_RED}).
 *
 * <p>Pure and headless-testable: the row depends only on the mask text being
 * edited (the draft) and on the horizontal scroll.
 */
public final class MaskRow {
  /** Label of the row, in the 6-cell line-command field. */
  public static final String LABEL = "=MASK>";

  private MaskRow() {}

  /** Data area of the row (the mask text, blank filled), same width as the window. */
  public static String text(Mask mask, int leftCol, int visCols) {
    String s = mask == null ? "" : mask.draft();
    int left = Math.max(0, leftCol);
    int width = Math.max(0, visCols);
    StringBuilder sb = new StringBuilder(width);
    for (int i = 0; i < width; i++) {
      int at = left + i;
      sb.append(at >= 0 && at < s.length() ? s.charAt(at) : ' ');
    }
    return sb.toString();
  }

  /** Character painted at 0-based screen column {@code col} of the row. */
  public static char at(Mask mask, int leftCol, int visCols, int col) {
    if (col < 0) return ' ';
    if (ScreenGrid.isTapp(col)) return ' ';
    if (ScreenGrid.isPrefix(col)) {
      int i = ScreenGrid.prefixIndex(col);
      return i >= 0 && i < LABEL.length() ? LABEL.charAt(i) : ' ';
    }
    if (ScreenGrid.isSeparator(col)) return ' ';
    int dataCol = ScreenGrid.textCol(col);
    if (dataCol < 0 || dataCol >= visCols) return ' ';
    String s = mask == null ? "" : mask.draft();
    int at = Math.max(0, leftCol) + dataCol;
    return at >= 0 && at < s.length() ? s.charAt(at) : ' ';
  }
}
