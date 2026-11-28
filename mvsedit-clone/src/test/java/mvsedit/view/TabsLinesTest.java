package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The virtual =TABS> row woven above its data line, after the ruler and =BNDS>. */
public class TabsLinesTest {
  @Test public void theTabsRowWeavesBeforeItsLine() {
    boolean[] tabs = new boolean[10];
    tabs[5] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 10, new boolean[10], null, null, null, tabs);
    StringBuilder sb = new StringBuilder();
    for (VisibleLines.Item it : w.items)
      sb.append(it.gap ? "G" + it.count : it.ruler ? "R" + it.row
          : it.bnds ? "B" + it.row : it.tabs ? "T" + it.row : "D" + it.row).append(',');
    assertEquals("D0,D1,D2,D3,D4,T5,D5,D6,D7,D8,D9,", sb.toString());
  }

  @Test public void rulerBoundaryAndTabsStayInThatOrder() {
    boolean[] rul = new boolean[4];
    boolean[] bnds = new boolean[4];
    boolean[] tabs = new boolean[4];
    rul[1] = bnds[1] = tabs[1] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 4, new boolean[4], rul, null, bnds, tabs);
    StringBuilder sb = new StringBuilder();
    for (VisibleLines.Item it : w.items)
      sb.append(it.ruler ? "R" : it.bnds ? "B" : it.tabs ? "T" : "D").append(it.row).append(',');
    assertEquals("D0,R1,B1,T1,D1,D2,D3,", sb.toString());
  }

  @Test public void theTabsRowNeedsRoomWithItsLine() {
    boolean[] tabs = new boolean[10];
    tabs[0] = true;
    // capacity 2 (rows=3 with the top marker): the tab row + line 0 fit
    VisibleLines.Win w = VisibleLines.window(0, 3, 10, new boolean[10], null, null, null, tabs);
    assertEquals(2, w.items.size());
    assertTrue(w.items.get(0).tabs);
    assertEquals(0, w.items.get(1).row);
    // capacity 1: neither is drawn (never a lone tab row)
    VisibleLines.Win tight = VisibleLines.window(0, 2, 10, new boolean[10], null, null, null, tabs);
    assertTrue(tight.items.isEmpty());
  }

  @Test public void tabsFlagsSnapshot() {
    java.util.List<Line> lines = java.util.Arrays.asList(new Line("a"), new Line("b"));
    lines.get(1).setTabsAbove(true);
    assertArrayEquals(new boolean[] {false, true}, VisibleLines.tabsFlags(lines));
  }

  @Test public void theCaretRowIsTheDataRowNotTheTabsRow() {
    Buffer b = new Buffer();
    for (int i = 0; i < 4; i++) b.getLines().add(new Line("r" + i));
    b.line(1).setTabsAbove(true);
    VisibleLines.Win w = VisibleLines.window(0, 30, 4, RowFlags.of(b));
    assertEquals(0, VisibleLines.dataRowIndex(w, 0));
    assertEquals(2, VisibleLines.dataRowIndex(w, 1)); // not 1 (the =TABS> row)
  }

  @Test public void theTabsRowIsNeverAHexadecimalRow() {
    Buffer b = new Buffer();
    for (int i = 0; i < 3; i++) b.getLines().add(new Line("r" + i));
    b.line(1).setTabsAbove(true);
    VisibleLines.Win w = VisibleLines.window(0, 30, 3, RowFlags.of(b), mvsedit.model.HexMode.VERT);
    for (VisibleLines.Item it : w.items) assertFalse(it.tabs && it.isHexPart());
  }
}
