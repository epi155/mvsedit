package mvsedit.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The tab definitions of the =TABS> row: marks, software fields, navigation. */
public class TabStopsTest {
  @Test public void marksAreKeyedByDataColumn() {
    TabStops t = new TabStops();
    t.set(10, '-');
    t.set(20, '*');
    t.set(30, '_');
    assertEquals('-', t.markAt(10));
    assertEquals('*', t.markAt(20));
    assertEquals('_', t.markAt(30));
    assertEquals(' ', t.markAt(11));
    assertEquals(3, t.size());
    assertTrue(t.hasSoftware());
    assertTrue(t.hasHardware());
  }

  @Test public void onlyTheThreeMarksAreAccepted() {
    TabStops t = new TabStops();
    t.set(5, 'X');
    t.set(0, '-');
    assertTrue(t.isEmpty());
  }

  @Test public void clearingOneMarkLeavesTheOthers() {
    TabStops t = new TabStops();
    t.set(5, '-');
    t.set(6, '-');
    t.clear(5);
    assertEquals(' ', t.markAt(5));
    assertEquals('-', t.markAt(6));
  }

  @Test public void consecutiveMarksFormOneSoftwareField() {
    TabStops t = new TabStops();
    for (int c = 10; c <= 14; c++) t.set(c, '-');
    t.set(12, '_'); // mixed markers still belong to the same field
    t.set(20, '-');
    List<int[]> f = t.softwareFields();
    assertEquals(2, f.size());
    assertArrayEquals(new int[] { 10, 14 }, f.get(0));
    assertArrayEquals(new int[] { 20, 20 }, f.get(1));
  }

  @Test public void theNextSoftwareFieldWrapsAround() {
    TabStops t = new TabStops();
    t.set(10, '-');
    t.set(12, '-');
    t.set(30, '-');
    assertArrayEquals(new int[] { 12, 12 }, t.nextSoftwareField(10));
    assertArrayEquals(new int[] { 30, 30 }, t.nextSoftwareField(12));
    assertArrayEquals(new int[] { 10, 10 }, t.nextSoftwareField(30)); // wrap
    assertNull(new TabStops().nextSoftwareField(1));
  }

  @Test public void theSoftwareFieldAfterDoesNotWrap() {
    TabStops t = new TabStops();
    t.set(10, '-');
    t.set(12, '-');
    t.set(30, '-');
    assertArrayEquals(new int[] { 10, 10 }, t.softwareFieldAfter(0));
    assertArrayEquals(new int[] { 12, 12 }, t.softwareFieldAfter(10));
    assertArrayEquals(new int[] { 30, 30 }, t.softwareFieldAfter(12));
    assertNull(t.softwareFieldAfter(30), "no wrap: past the last tab");
  }

  @Test public void thePreviousSoftwareFieldWrapsToo() {
    TabStops t = new TabStops();
    t.set(10, '-');
    t.set(30, '-');
    assertArrayEquals(new int[] { 10, 10 }, t.previousSoftwareField(30));
    assertArrayEquals(new int[] { 30, 30 }, t.previousSoftwareField(10)); // wrap
  }

  @Test public void aSoftwareFieldStopsOnItsFirstNonblank() {
    int[] f = { 10, 14 };
    assertEquals(11, TabStops.fieldTarget(f, "          12345"));
    assertEquals(10, TabStops.fieldTarget(f, "               ")); // all blanks: the beginning
    assertEquals(10, TabStops.fieldTarget(f, "short"));             // field past the text
  }

  @Test public void hardwareTargetsAreOneSpaceRightOfTheAsterisk() {
    TabStops t = new TabStops();
    t.set(20, '*');
    t.set(40, '*');
    assertEquals(21, t.nextHardware(10, 80));
    assertEquals(41, t.nextHardware(21, 80));
    assertEquals(21, t.nextHardware(41, 80)); // wrap
    assertEquals(21, t.previousHardware(41, 80));
    assertEquals(41, t.previousHardware(21, 80)); // wrap
    assertEquals(-1, new TabStops().nextHardware(1, 80));
  }

  @Test public void theTargetNeverGoesPastTheRecord() {
    TabStops t = new TabStops();
    t.set(80, '*');
    assertEquals(80, t.nextHardware(1, 80));
  }

  @Test public void theRowTextFollowsTheHorizontalScroll() {
    TabStops t = new TabStops();
    t.set(3, '-');
    t.set(5, '*');
    assertEquals("  - * ", t.text(0, 6));
    assertEquals("- *   ", t.text(2, 6)); // starts at column 3 (1-based)
    assertEquals("      ", t.text(10, 6));
  }
}
