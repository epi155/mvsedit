package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.HexMode;
import mvsedit.model.Line;
import mvsedit.scroll.ScrollEngine;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** HIDE display mode: no placeholder rows and an underlined preceding line. */
public class HideLinesTest {
  private RowFlags flags(boolean[] excluded) {
    return RowFlags.of(excluded, null, null, null);
  }

  private VisibleLines.Win window(int top, int rows, int size, boolean[] excluded, boolean hide) {
    return VisibleLines.window(top, rows, size, flags(excluded), null, null, null, null, null,
        HexMode.OFF, hide);
  }

  private String pattern(VisibleLines.Win w) {
    StringBuilder sb = new StringBuilder();
    for (VisibleLines.Item it : w.items) {
      sb.append(it.gap ? "G" + it.count : "D" + it.row).append(',');
    }
    return sb.toString();
  }

  @Test public void hideRemovesThePlaceholdersBetweenDataRows() {
    boolean[] ex = new boolean[10];
    ex[2] = ex[3] = ex[4] = true;
    ex[7] = true;
    assertEquals("D0,D1,D5,D6,D8,D9,", pattern(window(0, 30, 10, ex, true)));
  }

  @Test public void hideRemovesTheLeadingPlaceholder() {
    boolean[] ex = {true, true, false, false};
    VisibleLines.Win w = window(0, 30, 4, ex, true);
    assertEquals("D2,D3,", pattern(w));
    assertTrue(w.showTop);
  }

  @Test public void hideFillsTheCapacityWithTheFollowingVisibleRows() {
    boolean[] ex = new boolean[10];
    for (int i = 0; i < 5; i++) ex[i] = true;
    // 5 screen rows, the top marker takes one: 4 data rows fit, no placeholder
    VisibleLines.Win w = window(0, 5, 10, ex, true);
    assertEquals("D5,D6,D7,D8,", pattern(w));
    assertFalse(w.showBottom);
  }

  @Test public void theUnderlineFollowsTheHiddenRun() {
    boolean[] ex = new boolean[10];
    ex[2] = ex[3] = true;
    RowFlags f = flags(ex);
    assertTrue(VisibleLines.underlinesLineNumber(f, 1, 10, true));
    assertFalse(VisibleLines.underlinesLineNumber(f, 1, 10, false));
    assertFalse(VisibleLines.underlinesLineNumber(f, 0, 10, true));
    assertFalse(VisibleLines.underlinesLineNumber(f, 4, 10, true));
    assertFalse(VisibleLines.underlinesLineNumber(f, 9, 10, true)); // last row
  }

  @Test public void theTopMarkerCarriesTheUnderlineForALeadingRun() {
    boolean[] ex = new boolean[4];
    ex[0] = true;
    assertTrue(VisibleLines.underlinesTopMarker(flags(ex), 4, true));
    assertFalse(VisibleLines.underlinesTopMarker(flags(ex), 4, false));
    assertFalse(VisibleLines.underlinesTopMarker(flags(new boolean[4]), 4, true));
  }

  @Test public void bottomWithHideShowsTheLastVisibleRows() {
    Buffer b = new Buffer();
    for (int i = 0; i < 10; i++) b.getLines().add(new Line("r" + i));
    for (int i = 5; i < 10; i++) b.setExcluded(i, true);
    b.getProfile().hideExcluded = true;
    new ScrollEngine().bottom(b, 3);
    assertEquals(2, b.getTopLine(), "walk back over the three visible rows");
  }
}
