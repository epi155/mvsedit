package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The virtual =MASK> row woven above its data line, after ruler, =BNDS> and =TABS>. */
public class MaskLinesTest {
  @Test public void theMaskRowWeavesBeforeItsLine() {
    boolean[] mask = new boolean[10];
    mask[5] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 10, new boolean[10], null, null, null, null, mask);
    StringBuilder sb = new StringBuilder();
    for (VisibleLines.Item it : w.items)
      sb.append(it.gap ? "G" + it.count : it.ruler ? "R" + it.row
          : it.bnds ? "B" + it.row : it.tabs ? "T" + it.row
          : it.mask ? "M" + it.row : "D" + it.row).append(',');
    assertEquals("D0,D1,D2,D3,D4,M5,D5,D6,D7,D8,D9,", sb.toString());
  }

  @Test public void rulerBoundaryTabsAndMaskStayInThatOrder() {
    boolean[] rul = new boolean[4];
    boolean[] bnds = new boolean[4];
    boolean[] tabs = new boolean[4];
    boolean[] mask = new boolean[4];
    rul[1] = bnds[1] = tabs[1] = mask[1] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 4, new boolean[4], rul, null, bnds, tabs, mask);
    StringBuilder sb = new StringBuilder();
    for (VisibleLines.Item it : w.items)
      sb.append(it.ruler ? "R" : it.bnds ? "B" : it.tabs ? "T" : it.mask ? "M" : "D")
          .append(it.row).append(',');
    assertEquals("D0,R1,B1,T1,M1,D1,D2,D3,", sb.toString());
  }

  @Test public void theMaskRowNeedsRoomWithItsLine() {
    boolean[] mask = new boolean[10];
    mask[0] = true;
    VisibleLines.Win w = VisibleLines.window(0, 3, 10, new boolean[10], null, null, null, null, mask);
    assertEquals(2, w.items.size());
    assertTrue(w.items.get(0).mask);
    assertEquals(0, w.items.get(1).row);
    VisibleLines.Win tight = VisibleLines.window(0, 2, 10, new boolean[10], null, null, null, null, mask);
    assertTrue(tight.items.isEmpty(), "never a lone mask row");
  }

  @Test public void maskFlagsSnapshot() {
    java.util.List<Line> lines = java.util.Arrays.asList(new Line("a"), new Line("b"));
    lines.get(1).setMaskAbove(true);
    assertArrayEquals(new boolean[] {false, true}, VisibleLines.maskFlags(lines));
  }

  @Test public void theCaretRowIsTheDataRowNotTheMaskRow() {
    Buffer b = new Buffer();
    for (int i = 0; i < 4; i++) b.getLines().add(new Line("r" + i));
    b.line(1).setMaskAbove(true);
    VisibleLines.Win w = VisibleLines.window(0, 30, 4, RowFlags.of(b));
    assertEquals(0, VisibleLines.dataRowIndex(w, 0));
    assertEquals(2, VisibleLines.dataRowIndex(w, 1)); // not 1 (the =MASK> row)
  }

  @Test public void theMaskRowIsNeverAHexadecimalRow() {
    Buffer b = new Buffer();
    for (int i = 0; i < 3; i++) b.getLines().add(new Line("r" + i));
    b.line(1).setMaskAbove(true);
    VisibleLines.Win w = VisibleLines.window(0, 30, 3, RowFlags.of(b), mvsedit.model.HexMode.VERT);
    for (VisibleLines.Item it : w.items) assertFalse(it.mask && it.isHexPart());
  }
}
