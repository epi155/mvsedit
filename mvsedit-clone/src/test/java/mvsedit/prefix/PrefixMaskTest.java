package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The MASK line command (ISPF "MASK - define a line mask"): it shows the mask
 * definition line (=MASK>) above the marked line. The row is display only: it
 * never touches the file, and the mask lives in the session profile.
 */
public class PrefixMaskTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void maskShowsTheDefinitionLine() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "MASK");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(b.line(1).isMaskAbove());
    assertFalse(b.line(0).isMaskAbove());
    assertFalse(b.line(2).isMaskAbove());
    assertTrue(r.message.contains("MASK"), r.message);
  }

  @Test public void theDefinitionLineIsDisplayOnly() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "MASK");
    new PrefixEngine().apply(b, m);
    assertFalse(b.isDirty(), "the =MASK> row is never part of the file");
    assertEquals("A", b.line(0).getText());
    assertEquals(2, b.size());
  }

  @Test public void onlyOneMaskRowAtATime() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "MASK");
    new PrefixEngine().apply(b, m);
    m.clear(); m.put(2, "MASK");
    new PrefixEngine().apply(b, m);
    assertFalse(b.line(0).isMaskAbove(), "the previous =MASK> row moves away");
    assertTrue(b.line(2).isMaskAbove());
  }

  @Test public void theMaskSurvivesTheRemovalOfTheRow() {
    Buffer b = buf("A", "B");
    b.getProfile().mask.setDraft("____");
    b.getProfile().mask.commit();
    Map<Integer,String> m = new HashMap<>(); m.put(0, "MASK");
    new PrefixEngine().apply(b, m);
    b.setMaskAbove(0, false); // D on the =MASK> row
    assertEquals("____", b.getProfile().mask.defined(), "the mask lives in the profile");
  }

  @Test public void theCaretGoesOnTheDefinitionLine() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "MASK");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(r.caretOnMask);
    assertFalse(r.caretOnTabs);
    assertEquals(1, r.cursorRow);
    assertEquals(1, r.cursorCol); // the first data column
  }

  @Test public void maskIsRejectedInView(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
      throws Exception {
    java.nio.file.Path p = dir.resolve("v.txt");
    java.nio.file.Files.writeString(p, "A\nB\n", java.nio.charset.StandardCharsets.UTF_8);
    Buffer b = Buffer.view(mvsedit.io.view.ViewSession.startSync(p,
        java.nio.charset.StandardCharsets.UTF_8), "v.txt");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "MASK");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertFalse(r.ok);
    assertTrue(r.locked);
    assertFalse(b.isMaskAbove(0), "VIEW keeps the row away");
  }

  @Test public void theConfirmedMaskIsShownAgainWhenTheRowComesBack() {
    Buffer b = buf("A", "B");
    b.getProfile().mask.setDraft("ABC");
    b.getProfile().mask.commit();
    b.getProfile().mask.setDraft("XYZ"); // pending edit, never confirmed
    Map<Integer,String> m = new HashMap<>(); m.put(0, "MASK");
    new PrefixEngine().apply(b, m);
    assertEquals("ABC", b.getProfile().mask.draft(), "the row shows the confirmed mask");
  }
}
