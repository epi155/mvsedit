package mvsedit.edit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class PasteSpecTest {
  private PasteSpec p(String... args) { return PasteSpec.parse(List.of(args)); }

  @Test public void emptyMeansDefaultClipboardKeep() {
    PasteSpec s = p();
    assertNull(s.name);
    assertFalse(s.hasTarget);
    assertFalse(s.delete);
    assertNull(s.error);
  }

  @Test public void afterLabel() {
    PasteSpec s = p("AFTER", ".ZLAST", "MYBUF", "DELETE");
    assertNull(s.error, s.error);
    assertTrue(s.hasTarget);
    assertFalse(s.before);
    assertEquals(".ZLAST", s.label);
    assertEquals("MYBUF", s.name);
    assertTrue(s.delete);
  }

  @Test public void beforeLabel() {
    PasteSpec s = p("BEFORE", "LAB1");
    assertNull(s.error, s.error);
    assertTrue(s.before);
    assertEquals("LAB1", s.label);
  }

  @Test public void tokenAfterTargetIsAlwaysTheLabel() {
    PasteSpec s = p("AFTER", "KEEP");
    assertNull(s.error, s.error);
    assertEquals("KEEP", s.label);
    assertFalse(s.delete);
  }

  @Test public void keepAndDeleteConflict() {
    assertNotNull(p("KEEP", "DELETE").error);
    assertNotNull(p("DELETE", "KEEP").error);
  }

  @Test public void missingLabelAfterTarget() {
    assertNotNull(p("AFTER").error);
  }

  @Test public void twoTargetsAreAnError() {
    assertNotNull(p("AFTER", "A", "BEFORE", "B").error);
  }

  @Test public void twoNamesAreAnError() {
    assertNotNull(p("A", "B").error);
  }

  @Test public void asisIsAcceptedAndIgnored() {
    PasteSpec s = p("ASIS");
    assertNull(s.error, s.error);
    assertTrue(s.asis);
  }

  @Test public void editsetIsIgnored() {
    PasteSpec s = p("EDITSET");
    assertNull(s.error, s.error);
    assertNull(s.name);
  }
}
