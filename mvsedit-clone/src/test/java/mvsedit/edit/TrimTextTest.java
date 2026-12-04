package mvsedit.edit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Helper puri del TRIM: lunghezza senza blank finali e stima undo. */
public class TrimTextTest {

  @Test public void noTrailingBlanksKeepsTheText() {
    assertEquals(5, TrimText.trailingLength("HELLO"));
    assertFalse(TrimText.hasTrailingBlanks("HELLO"));
    assertSame("HELLO", TrimText.trim("HELLO"));
  }

  @Test public void trailingBlanksAreDropped() {
    assertEquals(5, TrimText.trailingLength("HELLO   "));
    assertTrue(TrimText.hasTrailingBlanks("HELLO   "));
    assertEquals("HELLO", TrimText.trim("HELLO   "));
  }

  @Test public void aBlankOnlyRowBecomesEmpty() {
    assertEquals(0, TrimText.trailingLength("   "));
    assertEquals("", TrimText.trim("   "));
  }

  @Test public void anEmptyOrNullTextIsEmpty() {
    assertEquals(0, TrimText.trailingLength(""));
    assertEquals(0, TrimText.trailingLength(null));
    assertEquals("", TrimText.trim(null));
    assertFalse(TrimText.hasTrailingBlanks(null));
  }

  @Test public void onlySpacesAreTrimmed() {
    // un tab non e' un blank del modello: resta
    assertEquals(2, TrimText.trailingLength("A\t"));
    assertEquals("A\t", TrimText.trim("A\t"));
  }

  @Test public void undoBytesFollowsTheUndoFrameAccounting() {
    assertEquals(48L, TrimText.undoBytes(0));
    assertEquals(48L + 2L * 10, TrimText.undoBytes(10));
  }
}
