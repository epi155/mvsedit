package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.awt.event.MouseEvent;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Mouse drag uses caret boundaries: the cell under the mouse is always part
 * of the selection; going forward the cursor stops on the following cell,
 * going back it stays on the cell under the mouse.
 */
public class MouseDragTest {
  private static EditPanel panel() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("HELLO WORLD"));
    b.getLines().add(new Line("SECOND LINE"));
    EditPanel p = new EditPanel(b);
    p.setSize(1200, 600);
    p.doLayout();
    return p;
  }

  private static int x(EditPanel p, int col) {
    int cw = Math.max(1, p.cellWidth());
    return ScreenGrid.screenCol(col) * cw + cw / 2;
  }

  private static int y(EditPanel p, int row) {
    int ch = Math.max(1, p.cellHeight());
    return ch + ch / 2 + row * ch; // the Top marker row sits above the data
  }

  private static void mouse(EditPanel p, int id, int col, int row) {
    long now = System.currentTimeMillis();
    p.dispatchEvent(new MouseEvent(p, id, now, MouseEvent.BUTTON1_DOWN_MASK,
        x(p, col), y(p, row), 1, false, MouseEvent.BUTTON1));
  }

  private static void drag(EditPanel p, int fromCol, int fromRow, int toCol, int toRow) {
    mouse(p, MouseEvent.MOUSE_PRESSED, fromCol, fromRow);
    mouse(p, MouseEvent.MOUSE_DRAGGED, toCol, toRow);
    mouse(p, MouseEvent.MOUSE_RELEASED, toCol, toRow);
  }

  @Test public void forwardDragIncludesTheCellUnderTheMouse() {
    EditPanel p = panel();
    try {
      drag(p, 6, 0, 10, 0);
      assertNotNull(p.getSelection());
      assertArrayEquals(new int[] { 0, 6, 0, 10 }, p.getSelection().normalized());
      assertEquals(11, p.getGridCol(), "the caret is on the cell after the mouse");
    } finally { p.stopBlink(); }
  }

  @Test public void backwardDragKeepsTheCaretOnTheMouseCell() {
    EditPanel p = panel();
    try {
      drag(p, 10, 0, 6, 0);
      assertNotNull(p.getSelection());
      assertArrayEquals(new int[] { 0, 6, 0, 10 }, p.getSelection().normalized());
      assertEquals(6, p.getGridCol(), "going back the caret stays on the mouse cell");
    } finally { p.stopBlink(); }
  }

  @Test public void aVerticalDragSelectsOneColumn() {
    EditPanel p = panel();
    try {
      drag(p, 4, 0, 4, 1);
      assertNotNull(p.getSelection());
      assertArrayEquals(new int[] { 0, 4, 1, 4 }, p.getSelection().normalized());
      assertEquals(5, p.getGridCol());
    } finally { p.stopBlink(); }
  }
}
