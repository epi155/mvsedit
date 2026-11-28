package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The TABS line command (ISPF "TABS - Define Tabs"): it shows the tab
 * definition line (=TABS>) above the marked line. The row is display only: it
 * never touches the file, and the definitions live in the session profile.
 */
public class PrefixTabsTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void tabsShowsTheDefinitionLine() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "TABS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(b.line(1).isTabsAbove());
    assertFalse(b.line(0).isTabsAbove());
    assertFalse(b.line(2).isTabsAbove());
    assertTrue(r.message.contains("TABS"), r.message);
  }

  @Test public void theDefinitionLineIsDisplayOnly() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "TABS");
    new PrefixEngine().apply(b, m);
    assertFalse(b.isDirty(), "the =TABS> row is never part of the file");
    assertEquals("A", b.line(0).getText());
    assertEquals(2, b.size());
  }

  @Test public void tabIsAnAliasOfTabs() {
    PrefixParser.Parsed p = PrefixParser.parse("TAB");
    assertTrue(p.valid);
    assertEquals("TABS", p.op);
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "TAB");
    assertTrue(new PrefixEngine().apply(b, m).ok);
    assertTrue(b.line(0).isTabsAbove());
  }

  @Test public void theDefinitionsSurviveTheRemovalOfTheRow() {
    Buffer b = buf("A", "B");
    b.getProfile().tabs.set(10, '-');
    Map<Integer,String> m = new HashMap<>(); m.put(0, "TABS");
    new PrefixEngine().apply(b, m);
    b.setTabsAbove(0, false); // D on the =TABS> row
    assertEquals('-', b.getProfile().tabs.markAt(10), "the marks live in the profile");
  }

  @Test public void theCaretGoesOnTheDefinitionLine() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "TABS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(r.caretOnTabs);
    assertEquals(1, r.cursorRow);
    assertEquals(1, r.cursorCol); // the first data column
  }
}
