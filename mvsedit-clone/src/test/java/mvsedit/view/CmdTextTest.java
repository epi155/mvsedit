package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class CmdTextTest {
  @Test public void windowFromOffset() {
    CmdText t = new CmdText();
    t.setText("ABCDEF");
    assertEquals("ABC", t.window(3));
    t.setOffset(2);
    assertEquals("CDE", t.window(3));
    t.setOffset(99);
    assertEquals("EF ", t.window(3)); // clamped: the caret at the end stays visible
    assertEquals(4, t.offset());
  }

  @Test public void windowPadsAnEmptyCommand() {
    CmdText t = new CmdText();
    assertEquals("   ", t.window(3));
    assertEquals(0, t.offset());
    assertEquals("", t.window(0));
  }

  @Test public void lastCharIsTheLastNonBlank() {
    CmdText t = new CmdText();
    assertEquals(0, t.lastChar()); // empty command
    t.setText("FIND X");
    assertEquals(5, t.lastChar());
    t.setText("FIND X   ");
    assertEquals(5, t.lastChar()); // trailing blanks do not count
    t.setText("   ");
    assertEquals(2, t.lastChar()); // all blanks: the last character
  }

  @Test public void insertAppendsAndKeepsTheMax() {
    CmdText t = new CmdText();
    assertTrue(t.insert(0, "FIND X", false));
    assertEquals("FIND X", t.text());
    assertTrue(t.insert(t.length(), " Y", false));
    assertEquals("FIND X Y", t.text());
  }

  @Test public void insertRefusesGrowthPastTheMax() {
    CmdText t = new CmdText();
    assertTrue(t.insert(0, "x".repeat(CmdText.MAX), false));
    assertEquals(CmdText.MAX, t.length());
    assertFalse(t.insert(CmdText.MAX, "y", false));
    assertEquals(CmdText.MAX, t.length());
    // overwrite inside the buffer never grows it
    assertTrue(t.insert(0, "Z", true));
    assertEquals(CmdText.MAX, t.length());
    assertEquals('Z', t.text().charAt(0));
  }

  @Test public void insertOverwriteReplacesTheCells() {
    CmdText t = new CmdText();
    t.setText("ABCD");
    assertTrue(t.insert(1, "XY", true));
    assertEquals("AXYD", t.text());
    assertTrue(t.insert(3, "Z", true)); // over the last cell
    assertEquals("AXYZ", t.text());
  }

  @Test public void insertPastTheTextPadsTheGap() {
    CmdText t = new CmdText();
    t.setText("AB");
    assertTrue(t.insert(4, "X", false));
    assertEquals("AB  X", t.text());
  }

  @Test public void removeOnlyDeletesInsideTheText() {
    CmdText t = new CmdText();
    t.setText("ABCDE");
    t.remove(1, 2);
    assertEquals("ADE", t.text());
    t.remove(10, 1); // padding: no-op
    assertEquals("ADE", t.text());
    t.remove(-1, 1); // label side: no-op (defensive)
    assertEquals("ADE", t.text());
  }

  @Test public void eraseToEndDropsTheTail() {
    CmdText t = new CmdText();
    t.setText("FIND X");
    t.eraseToEnd(2);
    assertEquals("FI", t.text());
    t.eraseToEnd(99); // past the end: no-op
    assertEquals("FI", t.text());
  }

  @Test public void offsetForCaretKeepsTheCaretInTheWindow() {
    CmdText t = new CmdText();
    t.setText("x".repeat(100));
    assertEquals(0, t.offsetForCaret(0, 10));
    assertEquals(0, t.offsetForCaret(9, 10));
    assertEquals(1, t.offsetForCaret(10, 10));
    assertEquals(91, t.offsetForCaret(100, 10)); // caret at the right edge
  }

  @Test public void offsetForCaretScrollsBackLeft() {
    CmdText t = new CmdText();
    t.setText("x".repeat(100));
    t.setOffset(50);
    assertEquals(49, t.offsetForCaret(49, 10));
    assertEquals(45, t.offsetForCaret(45, 10));
  }

  @Test public void shortTextNeverScrolls() {
    CmdText t = new CmdText();
    t.setText("FIND");
    assertEquals(0, t.offsetForCaret(4, 10));
    t.setOffset(7);
    t.clampOffset(10);
    assertEquals(0, t.offset());
  }

  @Test public void setTextSanitizesAndTruncates() {
    CmdText t = new CmdText();
    t.setText("a\tb\nc\rd");
    assertEquals("a b c d", t.text());
    t.setText("x".repeat(CmdText.MAX + 10));
    assertEquals(CmdText.MAX, t.length());
    assertEquals(0, t.offset());
  }

  @Test public void clearResetsEverything() {
    CmdText t = new CmdText();
    t.setText("FIND");
    t.setOffset(3);
    t.clear();
    assertEquals("", t.text());
    assertEquals(0, t.offset());
    assertTrue(t.isEmpty());
    assertFalse(t.hasSelection());
  }

  @Test public void selectAllAndSelected() {
    CmdText t = new CmdText();
    t.setText("FIND X");
    t.selectAll();
    assertTrue(t.hasSelection());
    assertEquals(0, t.selStart());
    assertEquals(6, t.selEnd());
    assertEquals(0, t.selAnchor());
    assertEquals(6, t.selCaret());
    assertEquals("FIND X", t.selected());
    t.clearSelection();
    assertFalse(t.hasSelection());
    assertEquals("", t.selected());
    t.selectAll();
    t.clear();
    assertFalse(t.hasSelection()); // empty text: no selection
  }

  @Test public void setSelectionClampsAndEqualEndsClear() {
    CmdText t = new CmdText();
    t.setText("ABCD");
    t.setSelection(1, 3);
    assertEquals(1, t.selStart());
    assertEquals(3, t.selEnd());
    t.setSelection(2, 2);
    assertFalse(t.hasSelection());
    t.setSelection(-5, 99);
    assertEquals(0, t.selStart());
    assertEquals(4, t.selEnd());
    assertTrue(t.hasSelection());
  }

  @Test public void visibleSelectionIsClippedToTheWindow() {
    CmdText t = new CmdText();
    t.setText("ABCDEFGHIJ");
    t.setSelection(3, 8);
    assertArrayEquals(new int[] { 3, 8 }, t.visibleSelection(10));
    t.setOffset(2);
    assertArrayEquals(new int[] { 1, 4 }, t.visibleSelection(4));
    t.setOffset(9);
    assertNull(t.visibleSelection(4)); // the selection is out of the window
    t.clearSelection();
    assertNull(t.visibleSelection(4));
  }

  @Test public void replaceSelectionReplacesTheRange() {
    CmdText t = new CmdText();
    t.setText("FIND X");
    t.setSelection(0, 4); // "FIND"
    assertEquals(6, t.replaceSelection("LOCATE")); // "LOCATE" + " X"
    assertEquals("LOCATE X", t.text());
    assertFalse(t.hasSelection());
  }

  @Test public void replaceSelectionRefusesGrowthPastTheMax() {
    CmdText t = new CmdText();
    t.setText("x".repeat(CmdText.MAX));
    t.setSelection(0, 1);
    int caret = t.replaceSelection("y".repeat(CmdText.MAX));
    assertEquals(-1, caret);
    assertEquals(CmdText.MAX, t.text().length());
    assertTrue(t.hasSelection()); // text and selection untouched
    assertEquals(0, t.selStart());
    assertEquals(1, t.selEnd());
  }

  @Test public void deleteSelectionRemovesTheRange() {
    CmdText t = new CmdText();
    t.setText("ABCDE");
    t.setSelection(1, 4);
    assertEquals(1, t.deleteSelection());
    assertEquals("AE", t.text());
    assertFalse(t.hasSelection());
    assertEquals(-1, t.deleteSelection()); // no selection: no-op
  }

  @Test public void mutatorsClearTheSelection() {
    CmdText t = new CmdText();
    t.setText("ABCD");
    t.setSelection(1, 3);
    assertTrue(t.insert(0, "Z", false));
    assertFalse(t.hasSelection());
    t.setSelection(1, 3);
    t.remove(1, 1);
    assertFalse(t.hasSelection());
    t.setSelection(1, 2);
    t.eraseToEnd(2);
    assertFalse(t.hasSelection());
    t.setSelection(0, 1);
    t.setText("X");
    assertFalse(t.hasSelection());
  }
}
