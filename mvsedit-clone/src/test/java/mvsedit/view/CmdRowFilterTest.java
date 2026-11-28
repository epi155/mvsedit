package mvsedit.view;

import org.junit.jupiter.api.Test;

import javax.swing.text.BadLocationException;
import javax.swing.text.PlainDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CmdRowFilterTest {
  private static class Doc {
    final PlainDocument doc = new PlainDocument();
    int violations;
    final CmdRowFilter filter;

    Doc(String cmd, String scroll) throws BadLocationException {
      this(cmd, scroll, true);
    }

    Doc(String cmd, String scroll, boolean insert) throws BadLocationException {
      filter = new CmdRowFilter(80, () -> violations++, null, () -> insert);
      doc.setDocumentFilter(filter);
      filter.runBypass(() -> {
        try { doc.insertString(0, CmdRow.format(cmd, scroll, 80), null); }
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
    d.type(0, "X"); // over "Command ===>" label
    d.type(65, "Y"); // over "Scroll ===>" label
    assertEquals(2, d.violations);
    assertEquals("", CmdRow.getCommandText(d.text(), 80));
    assertEquals(80, d.text().length());
  }

  @Test public void overflowTruncated() throws Exception {
    Doc d = new Doc("", "CSR");
    d.type(13, "X".repeat(100));
    assertEquals(80, d.text().length());
    assertEquals("CSR", CmdRow.getScrollText(d.text(), 80)); // scroll untouched
    assertEquals(50, CmdRow.getCommandText(d.text(), 80).length());
    assertEquals(0, d.violations);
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

  @Test public void bypassWritesFreely() throws Exception {
    Doc d = new Doc("", "CSR");
    d.filter.runBypass(() -> {
      try { d.doc.remove(0, d.doc.getLength()); d.doc.insertString(0, CmdRow.format("FIND", "PAGE", 80), null); }
      catch (BadLocationException e) { throw new RuntimeException(e); }
    });
    assertEquals(0, d.violations);
    assertEquals("FIND", CmdRow.getCommandText(d.text(), 80));
    assertEquals("PAGE", CmdRow.getScrollText(d.text(), 80));
  }

  /** Caret behavior through a real (headless, windowless) JTextField. */
  private static class Field {
    final javax.swing.JTextField field = new javax.swing.JTextField();
    int violations;
    Field(String cmd, String scroll) {
      this(cmd, scroll, true);
    }
    Field(String cmd, String scroll, boolean insert) {
      CmdRowFilter f = new CmdRowFilter(80, () -> violations++, field, () -> insert);
      ((javax.swing.text.AbstractDocument) field.getDocument()).setDocumentFilter(f);
      f.runBypass(() -> field.setText(CmdRow.format(cmd, scroll, 80)));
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
}
