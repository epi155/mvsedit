package mvsedit.view;

import org.junit.jupiter.api.Test;

import javax.swing.text.BadLocationException;
import javax.swing.text.PlainDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CmdRowFilterTest {
  private static class Doc {
    final PlainDocument doc = new PlainDocument();
    int violations;
    int fulls;
    final CmdRowFilter filter;

    Doc(String cmd, String scroll) throws BadLocationException {
      this(cmd, scroll, true);
    }

    Doc(String cmd, String scroll, boolean insert) throws BadLocationException {
      filter = new CmdRowFilter(80, () -> violations++, null, () -> insert);
      filter.setOnFull(() -> fulls++);
      filter.getCmdText().setText(cmd);
      doc.setDocumentFilter(filter);
      filter.runBypass(() -> {
        try { doc.insertString(0, CmdRow.formatWindow(filter.getCmdText(), scroll, 80), null); }
        catch (BadLocationException e) { throw new RuntimeException(e); }
      });
    }
    String text() {
      try { return doc.getText(0, doc.getLength()); }
      catch (BadLocationException e) { throw new RuntimeException(e); }
    }
    void type(int off, String s) throws BadLocationException {
      doc.insertString(off, s, null);
    }
    void backspace(int caret) throws BadLocationException {
      doc.remove(caret - 1, 1);
    }
  }

  @Test public void typingInInputAllowed() throws Exception {
    Doc d = new Doc("", "CSR");
    d.type(13, "F");
    assertEquals("F", CmdRow.getCommandText(d.text(), 80));
    assertEquals(80, d.text().length()); // total length constant
    assertEquals(0, d.violations);
  }

  @Test public void insertModeTypingShiftsTheSpan() throws Exception {
    Doc d = new Doc("ABCD", "CSR", true);
    d.type(13, "X"); // insert: the rest of the input moves right
    assertEquals("XABCD", CmdRow.getCommandText(d.text(), 80));
    assertEquals(80, d.text().length());
    assertEquals(0, d.violations);
  }

  @Test public void overwriteModeTypingReplacesTheCellsUnderTheCaret() throws Exception {
    Doc d = new Doc("ABCD", "CSR", false);
    d.type(13, "X");  // over 'A'
    d.type(15, "YZ"); // over 'C' and 'D'
    assertEquals("XBYZ", CmdRow.getCommandText(d.text(), 80));
    assertEquals(80, d.text().length());
    assertEquals(0, d.violations);
  }

  @Test public void overwriteModeAppliesToTheScrollValue() throws Exception {
    Doc d = new Doc("", "CSR", false);
    // type PAGE over CSR: every character takes one cell, nothing shifts
    d.type(75, "P");
    d.type(76, "A");
    d.type(77, "G");
    d.type(78, "E");
    assertEquals("PAGE", CmdRow.getScrollText(d.text(), 80));
    assertEquals(80, d.text().length());
    assertEquals(0, d.violations);
  }

  @Test public void scrollAcceptsAtMostFourCharacters() throws Exception {
    Doc d = new Doc("", "CSR");
    d.type(75, "PAGES");
    assertEquals("PAGE", CmdRow.getScrollText(d.text(), 80));
    assertEquals(80, d.text().length());
    // the fifth cell of the field is over the limit: typing there is ignored
    d.type(79, "Z");
    assertEquals("PAGE", CmdRow.getScrollText(d.text(), 80));
    assertEquals(0, d.violations);
  }

  @Test public void overwriteModeKeepsTheCaretAdvancing() throws Exception {
    Field f = new Field("ABCD", "CSR", false);
    f.typeAt(13, "X");
    assertEquals(14, f.field.getCaretPosition());
    assertEquals("XBCD", CmdRow.getCommandText(f.text(), 80));
  }

  @Test public void typingOnLabelLocks() throws Exception {
    Doc d = new Doc("", "CSR");
    d.type(0, "X");  // over "Command ===>" label
    d.type(62, "Z"); // over the blank before "Scroll ===>"
    d.type(65, "Y"); // over "Scroll ===>" label
    assertEquals(3, d.violations);
    assertEquals("", CmdRow.getCommandText(d.text(), 80));
    assertEquals(80, d.text().length());
  }

  @Test public void longCommandScrollsInsideTheSpan() throws Exception {
    Doc d = new Doc("", "CSR");
    d.type(13, "x".repeat(60));
    // the logical command keeps all 60 characters
    assertEquals(60, d.filter.getCmdText().length());
    assertEquals("x".repeat(60), d.filter.getCmdText().text());
    // the visible window is still the fixed span, filled from the right
    assertEquals(80, d.text().length());
    assertTrue(d.text().startsWith(CmdRow.CMD_LABEL));
    assertEquals(62, d.text().indexOf(CmdRow.SCROLL_LABEL));
    assertEquals("x".repeat(48), CmdRow.getCommandText(d.text(), 80));
    assertEquals(0, d.violations);
  }

  @Test public void commandOverTheMaxLocksTheKeyboard() throws Exception {
    Doc d = new Doc("", "CSR");
    d.type(13, "x".repeat(CmdText.MAX));
    assertEquals(CmdText.MAX, d.filter.getCmdText().length());
    assertEquals(0, d.violations);
    d.type(13, "y"); // one more: refused, no text change, keyboard lock
    assertEquals(0, d.violations); // not a protected-cell violation
    assertEquals(1, d.fulls);      // the dedicated "command field full" lock
    assertEquals(CmdText.MAX, d.filter.getCmdText().length());
    assertEquals("x".repeat(CmdText.MAX), d.filter.getCmdText().text());
  }

  @Test public void backspaceAcrossLabelLocks() throws Exception {
    Doc d = new Doc("AB", "CSR");
    d.backspace(13); // would eat the label blank: rejected
    assertEquals(1, d.violations);
    assertEquals("AB", CmdRow.getCommandText(d.text(), 80));
    d.backspace(15); // inside input: allowed, space-padded
    assertEquals(1, d.violations);
    assertEquals("A", CmdRow.getCommandText(d.text(), 80));
    assertEquals(80, d.text().length());
  }

  @Test public void backspaceAtTheScrolledWindowStartDeletesTheHiddenChar() throws Exception {
    Doc d = new Doc("x".repeat(60), "CSR");
    d.filter.getCmdText().setOffset(10); // window starts in the middle
    d.backspace(13); // off 12 ends at the command start: the hidden char goes
    assertEquals(0, d.violations);
    assertEquals(59, d.filter.getCmdText().length());
    assertEquals(9, d.filter.getCmdText().offset());
  }

  @Test public void bypassWritesFreely() throws Exception {
    Doc d = new Doc("", "CSR");
    d.filter.getCmdText().setText("FIND");
    d.filter.runBypass(() -> {
      try {
        d.doc.remove(0, d.doc.getLength());
        d.doc.insertString(0, CmdRow.formatWindow(d.filter.getCmdText(), "PAGE", 80), null);
      } catch (BadLocationException e) { throw new RuntimeException(e); }
    });
    assertEquals(0, d.violations);
    assertEquals("FIND", CmdRow.getCommandText(d.text(), 80));
    assertEquals("PAGE", CmdRow.getScrollText(d.text(), 80));
  }

  /** Caret behavior through a real (headless, windowless) JTextField. */
  private static class Field {
    final javax.swing.JTextField field = new javax.swing.JTextField();
    int violations;
    int fulls;
    final CmdRowFilter filter;
    Field(String cmd, String scroll) {
      this(cmd, scroll, true);
    }
    Field(String cmd, String scroll, boolean insert) {
      filter = new CmdRowFilter(80, () -> violations++, field, () -> insert);
      filter.setOnFull(() -> fulls++);
      filter.getCmdText().setText(cmd);
      ((javax.swing.text.AbstractDocument) field.getDocument()).setDocumentFilter(filter);
      filter.runBypass(() -> field.setText(CmdRow.formatWindow(filter.getCmdText(), scroll, 80)));
    }
    String text() { return field.getText(); }
    void typeAt(int caret, String s) throws BadLocationException {
      field.setCaretPosition(caret);
      field.getDocument().insertString(caret, s, null);
    }
    void backspaceAt(int caret) throws BadLocationException {
      field.setCaretPosition(caret);
      field.getDocument().remove(caret - 1, 1);
    }
  }

  @Test public void caretAdvancesOneCellOnType() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "F");
    assertEquals(14, f.field.getCaretPosition());
    assertEquals("F", CmdRow.getCommandText(f.text(), 80));
    assertEquals(80, f.text().length());
    assertEquals(0, f.violations);
  }

  @Test public void caretWalksWhileTypingWord() throws Exception {
    Field f = new Field("", "CSR");
    String word = "FIND X";
    int caret = 13;
    for (char c : word.toCharArray()) {
      f.typeAt(caret, String.valueOf(c));
      caret++;
      assertEquals(caret, f.field.getCaretPosition());
    }
    assertEquals("FIND X", CmdRow.getCommandText(f.text(), 80));
  }

  @Test public void caretStaysOnBackspace() throws Exception {
    Field f = new Field("AB", "CSR");
    f.backspaceAt(15);
    assertEquals(14, f.field.getCaretPosition());
    assertEquals("A", CmdRow.getCommandText(f.text(), 80));
    assertEquals(80, f.text().length());
  }

  @Test public void caretOnScrollPart() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(75, "P");
    assertEquals(76, f.field.getCaretPosition());
    assertTrue(CmdRow.getScrollText(f.text(), 80).startsWith("P"));
    f.typeAt(79, "X"); // last cell: caret may rest past end, never jumps away
    assertEquals(80, f.field.getCaretPosition());
    assertEquals(80, f.text().length());
  }

  @Test public void longCommandKeepsTheCaretInsideTheCommandSpan() throws Exception {
    Field f = new Field("", "CSR");
    f.field.setCaretPosition(CmdRow.cmdStart());
    for (int i = 0; i < 60; i++) {
      int caret = f.field.getCaretPosition();
      f.field.getDocument().insertString(caret, "X", null);
      caret = f.field.getCaretPosition();
      assertTrue(caret >= CmdRow.cmdStart());
      assertTrue(caret < CmdRow.cmdStart() + CmdRow.cmdW(80));
    }
    assertEquals("X".repeat(60), f.filter.getCmdText().text());
    assertEquals(0, f.violations);
  }

  // ---- logical selection ----

  @Test public void ctrlASelectsTheWholeCommandAndShowsTheTail() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(60));
    f.field.setCaretPosition(13); // cursor in the command field
    f.filter.selectAllByArea();
    assertTrue(f.filter.hasSelection());
    assertEquals(0, f.filter.getCmdText().selStart());
    assertEquals(60, f.filter.getCmdText().selEnd());
    assertTrue(f.filter.getCmdText().offset() > 0); // the window is on the tail
    assertTrue(f.field.getSelectionStart() >= CmdRow.cmdStart());
    assertTrue(f.field.getSelectionEnd() <= CmdRow.cmdStart() + CmdRow.cmdW(80));
  }

  @Test public void ctrlAOnTheLabelsDoesNothingButSelectsTheCommandEnd() throws Exception {
    Field f = new Field("FIND", "CSR");
    f.field.setCaretPosition(5); // "Command ===>" label
    f.filter.selectAllByArea();
    assertFalse(f.filter.hasSelection());
    assertEquals(5, f.field.getSelectionStart());
    assertEquals(5, f.field.getSelectionEnd());
    f.field.setCaretPosition(63); // first letter of the Scroll label
    f.filter.selectAllByArea();
    assertFalse(f.filter.hasSelection());
    assertEquals(63, f.field.getSelectionStart());
    // the end-of-command caret position (the separating blank) is command side
    f.field.setCaretPosition(62);
    f.filter.selectAllByArea();
    assertTrue(f.filter.hasSelection());
    assertEquals(0, f.filter.getCmdText().selStart());
    assertEquals(4, f.filter.getCmdText().selEnd());
  }

  @Test public void ctrlAInTheScrollFieldSelectsOnlyTheValue() throws Exception {
    Field f = new Field("", "CSR");
    f.field.setCaretPosition(75);
    f.filter.selectAllByArea();
    assertFalse(f.filter.hasSelection());
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(78, f.field.getSelectionEnd());
    f.field.setCaretPosition(80); // end of the field
    f.filter.selectAllByArea();
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(78, f.field.getSelectionEnd());
  }

  @Test public void shiftEndSelectsToTheEndOfTheHiddenCommand() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(60));
    f.filter.getCmdText().setOffset(0);
    f.filter.render("CSR", CmdRow.cmdStart() + 3);
    f.field.setCaretPosition(CmdRow.cmdStart() + 3);
    f.filter.selectToEdge(true);
    assertTrue(f.filter.hasSelection());
    assertEquals(3, f.filter.getCmdText().selStart());
    assertEquals(60, f.filter.getCmdText().selEnd());
    assertTrue(f.filter.getCmdText().offset() > 0); // the window followed the tail
    assertTrue(f.field.getSelectionStart() >= CmdRow.cmdStart());
    assertTrue(f.field.getSelectionEnd() <= CmdRow.cmdStart() + CmdRow.cmdW(80));
  }

  @Test public void shiftHomeSelectsFromTheStartOfTheHiddenCommand() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(60));
    int width = CmdRow.cmdW(80);
    int off = CmdText.maxOffset(60, width);
    f.filter.getCmdText().setOffset(off);
    int caret = CmdRow.cmdStart() + (50 - off);
    f.filter.render("CSR", caret);
    f.field.setCaretPosition(caret);
    f.filter.selectToEdge(false);
    assertTrue(f.filter.hasSelection());
    assertEquals(0, f.filter.getCmdText().selStart());
    assertEquals(50, f.filter.getCmdText().selEnd());
    assertEquals(0, f.filter.getCmdText().offset()); // the window followed the head
    assertEquals(CmdRow.cmdStart(), f.field.getCaretPosition());
  }

  @Test public void shiftEndKeepsTheAnchorOfAnExistingSelection() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(60));
    f.filter.getCmdText().setOffset(0);
    f.filter.getCmdText().setSelection(5, 10);
    f.filter.render("CSR", CmdRow.cmdStart() + 10);
    f.filter.selectToEdge(true);
    assertEquals(5, f.filter.getCmdText().selAnchor());
    assertEquals(60, f.filter.getCmdText().selCaret());
  }

  @Test public void shiftEndPastTheTextDoesNotJump() throws Exception {
    Field f = new Field("ABC", "CSR");
    f.field.setCaretPosition(13 + 45);
    f.filter.selectToEdge(true);
    assertFalse(f.filter.hasSelection());
    assertEquals(13 + 45, f.field.getCaretPosition()); // no jump to the text end
  }

  @Test public void shiftHomePastTheTextSelectsTheWholeText() throws Exception {
    Field f = new Field("ABC", "CSR");
    f.field.setCaretPosition(13 + 45);
    f.filter.selectToEdge(false);
    assertTrue(f.filter.hasSelection());
    assertEquals(0, f.filter.getCmdText().selStart());
    assertEquals(3, f.filter.getCmdText().selEnd());
    assertEquals(CmdRow.cmdStart(), f.field.getCaretPosition());
  }

  @Test public void shiftHomeEndOnAnEmptyCommandSelectNothing() throws Exception {
    Field f = new Field("", "CSR");
    f.field.setCaretPosition(13 + 20);
    f.filter.selectToEdge(true);
    f.filter.selectToEdge(false);
    assertFalse(f.filter.hasSelection());
    assertEquals(13 + 20, f.field.getCaretPosition());
  }

  @Test public void shiftHomeEndOnTheLabelsDoNothing() throws Exception {
    Field f = new Field("FIND", "CSR");
    f.field.setCaretPosition(5); // "Command ===>" label
    f.filter.selectToEdge(true);
    assertFalse(f.filter.hasSelection());
    assertEquals(5, f.field.getCaretPosition());
    f.field.setCaretPosition(63); // first letter of the Scroll label
    f.filter.selectToEdge(false);
    assertFalse(f.filter.hasSelection());
    assertEquals(63, f.field.getCaretPosition());
  }

  @Test public void shiftEndAndHomeInTheScrollFieldUseTheValueEdges() throws Exception {
    Field f = new Field("", "CSR");
    f.field.setCaretPosition(75);
    f.filter.selectToEdge(true);
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(78, f.field.getSelectionEnd());
    assertEquals(78, f.field.getCaretPosition());

    f.field.setCaretPosition(76); // inside the value
    f.filter.selectToEdge(true);
    assertEquals(76, f.field.getSelectionStart());
    assertEquals(78, f.field.getSelectionEnd());
    assertEquals(78, f.field.getCaretPosition());

    f.filter.selectToEdge(false); // anchor kept, caret to the value start
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(76, f.field.getSelectionEnd());
    assertEquals(75, f.field.getCaretPosition());

    f.field.setCaretPosition(78); // no selection: select the value backwards
    f.filter.selectToEdge(false);
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(78, f.field.getSelectionEnd());
    assertEquals(75, f.field.getCaretPosition());
  }

  @Test public void shiftEndOnAnEmptyScrollValueSelectsNothing() throws Exception {
    Field f = new Field("", "");
    f.field.setCaretPosition(75);
    f.filter.selectToEdge(true);
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(75, f.field.getSelectionEnd());
    assertEquals(75, f.field.getCaretPosition());
  }

  @Test public void shiftRightExtendsAcrossTheHiddenTextAndScrolls() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(60));
    f.filter.getCmdText().setOffset(0); // window at the head, caret at cell 0
    f.filter.render("CSR", CmdRow.cmdStart());
    f.field.setCaretPosition(13);
    for (int i = 0; i < 55; i++) f.filter.extendSelection(true);
    assertTrue(f.filter.hasSelection());
    assertEquals(0, f.filter.getCmdText().selStart());
    assertEquals(55, f.filter.getCmdText().selEnd());
    assertTrue(f.filter.getCmdText().offset() > 0); // the window followed
    for (int i = 0; i < 20; i++) f.filter.extendSelection(true);
    assertEquals(60, f.filter.getCmdText().selEnd()); // stops at the real end
    for (int i = 0; i < 70; i++) f.filter.extendSelection(false);
    assertFalse(f.filter.hasSelection());
    assertEquals(CmdRow.cmdStart(), f.field.getCaretPosition()); // never on Scroll
  }

  @Test public void shiftLeftAtTheStartStaysInTheCommand() throws Exception {
    Field f = new Field("", "CSR");
    f.field.setCaretPosition(CmdRow.cmdStart());
    f.filter.extendSelection(false);
    assertFalse(f.filter.hasSelection());
    assertEquals(CmdRow.cmdStart(), f.field.getCaretPosition());
  }

  @Test public void typingOverTheSelectionReplacesAllTheHiddenText() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(60));
    f.field.setCaretPosition(13);
    f.filter.selectAllByArea();
    f.field.replaceSelection("FIND"); // the native remove+insert sequence
    assertEquals("FIND", f.filter.getCmdText().text());
    assertFalse(f.filter.hasSelection());
  }

  @Test public void backspaceOverTheSelectionDeletesAllTheHiddenText() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(60));
    f.field.setCaretPosition(13);
    f.filter.selectAllByArea();
    f.field.replaceSelection(null); // Backspace/Delete over a selection
    assertEquals(0, f.filter.getCmdText().length());
    assertFalse(f.filter.hasSelection());
  }

  @Test public void commandOverTheMaxRestoresTextAndSelection() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(CmdText.MAX));
    f.filter.getCmdText().setSelection(0, 1);
    f.filter.render("CSR", CmdRow.cmdStart());
    f.field.replaceSelection("y".repeat(CmdText.MAX)); // 512 - 1 + 512 > MAX
    assertEquals(CmdText.MAX, f.filter.getCmdText().length());
    assertEquals("x".repeat(CmdText.MAX), f.filter.getCmdText().text());
    assertTrue(f.filter.hasSelection());
    assertEquals(0, f.filter.getCmdText().selStart());
    assertEquals(1, f.filter.getCmdText().selEnd());
    assertEquals(1, f.fulls);
  }

  @Test public void cutRemovesTheWholeHiddenSelection() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(60));
    f.filter.getCmdText().setSelection(0, 60);
    f.filter.render("CSR", CmdRow.cmdStart());
    assertTrue(f.filter.cutSelection());
    assertEquals(0, f.filter.getCmdText().length());
    assertFalse(f.filter.hasSelection());
  }

  @Test public void copyLeavesTheSelectionInPlace() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "x".repeat(60));
    f.filter.getCmdText().setSelection(5, 20);
    f.filter.render("CSR", CmdRow.cmdStart());
    assertTrue(f.filter.copySelection());
    assertTrue(f.filter.hasSelection());
    assertEquals(60, f.filter.getCmdText().length());
  }

  @Test public void shiftInTheScrollFieldStaysInsideTheValue() throws Exception {
    Field f = new Field("", "CSR");
    f.field.setCaretPosition(75);
    f.filter.selectAllByArea();
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(78, f.field.getSelectionEnd());
    assertEquals(78, f.field.getCaretPosition()); // the caret ends on the right
    f.filter.extendSelection(false);
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(77, f.field.getSelectionEnd());
    for (int i = 0; i < 10; i++) f.filter.extendSelection(false);
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(75, f.field.getSelectionEnd()); // collapsed, never into the label
    for (int i = 0; i < 10; i++) f.filter.extendSelection(true);
    assertEquals(75, f.field.getSelectionStart());
    assertEquals(78, f.field.getSelectionEnd()); // clamped at the value end
    assertEquals(78, f.field.getCaretPosition());
  }

  @Test public void shiftRightPastTheTextDoesNotJump() throws Exception {
    Field f = new Field("ABC", "CSR");
    f.field.setCaretPosition(13 + 45); // a padded cell far right of the text
    f.filter.extendSelection(true);
    assertFalse(f.filter.hasSelection());
    assertEquals(13 + 45, f.field.getCaretPosition()); // no jump to the text end
    f.filter.extendSelection(false); // this one selects the last character
    assertTrue(f.filter.hasSelection());
    assertEquals(2, f.filter.getCmdText().selStart());
    assertEquals(3, f.filter.getCmdText().selEnd());
  }

  @Test public void plainCaretMoveClearsTheLogicalSelection() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "abcdef");
    f.filter.getCmdText().setSelection(0, 6);
    f.filter.render("CSR", CmdRow.cmdStart());
    assertTrue(f.filter.hasSelection());
    f.field.setCaretPosition(20); // click/native caret move
    assertFalse(f.filter.hasSelection());
  }

  @Test public void collapseSelectionMovesToTheStartOrTheEnd() throws Exception {
    Field f = new Field("", "CSR");
    f.typeAt(13, "abcdef");
    f.filter.getCmdText().setSelection(1, 4);
    f.filter.render("CSR", CmdRow.cmdStart());
    f.filter.collapseSelection(false);
    assertFalse(f.filter.hasSelection());
    assertEquals(CmdRow.cmdStart() + 1, f.field.getCaretPosition());
    f.filter.getCmdText().setSelection(1, 4);
    f.filter.render("CSR", CmdRow.cmdStart());
    f.filter.collapseSelection(true);
    assertFalse(f.filter.hasSelection());
    assertEquals(CmdRow.cmdStart() + 4, f.field.getCaretPosition());
  }
}
