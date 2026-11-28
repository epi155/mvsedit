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
    assertTrue(row.contains("Scroll ===> "));
    assertEquals("FIND X", CmdRow.getCommandText(row, 80));
    assertEquals("CSR", CmdRow.getScrollText(row, 80));
    assertEquals(13, CmdRow.cmdStart());
    assertEquals(50, CmdRow.cmdW(80));
    assertEquals(75, CmdRow.scrollStart(80));   // the value field is flush right
  }
  @Test public void scrollIsRightAligned() {
    // the "Scroll ===>" label sits just before the value field, right-aligned
    // to the window edge: the value keeps one blank column from the border
    String row = CmdRow.format("", "CSR", 80);
    assertEquals(63, row.indexOf("Scroll ===> "));
    assertEquals(75, row.indexOf("CSR"));
    assertEquals(80, row.length());
    assertEquals(' ', row.charAt(79)); // one blank column before the border
    // the same with a longer value: the field does not move, the label neither
    String row2 = CmdRow.format("", "PAGE", 80);
    assertEquals(63, row2.indexOf("Scroll ===> "));
    assertEquals(75, row2.indexOf("PAGE"));
    assertEquals('E', row2.charAt(78)); // value ends one column before the border
    assertEquals(' ', row2.charAt(79));
    // a wider screen: the block moves to the real right edge
    String row3 = CmdRow.format("", "CSR", 132);
    assertEquals(115, row3.indexOf("Scroll ===> "));
    assertEquals(127, row3.indexOf("CSR"));
    assertEquals(132, row3.length());
    assertEquals(' ', row3.charAt(131));
  }
  @Test public void spans() {
    assertFalse(CmdRow.inCmdSpan(0, 80));   // label
    assertTrue(CmdRow.inCmdSpan(13, 80));   // first input cell
    assertTrue(CmdRow.inCmdSpan(62, 80));   // last command cell
    assertFalse(CmdRow.inCmdSpan(63, 80));  // "Scroll ===>" label
    assertTrue(CmdRow.inScrollSpan(75, 80));
    assertTrue(CmdRow.inScrollSpan(79, 80));
    assertFalse(CmdRow.inScrollSpan(74, 80));
  }
  @Test public void truncation() {
    String row = CmdRow.format("X".repeat(200), "PAGE", 80);
    assertEquals(80, row.length());
    assertEquals("PAGE", CmdRow.getScrollText(row, 80));
  }
  @Test public void eraseTail() {
    String row = CmdRow.format("FIND X", "CSR", 80);
    assertEquals("FIND X", CmdRow.getCommandText(CmdRow.eraseTail(row, 13 + 6, 80), 80)); // caret at EOL: no-op
    assertEquals("FI", CmdRow.getCommandText(CmdRow.eraseTail(row, 13 + 2, 80), 80)); // mid command
    assertEquals("", CmdRow.getCommandText(CmdRow.eraseTail(row, 13, 80), 80)); // span start
    assertEquals("CSR", CmdRow.getScrollText(CmdRow.eraseTail(row, 13 + 2, 80), 80)); // scroll kept
    assertEquals("C", CmdRow.getScrollText(CmdRow.eraseTail(row, 75 + 1, 80), 80)); // mid scroll
    assertEquals("FIND X", CmdRow.getCommandText(CmdRow.eraseTail(row, 75 + 1, 80), 80)); // command kept
    assertNull(CmdRow.eraseTail(row, 0, 80)); // label: protected
    assertNull(CmdRow.eraseTail(row, 65, 80)); // "Scroll ===>" label: protected
    assertNull(CmdRow.eraseTail(row, 80, 80)); // past the row: protected
    assertEquals(80, CmdRow.eraseTail(row, 13 + 2, 80).length()); // width kept
  }
}
