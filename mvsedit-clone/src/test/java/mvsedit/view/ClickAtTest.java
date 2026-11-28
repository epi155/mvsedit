package mvsedit.view;

import org.junit.jupiter.api.Test;

import static mvsedit.view.EditPanel.ClickArea.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ClickAtTest {
  // 80-col screen, cw=10 ch=20, 10-line file at top: top marker + 10 data rows
  private VisibleLines.Win win() {
    return VisibleLines.window(0, 30, 10, new boolean[10]);
  }

  @Test public void topMarkerRow() {
    EditPanel.Click k = EditPanel.clickAt(35, 5, 10, 20, 0, win());
    assertEquals(TOPMARK, k.area);
    assertEquals(3, k.col);
  }

  @Test public void theTappIsNotAddressable() {
    // col 1 is the technical blank: clicking it does nothing
    EditPanel.Click t = EditPanel.clickAt(5, 25, 10, 20, 0, win());
    assertEquals(NONE, t.area);
  }

  @Test public void dataCells() {
    // first data row (screen row 1), the second prefix cell (screen col 3)
    EditPanel.Click p = EditPanel.clickAt(25, 25, 10, 20, 0, win());
    assertEquals(PREFIX, p.area);
    assertEquals(0, p.row);
    assertEquals(1, p.col); // the cell index (1), not the screen column
    // the fourth prefix cell (screen col 5)
    EditPanel.Click p3 = EditPanel.clickAt(45, 25, 10, 20, 0, win());
    assertEquals(PREFIX, p3.area);
    assertEquals(3, p3.col);
    // the separator (screen col 8)
    EditPanel.Click g = EditPanel.clickAt(75, 25, 10, 20, 0, win());
    assertEquals(GAP, g.area);
    // the first text cell (screen col 9) -> data col 0 (+leftCol)
    EditPanel.Click d = EditPanel.clickAt(85, 25, 10, 20, 5, win());
    assertEquals(DATA, d.area);
    assertEquals(0, d.row);
    assertEquals(5, d.col);
    // screen col 12 -> data col 3 (+leftCol)
    EditPanel.Click d3 = EditPanel.clickAt(115, 25, 10, 20, 5, win());
    assertEquals(DATA, d3.area);
    assertEquals(8, d3.col);
    // third data row
    EditPanel.Click d2 = EditPanel.clickAt(95, 65, 10, 20, 0, win());
    assertEquals(DATA, d2.area);
    assertEquals(2, d2.row);
  }

  @Test public void bottomAndBelow() {
    // short file: bottom marker right after data
    VisibleLines.Win m = VisibleLines.window(0, 30, 3, new boolean[3]);
    assertTrue(m.showBottom);
    EditPanel.Click b = EditPanel.clickAt(100, (1 + 3) * 20 + 5, 10, 20, 0, m);
    assertEquals(BOTMARK, b.area);
    EditPanel.Click w = EditPanel.clickAt(100, (1 + 3 + 2) * 20 + 5, 10, 20, 0, m);
    assertEquals(BELOW, w.area);
    assertEquals(2, w.row);
  }

  @Test public void placeholderRowIsALineCommandStop() {
    boolean[] ex = new boolean[10];
    ex[1] = ex[2] = true;
    VisibleLines.Win m = VisibleLines.window(0, 30, 10, ex);
    // screen rows: 0 top marker, 1 data0, 2 placeholder, 3 data3
    EditPanel.Click p = EditPanel.clickAt(25, 2 * 20 + 5, 10, 20, 0, m);
    assertEquals(PLACE, p.area);
    assertEquals(1, p.row);   // first hidden row of the run
    assertEquals(2, p.col);   // the screen column of the line-command field
    EditPanel.Click msg = EditPanel.clickAt(95, 2 * 20 + 5, 10, 20, 0, m);
    assertEquals(PLACE, msg.area);
    assertEquals(1, msg.row);
    assertEquals(9, msg.col); // message cells too (protected: typing locks)
    EditPanel.Click d = EditPanel.clickAt(25, 3 * 20 + 5, 10, 20, 0, m);
    assertEquals(PREFIX, d.area);
    assertEquals(3, d.row);
  }

  @Test public void outsideIsNone() {
    assertEquals(NONE, EditPanel.clickAt(-5, 5, 10, 20, 0, win()).area);
    assertEquals(NONE, EditPanel.clickAt(5, -5, 10, 20, 0, win()).area);
    assertEquals(NONE, EditPanel.clickAt(5, 5, 0, 20, 0, win()).area);
  }

  @Test public void rulerRowIsAStop() {
    boolean[] rul = new boolean[10];
    rul[0] = rul[2] = true;
    VisibleLines.Win m = VisibleLines.window(0, 30, 10, new boolean[10], rul);
    // screen rows: 0 top marker, 1 R0, 2 D0, 3 D1, 4 R2, 5 D2
    EditPanel.Click r = EditPanel.clickAt(25, 1 * 20 + 5, 10, 20, 0, m);
    assertEquals(RULER, r.area);
    assertEquals(0, r.row);
    EditPanel.Click d = EditPanel.clickAt(25, 2 * 20 + 5, 10, 20, 0, m);
    assertEquals(PREFIX, d.area);
    assertEquals(0, d.row);
    EditPanel.Click r2 = EditPanel.clickAt(95, 4 * 20 + 5, 10, 20, 0, m);
    assertEquals(RULER, r2.area);
    assertEquals(2, r2.row);
  }

  @Test public void hexRowsCarryTheirNibbleRowAndTheFileColumn() {
    boolean[] hex = new boolean[10];
    hex[1] = true;
    VisibleLines.Win m = VisibleLines.window(0, 30, 10, new boolean[10], null, hex);
    // screen rows: 0 top marker, 1 D0, 2 D1, 3 hex1-hi, 4 hex1-lo, 5 D2
    // (the block is closed by a graphic rule: it costs no text row)
    EditPanel.Click hi = EditPanel.clickAt(95, 3 * 20 + 5, 10, 20, 0, m);
    assertEquals(HEX, hi.area);
    assertEquals(1, hi.row);
    assertEquals(1, hi.col);  // the text column of the nibble (screen col 9 -> data col 0)
    assertEquals(1, hi.part); // the high-nibble row
    EditPanel.Click lo = EditPanel.clickAt(95, 4 * 20 + 5, 10, 20, 0, m);
    assertEquals(HEX, lo.area);
    assertEquals(1, lo.row);
    assertEquals(1, lo.col);
    assertEquals(2, lo.part); // the low-nibble row
    // the prefix cells of a hex row have no column: the handler ignores them
    assertEquals(HEX, EditPanel.clickAt(25, 3 * 20 + 5, 10, 20, 0, m).area);
    assertTrue(EditPanel.clickAt(25, 3 * 20 + 5, 10, 20, 0, m).col < 0);
    // the character row above them is still addressable
    EditPanel.Click d1 = EditPanel.clickAt(25, 2 * 20 + 5, 10, 20, 0, m);
    assertEquals(PREFIX, d1.area);
    assertEquals(1, d1.row);
    EditPanel.Click d2 = EditPanel.clickAt(25, 5 * 20 + 5, 10, 20, 0, m);
    assertEquals(PREFIX, d2.area);
    assertEquals(2, d2.row);
  }
}
