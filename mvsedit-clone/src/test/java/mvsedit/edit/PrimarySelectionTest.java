package mvsedit.edit;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testo della selezione da pubblicare in PRIMARY: stesse righe di Ctrl+C,
 * nessuna scrittura per selezioni vuote o troppo grandi.
 */
public class PrimarySelectionTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void blockSelectionUsesTheCopyEncoding() {
    Buffer b = buf("HELLO WORLD", "SECOND ROW");
    assertEquals("HELLO", PrimarySelection.text(b, RectMark.cells(0, 0, 0, 4), false));
    assertEquals("ELLO W\nECOND ", PrimarySelection.text(b, RectMark.cells(0, 1, 1, 6), false));
  }

  @Test public void flowSelectionUsesTheCopyEncoding() {
    Buffer b = buf("HELLO WORLD", "SECOND ROW");
    assertEquals("WORLD\nSECOND", PrimarySelection.text(b, FlowMark.cells(0, 6, 1, 5), false));
  }

  @Test public void nullsOnExcludesTheFormalCells() {
    Buffer b = buf("abcdefgh", "xy");
    Selection sel = RectMark.cells(0, 2, 1, 5);
    assertEquals("cdef\n    ", PrimarySelection.text(b, sel, false));
    assertEquals("cdef\n", PrimarySelection.text(b, sel, true));
  }

  @Test public void missingEmptyOrNonTextSelectionPublishesNothing() {
    Buffer b = buf("abcdef");
    assertNull(PrimarySelection.text(null, RectMark.cells(0, 0, 0, 2), false));
    assertNull(PrimarySelection.text(b, null, false));
    assertNull(PrimarySelection.text(b, RectMark.start(0, 0), false));
    assertNull(PrimarySelection.text(b, FlowMark.start(0, 1), false));
    assertNull(PrimarySelection.text(new Buffer(), RectMark.cells(0, 0, 0, 2), false));
    assertNull(PrimarySelection.text(b, RectMark.cells(5, 0, 5, 2), false));
  }

  @Test public void selectionOverTheClipboardLimitIsSkipped() {
    Buffer b = buf("x".repeat((int) RectBlock.MAX_SELECTION_BYTES + 1));
    assertNull(PrimarySelection.text(b, RectMark.all(0, b.line(0).getText().length() - 1, false), false));
  }
}
