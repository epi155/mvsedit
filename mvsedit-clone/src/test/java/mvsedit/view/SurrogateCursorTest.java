package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.awt.event.MouseEvent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A UTF-8 4-byte character (a surrogate pair in Java) is one character and one
 * 3270 cell: the cursor and the mouse map cells to {@code char} columns, never
 * to the middle of the pair.
 */
public class SurrogateCursorTest {
  /** "A" + U+1F600 (two chars) + "BC": char indices 0, 1-2, 3, 4. */
  private static final String TEXT = "A\uD83D\uDE00BC";

  private static EditPanel panel() {
    Buffer b = new Buffer();
    b.getLines().add(new Line(TEXT));
    EditPanel p = new EditPanel(b);
    p.setSize(1200, 600);
    p.doLayout();
    return p;
  }

  private static void click(EditPanel p, int cell) {
    int cw = Math.max(1, p.cellWidth());
    int ch = Math.max(1, p.cellHeight());
    int x = ScreenGrid.screenCol(cell) * cw + cw / 2;
    int y = ch + ch / 2; // the Top marker row sits above the first data line
    long now = System.currentTimeMillis();
    p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_PRESSED, now, 0, x, y, 1, false,
        MouseEvent.BUTTON1));
    p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_RELEASED, now, 0, x, y, 1, false,
        MouseEvent.BUTTON1));
  }

  @Test public void cellsAndCharColumnsAgreeAroundThePair() {
    EditPanel p = panel();
    try {
      assertEquals(0, p.cellOffsetOf(0, 0));
      assertEquals(1, p.cellOffsetOf(0, 1)); // pair start
      assertEquals(1, p.cellOffsetOf(0, 2)); // low half: still the pair cell
      assertEquals(2, p.cellOffsetOf(0, 3)); // B
      assertEquals(3, p.cellOffsetOf(0, 4)); // C
      assertEquals(1, p.charColAtCell(0, 1));
      assertEquals(3, p.charColAtCell(0, 2));
      assertEquals(4, p.charColAtCell(0, 3)); // C
      assertEquals(5, p.charColAtCell(0, 4)); // one past the end
    } finally { p.stopBlink(); }
  }

  @Test public void aClickOnTheCellAfterThePairLandsOnTheNextCharacter() {
    EditPanel p = panel();
    try {
      click(p, 2); // third cell: B
      assertEquals(3, p.getGridCol());
      assertFalse(p.isInPrefix());
    } finally { p.stopBlink(); }
  }

  @Test public void aClickOnThePairLandsOnItsFirstChar() {
    EditPanel p = panel();
    try {
      click(p, 1); // second cell: the pair
      assertEquals(1, p.getGridCol());
    } finally { p.stopBlink(); }
  }
}
