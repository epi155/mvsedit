package mvsedit.view;

/**
 * The 3270 screen grid, aligned with the mainframe:
 *
 * <pre>
 *   col 1     : TAPP0      technical blank (a stopper of the system interface):
 *                         protected and NOT addressable, like on the mainframe
 *   col 2-7   : PREFIX     the 6-cell line-command field (line number / command)
 *   col 8     : SEPARATOR  a blank that protects the text from the prefix field
 *   col 9-80  : TEXT AREA  72 columns of the file
 * </pre>
 *
 * <p>The text area is a VIEW grid, not a limit of the file: with F10/F11 the
 * editor scrolls past column 72 (the record width, LRECL, is the right limit).
 * Pure and headless-testable: every screen-column conversion lives here.
 */
public final class ScreenGrid {
  private ScreenGrid() {}

  /** Width of the technical blank in front of the prefix area (col 1). */
  public static final int TAPP_W = 1;
  /** Width of the line-command field (cols 2-7). */
  public static final int PREFIX_W = 6;
  /** Width of the blank between the prefix field and the text (col 8). */
  public static final int SEP_W = 1;
  /** Total width of everything before the text area: 1 + 6 + 1 = 8. */
  public static final int CHROME_W = TAPP_W + PREFIX_W + SEP_W;
  /** Text columns of the classic 3270 grid (72). */
  public static final int CLASSIC_TEXT_W = 72;
  /** Width of the classic 3270 grid: 1 + 6 + 1 + 72. */
  public static final int CLASSIC_GRID_W = CHROME_W + CLASSIC_TEXT_W;

  /** Screen column (0-based) of the text area: the file starts here. */
  public static final int DATA_X0 = CHROME_W;
  /** Screen column (0-based) of the separator (the blank before the text). */
  public static final int SEP_X0 = TAPP_W + PREFIX_W;
  /** Screen column (0-based) of the first prefix cell. */
  public static final int PREFIX_X0 = TAPP_W;

  /** True when the screen column is the technical blank (col 1). */
  public static boolean isTapp(int screenCol) { return screenCol == 0; }

  /**
   * Screen column of a caret on a special row whose addressable field starts at
   * the prefix area (markers, `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>` rows,
   * excluded-run placeholders, blank rows below the bottom marker): the
   * technical blank (col 1) is protected and **not addressable**, so a column
   * before the prefix field snaps to its first cell. The caret must never be
   * parked on the tappo.
   */
  public static int addressableCol(int screenCol) {
    return Math.max(PREFIX_X0, screenCol);
  }

  /** True when the screen column is inside the prefix field (cols 2-7). */
  public static boolean isPrefix(int screenCol) {
    return screenCol >= PREFIX_X0 && screenCol < PREFIX_X0 + PREFIX_W;
  }

  /** True when the screen column is the separator (col 8). */
  public static boolean isSeparator(int screenCol) { return screenCol == SEP_X0; }

  /** Index of the prefix cell (0-5) for a screen column, or -1. */
  public static int prefixIndex(int screenCol) {
    return isPrefix(screenCol) ? screenCol - PREFIX_X0 : -1;
  }

  /** Screen column (0-based) of a prefix cell (0-5). */
  public static int prefixScreenCol(int prefixIndex) {
    return PREFIX_X0 + Math.max(0, Math.min(PREFIX_W - 1, prefixIndex));
  }

  /**
   * Screen column (0-based) of the prefix cursor: the 6 prefix cells, or the
   * separator when {@code prefixIndex} is the separator state (6). The
   * separator is NOT a prefix cell: it must not be clamped onto the last one.
   */
  public static int prefixCursorCol(int prefixIndex) {
    if (prefixIndex >= PREFIX_W) return SEP_X0; // the separator
    return PREFIX_X0 + Math.max(0, Math.min(PREFIX_W - 1, prefixIndex));
  }

  /** Text column (0-based) for a screen column, or -1 when not on the text. */
  public static int textCol(int screenCol) {
    return screenCol >= DATA_X0 ? screenCol - DATA_X0 : -1;
  }

  /** Screen column (0-based) of a text column (0-based). */
  public static int screenCol(int textCol) { return DATA_X0 + Math.max(0, textCol); }

  /** Text columns visible on a screen of {@code screenCols} columns. */
  public static int textCols(int screenCols) {
    return Math.max(0, screenCols - CHROME_W);
  }
}
