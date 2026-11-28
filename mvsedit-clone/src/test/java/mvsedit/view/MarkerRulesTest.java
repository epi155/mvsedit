package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class MarkerRulesTest {
  @Test public void topOnlyAtTrueTop() {
    assertTrue(MarkerRules.showTop(0));
    assertFalse(MarkerRules.showTop(5));
  }
  @Test public void smallFileShowsBoth() {
    MarkerRules.Result r = MarkerRules.compute(0, 20, 5);
    assertTrue(r.showTop);
    assertEquals(5, r.drawn);
    assertTrue(r.showBottom);
  }
  @Test public void fullScreenNoBlanks() {
    // 80x24 panel rows = 22: 19-line file at top -> top + 19 + bottom + message = 22
    MarkerRules.Result r = MarkerRules.compute(0, 22, 19);
    assertTrue(r.showTop);
    assertEquals(19, r.drawn);
    assertTrue(r.showBottom);
  }
  @Test public void scrolledHidesTop() {
    MarkerRules.Result r = MarkerRules.compute(10, 20, 100);
    assertFalse(r.showTop);
    assertEquals(20, r.drawn); // rows - nothing reserved (message is in the status bar)
    assertFalse(r.showBottom);
  }
  @Test public void bottomOnlyWhenFits() {
    // last page: 100 lines, top=85, rows=20 -> top hidden, 15 drawn, bottom fits (15+0+1+1<=20)
    MarkerRules.Result r = MarkerRules.compute(85, 20, 100);
    assertFalse(r.showTop);
    assertEquals(15, r.drawn);
    assertTrue(r.showBottom);
    // full page ending at last line but no room for marker: top=0,size=19,rows=20
    MarkerRules.Result full = MarkerRules.compute(0, 20, 19);
    assertTrue(full.showTop);
    assertEquals(19, full.drawn);
    assertFalse(full.showBottom);
  }
  @Test public void pageCapacity() {
    assertEquals(19, MarkerRules.pageCapacity(20, 0));  // top marker reserved
    assertEquals(20, MarkerRules.pageCapacity(20, 10)); // full width, no markers
    assertTrue(MarkerRules.pageCapacity(0, 0) >= 1);
  }
  @Test public void cursorOffset() {
    assertEquals(2, MarkerRules.cursorBaseOffset(true));
    assertEquals(1, MarkerRules.cursorBaseOffset(false));
    assertEquals(2 * 18, MarkerRules.cursorRowToY(0, 18, true));
    assertEquals(1 * 18, MarkerRules.cursorRowToY(0, 18, false));
  }
}
