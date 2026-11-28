package mvsedit.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The cursor when the text scrolls under it: the row follows the text (the
 * cursor keeps its screen position), the column only when the cursor is on a
 * data cell - the prefix field is a fixed screen cell.
 */
public class CursorScrollTest {
  @Test public void theRowFollowsTheText() {
    // the view moved down 10 lines: the cursor stays on its screen row
    assertEquals(20, CursorScroll.row(10, 0, 10, 100));
    assertEquals(0, CursorScroll.row(0, 10, 10, 100));
  }

  @Test public void theRowStaysInsideTheBuffer() {
    assertEquals(0, CursorScroll.row(0, 50, 10, 100)); // above the first line
    assertEquals(99, CursorScroll.row(90, 0, 99, 100)); // past the last line
  }

  @Test public void theColumnFollowsOnDataCells() {
    assertEquals(12, CursorScroll.column(10, 0, 2, true));
    assertEquals(2, CursorScroll.column(0, 10, 12, true));
  }

  @Test public void thePrefixColumnNeverMoves() {
    assertEquals(3, CursorScroll.column(10, 0, 3, false));
    assertEquals(3, CursorScroll.column(0, 10, 3, false));
  }
}
