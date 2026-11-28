package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The painted positions must follow the 3270 grid: the prefix field at cols
 * 2-7, the separator at col 8 (never painted) and the text from col 9. A
 * regression here shows up as a shifted prefix or a text that starts one
 * column too early.
 */
public class GridPaintTest {
  /** Screen column (0-based) of the 6 prefix cells, as painted. */
  private static int[] prefixCols() {
    int[] cols = new int[6];
    for (int i = 0; i < 6; i++) cols[i] = ScreenGrid.prefixScreenCol(i);
    return cols;
  }

  @Test public void thePrefixIsPaintedAtColumns2To7() {
    int[] cols = prefixCols();
    for (int i = 0; i < 6; i++) assertEquals(1 + i, cols[i]);
    assertEquals(6, cols[5]); // the last prefix cell is col 7
  }

  @Test public void theTextStartsAtColumn9() {
    assertEquals(8, ScreenGrid.DATA_X0); // 0-based -> col 9
    assertEquals(8, ScreenGrid.screenCol(0));
  }

  @Test public void theSeparatorIsBetweenThemAndIsNeverPainted() {
    // col 8 (0-based 7) sits between the prefix (up to 6) and the text (from 8)
    assertEquals(7, ScreenGrid.SEP_X0);
    assertTrue(ScreenGrid.isSeparator(ScreenGrid.SEP_X0));
    assertFalse(ScreenGrid.isPrefix(ScreenGrid.SEP_X0));
    assertFalse(ScreenGrid.isSeparator(ScreenGrid.DATA_X0));
    // the last prefix cell and the first text cell are not the separator
    assertFalse(ScreenGrid.isSeparator(ScreenGrid.prefixScreenCol(5)));
  }

  @Test public void theTappIsColumn1AndIsNeverPainted() {
    assertTrue(ScreenGrid.isTapp(0));
    assertFalse(ScreenGrid.isPrefix(0));
    assertFalse(ScreenGrid.isSeparator(0));
    assertEquals(-1, ScreenGrid.prefixIndex(0));
    assertEquals(-1, ScreenGrid.textCol(0));
  }

  /** The prefix cursor has 7 positions: the 6 cells and the separator. The
   *  separator must NOT be clamped onto the last cell (it is a blank of its
   *  own, right after the prefix field). */
  @Test public void thePrefixCursorEndsOnTheSeparator() {
    for (int cell = 0; cell < 6; cell++)
      assertEquals(1 + cell, ScreenGrid.prefixCursorCol(cell));
    assertEquals(7, ScreenGrid.prefixCursorCol(6)); // the separator (col 8)
    assertEquals(ScreenGrid.SEP_X0, ScreenGrid.prefixCursorCol(6));
    // a prefix CELL is never the separator
    assertFalse(ScreenGrid.isSeparator(ScreenGrid.prefixCursorCol(5)));
  }
}
