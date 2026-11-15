package mvsedit.control;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.view.RowFlags;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static mvsedit.control.ScreenCursor.Area.*;

/**
 * Cursor navigation with the four virtual rows: =COLS> ruler, then =BNDS>,
 * then =TABS>, then =MASK>, then the data line they belong to.
 */
public class MaskCursorTest {
  private ScreenCursor.View view() {
    Buffer b = new Buffer();
    for (int i = 0; i < 10; i++) b.getLines().add(new Line("row " + i));
    b.line(3).setRulerAbove(true);
    b.line(3).setBndsAbove(true);
    b.line(3).setTabsAbove(true);
    b.line(3).setMaskAbove(true);
    return new ScreenCursor.View(0, 22, 72, 10, 0, 73, true, false, 80, 80, 0,
        RowFlags.of(b), 0, 9, null);
  }

  @Test public void theVirtualRowsExposeTheFlags() {
    ScreenCursor.View v = view();
    assertTrue(v.hasRuler(3));
    assertTrue(v.hasBnds(3));
    assertTrue(v.hasTabs(3));
    assertTrue(v.hasMask(3));
    assertEquals(1, v.firstVirtual(3)); // ruler first
    assertEquals(-1, v.firstVirtual(4));
  }

  @Test public void goingUpFromTheLineCrossesMaskThenTabsThenBndsThenRuler() {
    ScreenCursor c = ScreenCursor.atData(3, 10);
    c.up(view());
    assertEquals(MASK, c.getArea());
    assertEquals(3, c.getRow());
    c.up(view());
    assertEquals(TABS, c.getArea());
    c.up(view());
    assertEquals(BNDS, c.getArea());
    c.up(view());
    assertEquals(RULER, c.getArea());
    c.up(view());
    assertEquals(DATA, c.getArea());
    assertEquals(2, c.getRow());
  }

  @Test public void newLineWalksThroughTheFourVirtualRowsThenTheLine() {
    ScreenCursor c = ScreenCursor.atCommand(5);
    c.newLine(view());
    assertEquals(DATA, c.getArea());
    assertEquals(0, c.getRow());
    c.newLine(view());
    c.newLine(view());
    assertEquals(DATA, c.getArea());
    assertEquals(2, c.getRow());
    c.newLine(view());
    assertEquals(RULER, c.getArea());
    assertEquals(3, c.getRow());
    c.newLine(view());
    assertEquals(BNDS, c.getArea());
    c.newLine(view());
    assertEquals(TABS, c.getArea());
    c.newLine(view());
    assertEquals(MASK, c.getArea());
    c.newLine(view());
    assertEquals(DATA, c.getArea());
    assertEquals(3, c.getRow());
  }

  @Test public void maskRowTabGoesToTheLinePrefix() {
    ScreenCursor c = ScreenCursor.atMask(3, 10);
    c.tab(view());
    assertEquals(DATA, c.getArea());
    assertEquals(3, c.getRow());
    assertEquals(1, c.getCol()); // first prefix cell (col 2)
  }

  @Test public void theMaskRowAcceptsTypingButIsNotATextCell() {
    assertFalse(ScreenCursor.atMask(3, 10).isProtected(), "the mask text is typed here");
    assertEquals(MASK, ScreenCursor.atMask(3, 10).getArea());
  }

  @Test public void firstVirtualOfRow4IsMinusOne() {
    ScreenCursor.View v = view();
    assertEquals(-1, v.firstVirtual(4));
  }
}
