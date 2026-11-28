package mvsedit.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The mask of the {@code =MASK>} row: the text typed on the virtual row becomes
 * the template of the new lines (I, TE, TS). Pure model, no buffer, no screen.
 */
public class MaskTest {
  @Test public void anEmptyMaskIsNoMask() {
    Mask m = new Mask();
    assertFalse(m.isDefined());
    assertEquals("", m.defined());
    assertEquals("", m.template(80));
  }

  @Test public void enterConfirmsTheDraftAndTrimsTheTrailingBlanks() {
    Mask m = new Mask();
    m.setDraft("  DATA: __________  ");
    assertFalse(m.isDefined(), "the draft alone is not the definition");
    assertTrue(m.commit());
    assertEquals("  DATA: __________", m.defined());
    assertTrue(m.isDefined());
    assertEquals(m.defined(), m.draft(), "the row keeps showing the confirmed mask");
  }

  @Test public void aBlankDraftCommitsToNoMask() {
    Mask m = new Mask();
    m.setDraft("     ");
    m.commit();
    assertFalse(m.isDefined());
    assertEquals("", m.defined());
  }

  @Test public void removingTheRowWithoutEnterKeepsThePreviousDefinition() {
    Mask m = new Mask();
    m.setDraft("OLD");
    m.commit();
    m.show();
    m.setDraft("NEW");
    m.resetDraft();
    assertEquals("OLD", m.defined());
    assertEquals("OLD", m.draft());
  }

  @Test public void theTemplateIsCutAtTheRecordWidth() {
    Mask m = new Mask();
    m.setDraft("ABCDEFGH");
    m.commit();
    assertEquals("ABCDE", m.template(5));
    assertEquals("ABCDEFGH", m.template(0));
  }

  @Test public void applyToWritesTheMaskOnABlankLine() {
    Mask m = new Mask();
    m.setDraft("    :________");
    m.commit();
    Line l = new Line("");
    m.applyTo(l, 80);
    assertEquals("    :________", l.getText());
  }

  @Test public void applyOverLaysTheMovedTextOverTheMask() {
    Mask m = new Mask();
    m.setDraft("....:....:....");
    m.commit();
    Line l = new Line("XX");
    m.applyOver(l, 5, 80);
    assertEquals("....:XX..:....", l.getText());
  }

  @Test public void applyOverGrowsPastTheMaskWhenNeeded() {
    Mask m = new Mask();
    m.setDraft("AB");
    m.commit();
    Line l = new Line("XYZ");
    m.applyOver(l, 4, 80);
    assertEquals("AB  XYZ", l.getText());
  }

  @Test public void firstNonBlankSkipsTheLeadingSpaces() {
    assertEquals(0, Mask.firstNonBlank("A   "));
    assertEquals(3, Mask.firstNonBlank("   A"));
    assertEquals(-1, Mask.firstNonBlank("    "));
    assertEquals(-1, Mask.firstNonBlank(""));
    assertEquals(-1, Mask.firstNonBlank(null));
  }

  @Test public void writeAtGrowsTheDraftWithBlanks() {
    Mask m = new Mask();
    m.writeAt(3, 'X');
    assertEquals("   X", m.draft());
    m.writeAt(1, 'Y');
    assertEquals(" Y X", m.draft());
    m.writeAt(-1, 'Z'); // discarded
    assertEquals(" Y X", m.draft());
  }

  @Test public void backspaceAndDeleteEditTheDraft() {
    Mask m = new Mask();
    m.setDraft("ABCDE");
    m.deleteAt(2, -1); // backspace at column 2 removes 'B'
    assertEquals("ACDE", m.draft());
    m.deleteAt(1, 0);  // delete at column 1 removes 'C'
    assertEquals("ADE", m.draft());
    m.deleteAt(0, -1); // at the left edge: nothing to delete
    assertEquals("ADE", m.draft());
    m.deleteAt(9, 0);  // past the end: nothing
    assertEquals("ADE", m.draft());
  }

  @Test public void eraseFromCutsTheDraft() {
    Mask m = new Mask();
    m.setDraft("ABCDE");
    m.eraseFrom(2);
    assertEquals("AB", m.draft());
    m.eraseFrom(0);
    assertEquals("", m.draft());
    m.setDraft("AB");
    m.eraseFrom(9); // past the end: nothing to do
    assertEquals("AB", m.draft());
  }

  @Test public void copyFromTransfersDefinitionAndDraft() {
    Mask a = new Mask();
    a.setDraft("TPL");
    a.commit();
    a.setDraft("TPL2");
    Mask b = new Mask();
    b.copyFrom(a);
    assertEquals("TPL", b.defined());
    assertEquals("TPL2", b.draft());
    b.copyFrom(null); // no-op
    assertEquals("TPL", b.defined());
  }
}
