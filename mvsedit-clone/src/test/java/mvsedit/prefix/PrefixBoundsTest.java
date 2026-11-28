package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The BOUNDS line command (ISPF "BOUNDS - Define Boundary Columns"): it shows
 * the boundary definition line (=BNDS>) above the marked line. The row is
 * display only: it never touches the file.
 */
public class PrefixBoundsTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void boundsShowsTheBoundaryLine() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "BNDS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(b.line(1).isBndsAbove());
    assertFalse(b.line(0).isBndsAbove());
    assertFalse(b.line(2).isBndsAbove());
    assertTrue(r.message.contains("BOUNDS"), r.message);
  }

  @Test public void theBoundaryLineIsDisplayOnly() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "BOUNDS");
    new PrefixEngine().apply(b, m);
    assertFalse(b.isDirty(), "the =BNDS> row is never part of the file");
    assertEquals("A", b.line(0).getText());
    assertEquals(2, b.size());
  }

  @Test public void runningItAgainTakesTheLineAway() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "BOUNDS");
    new PrefixEngine().apply(b, m);
    assertTrue(b.line(0).isBndsAbove());
    Map<Integer,String> m2 = new HashMap<>(); m2.put(0, "BNDS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m2);
    assertFalse(b.line(0).isBndsAbove());
    assertTrue(r.message.contains("removed"), r.message);
  }

  @Test public void everyIspfAbbreviationWorks() {
    for (String abbr : new String[]{"BOUNDS", "BOUND", "BNDS", "BND", "BOU"}) {
      Buffer b = buf("A", "B");
      Map<Integer,String> m = new HashMap<>(); m.put(0, abbr);
      PrefixEngine.Result r = new PrefixEngine().apply(b, m);
      assertTrue(r.ok, abbr + ": " + r.message);
      assertTrue(b.line(0).isBndsAbove(), abbr);
    }
  }

  @Test public void theAbbreviationsAreParsedAsTheSameCommand() {
    for (String abbr : new String[]{"BOUNDS", "BOUND", "BNDS", "BND", "BOU"}) {
      PrefixParser.Parsed p = PrefixParser.parse(abbr);
      assertTrue(p.valid, abbr);
      assertEquals("BOUNDS", p.op, abbr);
    }
  }

  @Test public void theCaretGoesOnTheBoundaryLine() {
    // after the command the caret is ON the =BNDS> row (the markers are typed
    // there), on the '<' marker (the left bound, a data column)
    Buffer b = buf("A", "B", "C");
    b.getProfile().leftBound = 7;
    Map<Integer,String> m = new HashMap<>(); m.put(1, "BOUNDS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(r.caretOnBnds);
    assertEquals(1, r.cursorRow);
    assertEquals(7, r.cursorCol);
  }

  @Test public void takingTheLineAwayLeavesTheCaretAlone() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "BOUNDS");
    new PrefixEngine().apply(b, m);
    Map<Integer,String> m2 = new HashMap<>(); m2.put(0, "BOUNDS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m2);
    assertFalse(r.caretOnBnds, "the =BNDS> row is gone: the caret stays on the data line");
    assertEquals(-1, r.cursorRow);
  }
}
