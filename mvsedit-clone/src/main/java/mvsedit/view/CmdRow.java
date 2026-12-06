package mvsedit.view;

/**
 * The command row as one true full-width 3270 row:
 * {@code "Command ===> " + CMD + " Scroll ===> " + SCROLL}, exactly
 * {@code cols} chars. Labels are protected on write (cursor may sit on them);
 * CMD/SCROLL spans hold the values. Readers trim, so roam padding is safe.
 *
 * <p>The SCROLL block is RIGHT-ALIGNED to the window edge: its value field
 * ends on the last column of the row, so the value keeps one blank column
 * from the right border (the field's trailing blank; a full 5-column value
 * fills it). On an 80-column screen this reproduces the classic mainframe
 * layout; on a wider or narrower window the block follows the real edge
 * instead of staying anchored to the 80-column grid. The value is
 * left-aligned inside its field and the label carries one leading blank, so a
 * full command never touches the word {@code Scroll}.
 */
public final class CmdRow {
  public static final String CMD_LABEL = "Command ===> ";   // 13
  public static final String SCROLL_LABEL = " Scroll ===> "; // 13, one blank gap
  /** Width of the scroll value field. */
  public static final int SCROLL_W = 5;
  /** Maximum number of characters the scroll value accepts (PAGE/HALF/DATA are
   *  the longest real values); the field's remaining cell stays blank. */
  public static final int SCROLL_MAX = 4;
  /** Maximum length of the logical command (the visible span is shorter and
   *  the text scrolls horizontally inside it). */
  public static final int CMD_MAX = CmdText.MAX;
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
  /** First column of the " Scroll ===>" label: just before the value field. */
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

  /**
   * Render the row from the logical command: only the current window of
   * {@link CmdText} is drawn, so a long command scrolls inside the fixed span
   * without moving the labels.
   */
  public static String formatWindow(CmdText cmd, String scroll, int cols) {
    if (cols <= 0) return "";
    return format(cmd == null ? "" : cmd.window(cmdW(cols)), scroll, cols);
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

  /**
   * True when a caret <b>position</b> belongs to the command field: the command
   * cells plus the position right after the last one (a caret may sit there).
   * The first label letter is already outside.
   */
  public static boolean inCmdArea(int caret, int cols) {
    int s = cmdStart();
    return caret >= s && caret <= s + cmdW(cols);
  }

  /**
   * True when a caret <b>position</b> belongs to the scroll value field: the
   * field cells plus the end-of-field position.
   */
  public static boolean inScrollArea(int caret, int cols) {
    int s = scrollStart(cols);
    return caret >= s && caret <= s + SCROLL_W;
  }

  /**
   * Real characters of the scroll value in the row, as {@code [start, end)}
   * document indices (leading/trailing blanks trimmed). An empty value gives
   * {@code [scrollStart, scrollStart)}.
   */
  public static int[] scrollValueRange(String row, int cols) {
    int s = scrollStart(cols);
    int e = row == null ? s : Math.min(row.length(), s + SCROLL_W);
    if (row == null || s >= row.length()) return new int[] { s, s };
    int from = s;
    while (s < e && row.charAt(s) == ' ') s++;
    while (e > s && row.charAt(e - 1) == ' ') e--;
    if (s >= e) return new int[] { from, from }; // empty value: start of the field
    return new int[] { s, e };
  }
}
