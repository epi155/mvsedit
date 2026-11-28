package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The mask as the template of the new lines: {@code I}/{@code I[n]}, the first
 * line of an empty data set, {@code TS} and {@code TE}.
 */
public class InsertMaskTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  private Buffer masked(String mask, String... rows) {
    Buffer b = buf(rows);
    b.setLrecl(80); // the mask is wider than the sample rows
    b.getProfile().mask.setDraft(mask);
    b.getProfile().mask.commit();
    return b;
  }

  @Test public void insertStartsFromTheMask() {
    Buffer b = masked("  :____", "A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "I");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("  :____", b.line(1).getText());
    assertEquals(1, r.cursorRow);
    assertEquals(3, r.cursorCol, "the caret goes to the first non-blank of the mask");
  }

  @Test public void insertWithACountAppliesTheMaskToEveryRow() {
    Buffer b = masked("X___", "A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "I2");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("X___", b.line(1).getText());
    assertEquals("X___", b.line(2).getText());
    assertEquals(1, r.cursorRow);
    assertEquals(1, r.cursorCol);
  }

  @Test public void withoutAMaskTheInsertedRowsStayBlank() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "I");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertEquals("", b.line(1).getText());
    assertEquals(0, r.cursorCol);
  }

  @Test public void theCaretSkipsTheLeadingBlanksOfTheMask() {
    Buffer b = masked("     T", "A");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "I");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertEquals(6, r.cursorCol);
  }

  @Test public void theFirstLineOfAnEmptyDataSetGetsTheMask() {
    Buffer b = masked("_____");
    PrefixEngine.Result mr = new PrefixEngine().applyMarkers(b, "I", "");
    assertTrue(mr.ok, mr.message);
    assertEquals("_____", b.line(0).getText());
  }

  @Test public void textSplitKeepsTheMaskOnTheNewRowsAndOverTheTail() {
    Buffer b = masked("....:....");
    b.getLines().add(new Line("ABCDE"));
    Map<Integer,String> m = new HashMap<>(); m.put(0, "TS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m, 0, 2, 6);
    assertTrue(r.ok, r.message);
    assertEquals("AB", b.line(0).getText());
    // one pending row between the head and the tail
    assertEquals("....:....", b.line(1).getText());
    // the tail starts from the mask, the moved text lands on its own columns
    assertEquals("..CDE....", b.line(2).getText());
  }

  @Test public void textEntryRowsStartFromTheMask() {
    Buffer b = masked("  DATA  ");
    b.getLines().add(new Line("A"));
    int first = TextEntry.start(b, 0, 2);
    assertEquals("  DATA", b.line(first).getText());
    assertEquals("  DATA", b.line(first + 1).getText());
    assertTrue(b.line(first).isTextEntry());
  }
}
