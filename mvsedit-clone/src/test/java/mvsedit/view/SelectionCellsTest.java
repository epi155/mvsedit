package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The rectangular selection holds FILE columns: painted on screen they must
 * follow the horizontal scroll (the visible window starts at file column
 * {@code left}).
 */
public class SelectionCellsTest {
  /** selection of the file columns 8..10, normalized [row0, c0, row1, c1]. */
  private int[] sel(int c0, int c1) {
    return new int[] { 0, c0, 1, c1 };
  }

  @Test public void withoutScrollTheCellsAreTheFileColumns() {
    int[] cells = EditPanel.selectionCells("", sel(8, 10), 0, 72);
    assertNotNull(cells);
    assertEquals(ScreenGrid.DATA_X0 + 8, cells[0]);  // file column 8 -> screen column 16
    assertEquals(ScreenGrid.DATA_X0 + 10, cells[1]);
  }

  @Test public void theScrollMovesTheSelectionOnScreen() {
    // the window starts at file column 8: the selection (file columns 8..10)
    // is on the FIRST visible cells
    int[] cells = EditPanel.selectionCells("", sel(8, 10), 8, 72);
    assertNotNull(cells);
    assertEquals(ScreenGrid.DATA_X0, cells[0]);
    assertEquals(ScreenGrid.DATA_X0 + 2, cells[1]);
  }

  @Test public void aSelectionLeftOfTheWindowIsNotPainted() {
    assertNull(EditPanel.selectionCells("", sel(0, 3), 8, 72));
  }

  @Test public void aSelectionRightOfTheWindowIsClipped() {
    // file columns 70..90 with the window on 9..80: only 70..80 are visible
    int[] cells = EditPanel.selectionCells("", sel(70, 90), 8, 72);
    assertNotNull(cells);
    assertEquals(ScreenGrid.DATA_X0 + (70 - 8), cells[0]);
    assertEquals(ScreenGrid.DATA_X0 + 71, cells[1]); // the last visible cell
  }

  @Test public void nullsOffKeepsTheRectangleAndNullsOnCropsIt() {
    // selection up to column 10, text length 5
    assertEquals(10, EditPanel.selectionRight(10, 5, false)); // rectangular
    assertEquals(4, EditPanel.selectionRight(10, 5, true));  // formal padding excluded
    assertEquals(-1, EditPanel.selectionRight(10, 0, true)); // empty line: nothing selected
    assertEquals(10, EditPanel.selectionRight(10, 0, false));
  }
}
