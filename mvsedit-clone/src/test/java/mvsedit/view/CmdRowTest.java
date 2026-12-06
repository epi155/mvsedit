package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class CmdRowTest {
  @Test public void exactWidth() {
    assertEquals(80, CmdRow.format("", "CSR", 80).length());
    assertEquals(132, CmdRow.format("FIND X", "PAGE", 132).length());
  }
  @Test public void layout() {
    String row = CmdRow.format("FIND X", "CSR", 80);
    assertTrue(row.startsWith("Command ===> "));
    assertTrue(row.contains(CmdRow.SCROLL_LABEL));
    assertEquals("FIND X", CmdRow.getCommandText(row, 80));
    assertEquals("CSR", CmdRow.getScrollText(row, 80));
    assertEquals(13, CmdRow.cmdStart());
    assertEquals(49, CmdRow.cmdW(80));
    assertEquals(62, CmdRow.scrollLabelStart(80));
    assertEquals(75, CmdRow.scrollStart(80));   // the value field is flush right
  }
  @Test public void scrollIsRightAligned() {
    // the " Scroll ===>" label sits just before the value field, right-aligned
    // to the window edge: the value keeps one blank column from the border
    String row = CmdRow.format("", "CSR", 80);
    assertEquals(62, row.indexOf(CmdRow.SCROLL_LABEL));
    assertEquals(' ', row.charAt(62));          // the separating blank
    assertEquals("Scroll", row.substring(63, 69));
    assertEquals(75, row.indexOf("CSR"));
    assertEquals(80, row.length());
    assertEquals(' ', row.charAt(79)); // one blank column before the border
    // the same with a longer value: the field does not move, the label neither
    String row2 = CmdRow.format("", "PAGE", 80);
    assertEquals(62, row2.indexOf(CmdRow.SCROLL_LABEL));
    assertEquals(75, row2.indexOf("PAGE"));
    assertEquals('E', row2.charAt(78)); // value ends one column before the border
    assertEquals(' ', row2.charAt(79));
    // a wider screen: the block moves to the real right edge
    String row3 = CmdRow.format("", "CSR", 132);
    assertEquals(114, row3.indexOf(CmdRow.SCROLL_LABEL));
    assertEquals(127, row3.indexOf("CSR"));
    assertEquals(132, row3.length());
    assertEquals(' ', row3.charAt(131));
  }
  @Test public void spans() {
    assertFalse(CmdRow.inCmdSpan(0, 80));   // label
    assertTrue(CmdRow.inCmdSpan(13, 80));   // first input cell
    assertTrue(CmdRow.inCmdSpan(61, 80));   // last command cell
    assertFalse(CmdRow.inCmdSpan(62, 80));  // blank before "Scroll ===>"
    assertFalse(CmdRow.inCmdSpan(63, 80));  // "Scroll ===>" label
    assertFalse(CmdRow.inCmdSpan(74, 80));  // end of the label
    assertTrue(CmdRow.inScrollSpan(75, 80));
    assertTrue(CmdRow.inScrollSpan(79, 80));
    assertFalse(CmdRow.inScrollSpan(74, 80));
  }
  @Test public void caretAreas() {
    assertFalse(CmdRow.inCmdArea(12, 80)); // last Command label char
    assertTrue(CmdRow.inCmdArea(13, 80));  // before the first command cell
    assertTrue(CmdRow.inCmdArea(61, 80));  // last command cell
    assertTrue(CmdRow.inCmdArea(62, 80));  // end-of-command caret position
    assertFalse(CmdRow.inCmdArea(63, 80)); // first letter of the Scroll label
    assertTrue(CmdRow.inScrollArea(75, 80));
    assertTrue(CmdRow.inScrollArea(80, 80)); // end-of-field caret position
    assertFalse(CmdRow.inScrollArea(74, 80));
    assertFalse(CmdRow.inScrollArea(81, 80));
  }
  @Test public void scrollValueRange() {
    int[] csr = CmdRow.scrollValueRange(CmdRow.format("", "CSR", 80), 80);
    assertEquals(75, csr[0]);
    assertEquals(78, csr[1]);
    int[] page = CmdRow.scrollValueRange(CmdRow.format("", "PAGE", 80), 80);
    assertEquals(75, page[0]);
    assertEquals(79, page[1]);
    int[] empty = CmdRow.scrollValueRange(CmdRow.format("", "", 80), 80);
    assertEquals(75, empty[0]);
    assertEquals(75, empty[1]);
    int[] padded = CmdRow.scrollValueRange(CmdRow.format("", " P ", 80), 80);
    assertEquals(76, padded[0]);
    assertEquals(77, padded[1]);
  }
  @Test public void truncation() {
    String row = CmdRow.format("X".repeat(200), "PAGE", 80);
    assertEquals(80, row.length());
    assertEquals("PAGE", CmdRow.getScrollText(row, 80));
  }
  @Test public void formatWindowShowsOnlyTheSlice() {
    CmdText t = new CmdText();
    t.setText("ABCDEFGHIJ" + "K".repeat(50));
    t.setOffset(3);
    String row = CmdRow.formatWindow(t, "CSR", 80);
    assertEquals(80, row.length());
    assertEquals("DEFGHIJ" + "K".repeat(42), CmdRow.getCommandText(row, 80));
    assertEquals("CSR", CmdRow.getScrollText(row, 80));
    // the labels stay in place whatever the offset
    assertTrue(row.startsWith(CmdRow.CMD_LABEL));
    assertEquals(62, row.indexOf(CmdRow.SCROLL_LABEL));
  }
}
