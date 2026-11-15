package mvsedit.view;

/**
 * The command row as one true full-width 3270 row:
 * {@code "Command ===> " + CMD + "Scroll ===> " + SCROLL}, exactly
 * {@code cols} chars. Labels are protected on write (cursor may sit on them);
 * CMD/SCROLL spans hold the values. Readers trim, so roam padding is safe.
 *
 * <p>The SCROLL block is RIGHT-ALIGNED to the window edge: its value field
 * ends on the last column of the row, so the value keeps one blank column
 * from the right border (the field's trailing blank; a full 5-column value
 * fills it). On an 80-column screen this reproduces the classic mainframe
 * layout; on a wider or narrower window the block follows the real edge
 * instead of staying anchored to the 80-column grid. The value is
 * left-aligned inside its field.
 */
public final class CmdRow {
  public static final String CMD_LABEL = "Command ===> ";   // 13
  public static final String SCROLL_LABEL = "Scroll ===> ";  // 12
  /** Width of the scroll value field. */
  public static final int SCROLL_W = 5;
  /** Maximum number of characters the scroll value accepts (PAGE/HALF/DATA are
   *  the longest real values); the field's remaining cell stays blank. */
  public static final int SCROLL_MAX = 4;
  /** Screen columns taken by the tappo (1), the prefix area (6) and the
   *  separator (1). */
  public static final int PREFIX_COLS = ScreenGrid.CHROME_W;

  private CmdRow() {}

  public static int cmdStart() { return CMD_LABEL.length(); }
  /** Width of the command input field: it ends where the SCROLL block starts. */
  public static int cmdW(int cols) {
    return Math.max(1, scrollLabelStart(cols) - cmdStart());
  }
  /** First column of the scroll value field (0-based column of the row). */
  public static int scrollStart(int cols) {
    return Math.max(cmdStart() + 1, viewEdge(cols) - SCROLL_W);
  }
  /** First column of the "Scroll ===>" label: just before the value field. */
  public static int scrollLabelStart(int cols) {
    return Math.max(cmdStart() + 1, scrollStart(cols) - SCROLL_LABEL.length());
  }
  /**
   * Right edge of the indicator area (0-based, the exclusive end of the
   * scroll value field): the real right edge of the row, so the SCROLL block
   * and the Columns indicator stay one blank column from the window border on
   * every width (80, 132 or any other geometry), not anchored to the classic
   * 80-column grid.
   */
  public static int viewEdge(int cols) {
    int min = cmdStart() + SCROLL_LABEL.length() + SCROLL_W;
    return Math.max(min, cols);
  }

  public static String format(String cmd, String scroll, int cols) {
    if (cols <= 0) return "";
    String row = CMD_LABEL
        + ChromePad.padToWidth(cmd == null ? "" : cmd, cmdW(cols))
        + SCROLL_LABEL
        + ChromePad.padToWidth(scroll == null ? "" : scroll, SCROLL_W);
    return ChromePad.padToWidth(row, cols);
  }

  public static String getCommandText(String row, int cols) {
    if (row == null) return "";
    int s = cmdStart(), e = Math.min(row.length(), s + cmdW(cols));
    return s >= row.length() ? "" : row.substring(s, e).trim();
  }

  public static String getScrollText(String row, int cols) {
    if (row == null) return "";
    int s = scrollStart(cols), e = Math.min(row.length(), s + SCROLL_W);
    return s >= row.length() ? "" : row.substring(s, e).trim();
  }

  public static boolean inCmdSpan(int col, int cols) {
    return col >= cmdStart() && col < cmdStart() + cmdW(cols);
  }

  public static boolean inScrollSpan(int col, int cols) {
    int s = scrollStart(cols);
    return col >= s && col < s + SCROLL_W;
  }

  /** Erase from caret to end of the writable span (mainframe ERASE EOF).
   *  @return reformatted row, or null when the caret is not in a writable span. */
  public static String eraseTail(String row, int caret, int cols) {
    if (row == null || cols <= 0) return null;
    int cs = cmdStart(), cw = cmdW(cols), ss = scrollStart(cols);
    if (caret >= cs && caret < cs + cw) {
      String cmd = getCommandText(row, cols);
      int cut = Math.max(0, Math.min(cmd.length(), caret - cs));
      return format(cmd.substring(0, cut), getScrollText(row, cols), cols);
    }
    if (caret >= ss && caret < ss + SCROLL_W) {
      String sc = getScrollText(row, cols);
      int cut = Math.max(0, Math.min(sc.length(), caret - ss));
      return format(getCommandText(row, cols), sc.substring(0, cut), cols);
    }
    return null;
  }
}
