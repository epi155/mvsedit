package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * EXCLUDE (X) hides the matching line; the search stays in exclude mode, so
 * F5/RFIND hides the *next* occurrence too (ISPF: F5 repeats the last
 * command).
 */
public class ExcludeNextTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void theFirstExcludeHidesTheFirstMatch() {
    Buffer b = buf("aaa one", "keep", "aaa two");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Line 1 excluded", e.exec(b, "X aaa", 20, 72).message);
    assertTrue(b.line(0).isExcluded());
    assertFalse(b.line(1).isExcluded());
  }

  @Test public void rfindAfterAnExcludeHidesTheNextOne() {
    Buffer b = buf("aaa one", "keep", "aaa two", "keep", "aaa three");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Line 1 excluded", e.exec(b, "X aaa", 20, 72).message);
    assertEquals("Line 3 excluded", e.exec(b, "RFIND", 20, 72).message);
    assertTrue(b.line(2).isExcluded());
    assertEquals("Line 5 excluded", e.exec(b, "RFIND", 20, 72).message);
    assertTrue(b.line(4).isExcluded());
    assertFalse(b.line(1).isExcluded());
    assertFalse(b.line(3).isExcluded());
  }

  @Test public void theEqualsRepeatAlsoHidesTheNextOne() {
    Buffer b = buf("aaa one", "keep", "aaa two");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "X aaa", 20, 72);
    assertEquals("Line 3 excluded", e.exec(b, "=", 20, 72).message);
    assertTrue(b.line(2).isExcluded());
  }

  @Test public void theNextOccurrenceIsNotSkipped() {
    // the hit is on column 6, the next one on column 1 of the following line
    Buffer b = buf("xxxxx aaa", "aaa yyy");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Line 1 excluded", e.exec(b, "X aaa", 20, 72).message);
    assertEquals("Line 2 excluded", e.exec(b, "RFIND", 20, 72).message);
    assertTrue(b.line(1).isExcluded());
  }

  @Test public void theBottomIsArmedAndTheChainRestarts() {
    Buffer b = buf("aaa one", "keep");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "X aaa", 20, 72);
    assertEquals("Bottom of data reached", e.exec(b, "RFIND", 20, 72).message);
    // the line is already hidden: nothing more to hide
    assertEquals("Bottom of data reached", e.exec(b, "RFIND", 20, 72).message);
  }

  @Test public void aPlainFindEndsTheExcludeChain() {
    Buffer b = buf("aaa one", "keep", "aaa two");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "X aaa", 20, 72);
    // a fresh FIND is a find: it does not hide, and the next F5 finds too
    assertEquals("Found at line 1", e.exec(b, "FIND aaa", 20, 72).message);
    assertFalse(b.line(0).isExcluded());
    assertEquals("Found at line 3", e.exec(b, "RFIND", 20, 72).message);
    assertFalse(b.line(2).isExcluded());
  }

  @Test public void showAllEndsTheExcludeChain() {
    Buffer b = buf("aaa one", "keep", "aaa two");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "X aaa", 20, 72);
    e.exec(b, "SHOW", 20, 72); // shows every hidden line
    assertFalse(b.line(0).isExcluded());
    // F5 is a plain find again: it locates the next occurrence, it does not hide it
    assertEquals("Found at line 3", e.exec(b, "RFIND", 20, 72).message);
    assertFalse(b.line(2).isExcluded());
  }

  @Test public void theChangeChainNeverHidesALine() {
    Buffer b = buf("aaa one", "aaa two", "aaa three");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "X aaa", 20, 72);
    e.exec(b, "CHANGE aaa bbb", 20, 72); // a change is not an exclude
    e.exec(b, "RFIND", 20, 72);         // the change chain locates, it does not hide
    assertFalse(b.line(1).isExcluded());
    assertFalse(b.line(2).isExcluded());
  }

  @Test public void excludeAllStillCountsOnlyTheVisibleLines() {
    Buffer b = buf("aaa one", "aaa two", "keep");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("2 lines excluded", e.exec(b, "X aaa ALL", 20, 72).message);
    assertTrue(b.line(0).isExcluded() && b.line(1).isExcluded());
    assertFalse(b.line(2).isExcluded());
  }
}
