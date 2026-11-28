package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The BOUNDS command line: it sets the boundary columns (data columns) that
 * limit the shifts and the searches.
 */
public class PrimaryBoundsTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void boundsSetsTheTwoColumns() {
    Buffer b = buf("0123456789", "0123456789");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "BOUNDS 3 8", 20, 72);
    assertTrue(o.ok);
    assertEquals(3, b.getProfile().leftBound);
    assertEquals(8, b.getProfile().rightBound);
    assertTrue(o.message.contains("3"), o.message);
    assertTrue(o.message.contains("8"), o.message);
  }

  @Test public void boundsWithoutOperandsShowsTheSetting() {
    Buffer b = buf("0123456789");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "BOUNDS 3 8", 20, 72);
    String m = e.exec(b, "BOUNDS", 20, 72).message;
    assertTrue(m.contains("3") && m.contains("8"), m);
  }

  @Test public void boundsStarIsTheWholeRecord() {
    Buffer b = buf("0123456789");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "BOUNDS *", 20, 72);
    assertTrue(o.ok);
    assertEquals(1, b.getProfile().leftBound);
    assertEquals(b.dataWidth(), b.getProfile().rightBound);
  }

  @Test public void anImpossibleRangeIsRefused() {
    Buffer b = buf("0123456789");
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "BOUNDS 8 3", 20, 72).message; // left > right
    assertTrue(m.contains("Invalid"), m);
    m = e.exec(b, "BOUNDS 0 5", 20, 72).message; // column 0 does not exist
    assertTrue(m.contains("Invalid"), m);
    m = e.exec(b, "BOUNDS 1 9999", 20, 72).message; // beyond the record
    assertTrue(m.contains("Invalid"), m);
    // the setting did not change
    assertEquals(1, b.getProfile().leftBound);
    assertEquals(b.dataWidth(), b.getProfile().rightBound);
  }

  @Test public void oneColumnIsNotEnough() {
    Buffer b = buf("0123456789");
    String m = new PrimaryEngine().exec(b, "BOUNDS 3", 20, 72).message;
    assertTrue(m.contains("BOUNDS"), m);
  }

  @Test public void resetTakesTheBoundaryLinesAway() {
    Buffer b = buf("A", "B");
    b.line(0).setBndsAbove(true);
    b.line(1).setRulerAbove(true);
    new PrimaryEngine().exec(b, "RESET", 20, 72);
    assertFalse(b.line(0).isBndsAbove());
    assertFalse(b.line(1).isRulerAbove());
  }
}
