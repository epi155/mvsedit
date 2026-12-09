package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.awt.event.MouseEvent;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Middle click on a data cell moves the cursor there and asks the controller to
 * paste; everywhere else it does nothing (no paste into the prefix or markers).
 */
public class MiddleClickPasteTest {
  private static EditPanel panel() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("HELLO WORLD"));
    b.getLines().add(new Line("SECOND ROW"));
    EditPanel p = new EditPanel(b);
    p.setSize(1200, 600);
    p.doLayout();
    return p;
  }

  /** @param screenCol 0-based screen column (0-5 prefix, 8+ data) */
  private static void press(EditPanel p, int screenCol, int dataRow, int button) {
    int cw = Math.max(1, p.cellWidth());
    int ch = Math.max(1, p.cellHeight());
    int x = screenCol * cw + cw / 2;
    int y = (1 + dataRow) * ch + ch / 2; // the Top marker row sits above the data
    p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0,
        x, y, 1, false, button));
  }

  @Test public void middleClickOnADataCellMovesTheCursorAndPastes() {
    EditPanel p = panel();
    int[] pastes = {0};
    p.setOnMiddlePaste(() -> pastes[0]++);

    press(p, 8 + 3, 1, MouseEvent.BUTTON2); // data column 3, second data row

    assertEquals(1, p.getGridRow());
    assertEquals(3, p.getGridCol());
    assertEquals(1, pastes[0]);
  }

  @Test public void middleClickOnThePrefixNeitherMovesNorPastes() {
    EditPanel p = panel();
    int[] pastes = {0};
    p.setOnMiddlePaste(() -> pastes[0]++);

    press(p, 2, 0, MouseEvent.BUTTON2); // first prefix cell: no data cell

    assertEquals(0, p.getGridRow());
    assertEquals(0, p.getGridCol());
    assertEquals(0, pastes[0]);
    assertFalse(p.isInPrefix());
  }

  @Test public void leftClickNeverFiresTheMiddlePaste() {
    EditPanel p = panel();
    int[] pastes = {0};
    p.setOnMiddlePaste(() -> pastes[0]++);

    press(p, 8 + 3, 1, MouseEvent.BUTTON1);

    assertEquals(1, p.getGridRow());
    assertEquals(3, p.getGridCol());
    assertEquals(0, pastes[0]);
  }

  @Test public void middleClickBelowTheBottomMarkerDoesNotPaste() {
    EditPanel p = panel();
    int[] pastes = {0};
    p.setOnMiddlePaste(() -> pastes[0]++);

    press(p, 8 + 0, 20, MouseEvent.BUTTON2); // far below the two lines

    assertEquals(0, pastes[0]);
  }

  @Test public void noHookMeansNoFailure() {
    EditPanel p = panel();
    press(p, 8 + 2, 0, MouseEvent.BUTTON2); // must not throw with no listener
    assertEquals(0, p.getGridRow());
    assertEquals(2, p.getGridCol());
  }
}
