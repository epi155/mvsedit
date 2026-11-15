package mvsedit.view;

import mvsedit.model.TabStops;

/**
 * The virtual {@code =TABS>} row: the tab-definition line of the TABS line
 * command.
 *
 * <p>On the mainframe the line is a real line of the data set with
 * {@code =TABS>} in the line-command field; here it is a virtual row (like the
 * {@code =COLS>} ruler and the {@code =BNDS>} boundary line): it is never part
 * of the file and never dirties the buffer. The marks are hyphens/underscores
 * (software tabs) and asterisks (hardware tabs), painted in the same red as the
 * label ({@link ColorTheme3270#KEYWORD_RED}).
 *
 * <p>Pure and headless-testable: the row depends only on the tab definitions
 * and on the horizontal scroll.
 */
public final class TabsRow {
  /** Label of the row, in the 6-cell line-command field. */
  public static final String LABEL = "=TABS>";

  private TabsRow() {}

  /** Data area of the row (blanks with the marks), same width as the window. */
  public static String text(TabStops stops, int leftCol, int visCols) {
    TabStops s = stops == null ? new TabStops() : stops;
    return s.text(leftCol, visCols);
  }

  /** Character painted at 0-based screen column {@code col} of the row. */
  public static char at(TabStops stops, int leftCol, int visCols, int col) {
    if (col < 0) return ' ';
    if (ScreenGrid.isTapp(col)) return ' ';
    if (ScreenGrid.isPrefix(col)) {
      int i = ScreenGrid.prefixIndex(col);
      return i >= 0 && i < LABEL.length() ? LABEL.charAt(i) : ' ';
    }
    if (ScreenGrid.isSeparator(col)) return ' ';
    int dataCol = ScreenGrid.textCol(col);
    if (dataCol < 0 || dataCol >= visCols) return ' ';
    TabStops s = stops == null ? new TabStops() : stops;
    return s.markAt(leftCol + dataCol + 1);
  }
}
