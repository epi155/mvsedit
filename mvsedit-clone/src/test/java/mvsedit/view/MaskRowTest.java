package mvsedit.view;

import mvsedit.model.Mask;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The virtual =MASK> row (MASK line command): the mask draft on the data
 * columns, with the label in the line-command field.
 */
public class MaskRowTest {
  @Test public void theLabelFillsTheLineCommandField() {
    assertEquals(6, MaskRow.LABEL.length());
    assertEquals("=MASK>", MaskRow.LABEL);
  }

  @Test public void textHoldsTheDraft() {
    Mask m = new Mask();
    m.setDraft("AB");
    assertEquals("AB    ", MaskRow.text(m, 0, 6));
  }

  @Test public void theWindowScrollMovesTheText() {
    Mask m = new Mask();
    m.setDraft("ABCDEFGH");
    assertEquals("CDEF", MaskRow.text(m, 2, 4));
    assertEquals("    ", MaskRow.text(m, 20, 4));
  }

  @Test public void aNullMaskIsAnEmptyRow() {
    assertEquals("      ", MaskRow.text(null, 0, 6));
    assertEquals(' ', MaskRow.at(null, 0, 72, ScreenGrid.DATA_X0));
  }

  @Test public void atReadsTheLabelAndTheText() {
    Mask m = new Mask();
    m.setDraft("A");
    assertEquals('=', MaskRow.at(m, 0, 72, ScreenGrid.PREFIX_X0));
    assertEquals('M', MaskRow.at(m, 0, 72, ScreenGrid.PREFIX_X0 + 1));
    assertEquals(' ', MaskRow.at(m, 0, 72, ScreenGrid.SEP_X0));
    assertEquals('A', MaskRow.at(m, 0, 72, ScreenGrid.DATA_X0));
    assertEquals(' ', MaskRow.at(m, 0, 72, 0)); // technical blank
  }
}
