package mvsedit.view;

import mvsedit.edit.FlowMark;
import mvsedit.edit.RectMark;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.awt.event.MouseEvent;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Hook di cambio selezione: chiamato per la selezione completata (rilascio del
 * drag, doppio clic, setSelection da tastiera/Ctrl+A) e mai per una semplice
 * deselezione o per i passi intermedi del drag.
 */
public class SelectionChangedHookTest {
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

  private static void mouse(EditPanel p, int id, int col, int row, int count) {
    long now = System.currentTimeMillis();
    p.dispatchEvent(new MouseEvent(p, id, now, MouseEvent.BUTTON1_DOWN_MASK,
        x(p, col), y(p, row), count, false, MouseEvent.BUTTON1));
  }

  @Test public void aDragPublishesOnlyWhenReleased() {
    EditPanel p = panel();
    try {
      int[] count = {0};
      p.setOnSelectionChanged(() -> count[0]++);
      mouse(p, MouseEvent.MOUSE_PRESSED, 6, 0, 1);
      mouse(p, MouseEvent.MOUSE_DRAGGED, 8, 0, 1);
      mouse(p, MouseEvent.MOUSE_DRAGGED, 10, 0, 1);
      assertEquals(0, count[0], "no publication while the drag is moving");
      mouse(p, MouseEvent.MOUSE_RELEASED, 10, 0, 1);
      assertEquals(1, count[0]);
      assertNotNull(p.getSelection());
      assertArrayEquals(new int[] {0, 6, 0, 10}, p.getSelection().normalized());
    } finally { p.stopBlink(); }
  }

  @Test public void doubleClickPublishesTheWordSelection() {
    EditPanel p = panel();
    try {
      int[] count = {0};
      p.setOnSelectionChanged(() -> count[0]++);
      mouse(p, MouseEvent.MOUSE_PRESSED, 2, 0, 2);
      mouse(p, MouseEvent.MOUSE_RELEASED, 2, 0, 2);
      assertEquals(1, count[0]);
      assertNotNull(p.getSelection());
    } finally { p.stopBlink(); }
  }

  @Test public void plainClickAndClearDoNotPublish() {
    EditPanel p = panel();
    try {
      int[] count = {0};
      p.setOnSelectionChanged(() -> count[0]++);
      mouse(p, MouseEvent.MOUSE_PRESSED, 2, 0, 1);
      mouse(p, MouseEvent.MOUSE_RELEASED, 2, 0, 1);
      assertEquals(0, count[0]);
      p.setSelection(RectMark.cells(0, 1, 0, 3));
      assertEquals(1, count[0]);
      p.clearSelection();
      assertEquals(1, count[0], "clearing does not replace PRIMARY");
    } finally { p.stopBlink(); }
  }

  @Test public void keyboardSelectionsPublishOnChange() {
    EditPanel p = panel();
    try {
      int[] count = {0};
      p.setOnSelectionChanged(() -> count[0]++);
      p.setSelection(FlowMark.cells(0, 1, 0, 3));
      assertEquals(1, count[0]);
      p.setSelection(p.getSelection().withCaret(0, 5));
      assertEquals(2, count[0]);
      p.setSelection(p.getSelection().withCaret(0, 1)); // empty seed
      assertEquals(2, count[0], "an empty selection seed still has no text");
    } finally { p.stopBlink(); }
  }
}
