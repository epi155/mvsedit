package mvsedit.control;

/**
 * Where the cursor lands when the text moves under it (F7/F8/F10/F11).
 *
 * <p>On a 3270 the text moves, the cursor stays on its screen cell: the row
 * follows the text that scrolled away, the column follows the horizontal
 * scroll. The prefix field is the exception: it is a fixed cell of the screen
 * (it never scrolls sideways), so only its row follows the text.
 *
 * <p>Pure and headless-testable.
 */
public final class CursorScroll {
  private CursorScroll() {}

  /**
   * The cursor row after the view moved from {@code oldTop} to {@code newTop}:
   * the cursor keeps its screen position, so the row moves with the text.
   *
   * @param cursorRow the buffer row the cursor is on
   * @param size number of lines in the buffer
   */
  public static int row(int newTop, int oldTop, int cursorRow, int size) {
    int limit = Math.max(0, size - 1);
    return Math.max(0, Math.min(limit, newTop + (cursorRow - oldTop)));
  }

  /**
   * The cursor column after the view moved from {@code oldLeft} to
   * {@code newLeft}. A cursor that is not on a data cell (the prefix field)
   * keeps its column: the prefix area never scrolls sideways.
   */
  public static int column(int newLeft, int oldLeft, int cursorCol, boolean onDataCell) {
    if (!onDataCell) return cursorCol;
    return Math.max(0, newLeft + (cursorCol - oldLeft));
  }
}
