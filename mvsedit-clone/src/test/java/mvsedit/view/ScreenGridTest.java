package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ScreenGridTest {
  @Test public void theMainframeGeometry() {
    assertEquals(1, ScreenGrid.TAPP_W);   // col 1: technical blank
    assertEquals(6, ScreenGrid.PREFIX_W); // cols 2-7: line-command field
    assertEquals(1, ScreenGrid.SEP_W);   // col 8: separator
    assertEquals(8, ScreenGrid.CHROME_W);
    assertEquals(72, ScreenGrid.textCols(80)); // 72 text columns on an 80-col screen
    // on a wider screen the text area is wider: the file is never truncated
    assertEquals(124, ScreenGrid.textCols(132));
  }

  @Test public void theTappIsNotAddressable() {
    assertTrue(ScreenGrid.isTapp(0));
    assertFalse(ScreenGrid.isPrefix(0));
    assertFalse(ScreenGrid.isSeparator(0));
    assertEquals(-1, ScreenGrid.prefixIndex(0));
    assertEquals(-1, ScreenGrid.textCol(0));
  }

  @Test public void aCaretOnASpecialRowNeverStopsOnTheTapp() {
    assertEquals(ScreenGrid.PREFIX_X0, ScreenGrid.addressableCol(0));
    assertEquals(ScreenGrid.PREFIX_X0, ScreenGrid.addressableCol(-3));
    for (int c = ScreenGrid.PREFIX_X0; c < 80; c++) {
      assertEquals(c, ScreenGrid.addressableCol(c)); // from the prefix on it is untouched
    }
  }

  @Test public void thePrefixFieldIsAtColumns2To7() {
    for (int i = 0; i < 6; i++) {
      int sc = ScreenGrid.prefixScreenCol(i);
      assertEquals(1 + i, sc);
      assertTrue(ScreenGrid.isPrefix(sc));
      assertEquals(i, ScreenGrid.prefixIndex(sc));
    }
    assertFalse(ScreenGrid.isPrefix(7)); // col 8 is the separator
    assertFalse(ScreenGrid.isPrefix(8));
  }

  @Test public void theSeparatorIsAtColumn8() {
    assertTrue(ScreenGrid.isSeparator(7));
    assertEquals(-1, ScreenGrid.textCol(7));
    assertEquals(-1, ScreenGrid.prefixIndex(7));
  }

  @Test public void theTextStartsAtColumn9() {
    assertEquals(8, ScreenGrid.DATA_X0);
    assertEquals(0, ScreenGrid.textCol(8));
    assertEquals(71, ScreenGrid.textCol(79)); // the last column of an 80-col screen
    assertEquals(8, ScreenGrid.screenCol(0));
    assertEquals(79, ScreenGrid.screenCol(71));
  }
}
