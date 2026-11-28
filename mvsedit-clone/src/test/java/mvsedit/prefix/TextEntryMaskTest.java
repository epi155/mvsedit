package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TE under a mask: every entry row starts from the mask template and Enter
 * closes the area without reflow (the mask columns must survive).
 */
public class TextEntryMaskTest {
  private Buffer masked(String mask, String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    b.setLrecl(80);
    b.getProfile().mask.setDraft(mask);
    b.getProfile().mask.commit();
    return b;
  }

  @Test public void everyEntryRowStartsFromTheMask() {
    Buffer b = masked("A___");
    int first = TextEntry.start(b, -1, 3);
    assertEquals(0, first);
    for (int i = 0; i < 3; i++) {
      assertEquals("A___", b.line(i).getText());
      assertTrue(b.line(i).isTextEntry());
    }
  }

  @Test public void enterEndsTheAreaImmediatelyWithoutReflow() {
    Buffer b = masked("A___");
    int first = TextEntry.start(b, -1, 3);
    b.line(first).setText("A_X_");
    TextEntry.Enter e = TextEntry.enter(b, first, 1, 80);
    assertNotNull(e);
    assertTrue(e.ended, "with a mask Enter always closes the area");
    assertEquals(1, e.lines);
    assertEquals("A_X_", b.line(0).getText());
    assertFalse(b.line(0).isTextEntry());
    assertEquals(1, b.size(), "the unused template rows are dropped");
  }

  @Test public void untouchedTemplateRowsAreDropped() {
    Buffer b = masked("A___");
    int first = TextEntry.start(b, -1, 3);
    TextEntry.Enter e = TextEntry.enter(b, first, 1, 80);
    assertTrue(e.ended);
    assertEquals(0, e.lines);
    assertEquals(0, b.size(), "only the mask was there: nothing entered");
  }

  @Test public void theTextIsNotFlowed() {
    Buffer b = masked("....");
    int first = TextEntry.start(b, -1, 2);
    b.line(first).setText("AB..");
    TextEntry.Enter e = TextEntry.enter(b, first, 1, 80);
    assertTrue(e.ended);
    assertEquals("AB..", b.line(0).getText());
    assertEquals(1, b.size());
  }

  @Test public void withoutAMaskEnterStillFlows() {
    Buffer b = new Buffer();
    b.setLrecl(80);
    int first = TextEntry.start(b, -1, 3);
    b.line(first).setText("testo");
    TextEntry.Enter e = TextEntry.enter(b, first, 1, 80);
    assertNotNull(e);
    assertFalse(e.ended, "a plain entry keeps the paragraph behaviour");
  }
}
