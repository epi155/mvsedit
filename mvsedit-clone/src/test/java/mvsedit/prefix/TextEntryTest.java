package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The {@code TE} prefix command (ISPF Text Entry): a continuous blank area
 * below the marked line, typed as one logical line that wraps at the right
 * bound, flowed into real paragraphs inside the BOUNDS when Enter ends it.
 */
public class TextEntryTest {

  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void teInsertsAPendingAreaBelowTheMarkedLine() {
    Buffer b = buf("riga");
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "TE3");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertEquals("Text entry mode: type, Enter ends it", r.message);
    assertEquals(1, r.cursorRow);
    assertEquals(0, r.cursorCol);
    assertFalse(b.line(0).isTextEntry());
    assertFalse(b.line(0).isPendingInsert());
    for (int i = 1; i <= 3; i++) {
      assertTrue(b.line(i).isTextEntry());
      assertTrue(b.line(i).isPendingInsert()); // no line number while typing
      assertTrue(b.line(i).isPendingMulti());
      assertEquals("", b.line(i).getText());
    }
  }

  @Test public void aBareTeFillsTheDisplay() {
    Buffer b = buf("riga");
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "TE");
    new PrefixEngine().apply(b, m, -1, 0, 6); // six data rows below on the panel
    assertEquals(7, b.size());
    for (int i = 1; i <= 6; i++) assertTrue(b.line(i).isTextEntry());
  }

  @Test public void typingWrapsAtTheRightBound() {
    Buffer b = buf("riga");
    int first = TextEntry.start(b, 0, 3);
    assertNull(TextEntry.wrap(b, first, 79, 1, 80));    // still inside the line
    int[] next = TextEntry.wrap(b, first, 80, 1, 80);   // past the right bound
    assertNotNull(next);
    assertEquals(first + 1, next[0]);
    assertEquals(0, next[1]);
    assertNull(TextEntry.wrap(b, first + 2, 80, 1, 80)); // last area row: no room left
    assertNull(TextEntry.wrap(b, 0, 80, 1, 80));         // not an area row
  }

  @Test public void enterAfterTextLeavesABlankLineForANewParagraph() {
    Buffer b = buf("riga");
    int first = TextEntry.start(b, 0, 5);
    b.line(first).setText("testo");
    TextEntry.Enter e = TextEntry.enter(b, first, 1, 80);
    assertNotNull(e);
    assertFalse(e.ended);
    assertEquals(first + 2, e.row); // one blank line stays behind
    assertEquals(0, e.col);
  }

  @Test public void aTypedSpaceKeepsTheEntryAreaOpen() {
    Buffer b = buf("riga");
    int first = TextEntry.start(b, 0, 5);
    b.line(first).setText(" ");
    TextEntry.Enter move = TextEntry.enter(b, first, 1, 80);
    assertNotNull(move);
    assertFalse(move.ended, "a typed space is not a never-typed blank row");
    assertEquals(first + 2, move.row);
  }

  @Test public void aTypedSpaceIsConsolidatedIntoALine() {
    Buffer b = buf("riga");
    int first = TextEntry.start(b, 0, 3);
    b.line(first).setText(" ");
    TextEntry.Enter end = TextEntry.finish(b, 1, 80);
    assertNotNull(end);
    assertTrue(end.ended);
    assertEquals(2, b.size(), "the typed row becomes a real (empty) line");
    assertEquals("riga", b.line(0).getText());
    assertEquals("", b.line(1).getText());
    assertFalse(b.line(1).isTextEntry());
    assertFalse(b.line(1).isPendingInsert());
  }

  @Test public void enterOnABlankRowEndsTheModeAndFlowsTheParagraphs() {
    Buffer b = buf("riga");
    int first = TextEntry.start(b, 0, 6);
    b.line(first).setText("primo paragrafo");
    b.line(first + 2).setText("secondo paragrafo");
    TextEntry.Enter move = TextEntry.enter(b, first, 1, 80);
    assertFalse(move.ended);
    assertEquals(first + 2, move.row);
    TextEntry.Enter end = TextEntry.enter(b, first + 4, 1, 80); // blank row: end
    assertNotNull(end);
    assertTrue(end.ended);
    assertEquals(4, b.size()); // the marked line, two paragraphs and the blank
    assertEquals("riga", b.line(0).getText());
    assertEquals("primo paragrafo", b.line(1).getText());
    assertEquals("", b.line(2).getText());
    assertEquals("secondo paragrafo", b.line(3).getText());
    assertEquals("Text entry ended: 3 lines", end.message);
    assertEquals(first, end.row);
    assertFalse(b.line(1).isTextEntry());
    assertFalse(b.line(1).isPendingInsert());
  }

  @Test public void anEmptyAreaDisappears() {
    Buffer b = buf("riga", "dopo");
    TextEntry.start(b, 0, 4);
    TextEntry.Enter end = TextEntry.enter(b, 1, 1, 80); // blank row: end
    assertNotNull(end);
    assertTrue(end.ended);
    assertEquals(2, b.size());
    assertEquals("riga", b.line(0).getText());
    assertEquals("dopo", b.line(1).getText());
    assertEquals(0, end.row);
    assertEquals("Text entry ended", end.message);
  }

  @Test public void theFlowUsesTheCurrentBounds() {
    Buffer b = buf("riga");
    int first = TextEntry.start(b, 0, 5);
    b.line(first).setText("aaa bbb ccc ddd eee");
    b.line(first + 1).setText("fff ggg hhh");
    TextEntry.Enter end = TextEntry.enter(b, first + 2, 1, 20);
    assertTrue(end.ended);
    assertEquals(3, b.size());
    assertEquals("aaa bbb ccc ddd eee", b.line(1).getText());
    assertEquals("fff ggg hhh", b.line(2).getText());
  }

  @Test public void finishRejoinsAWordSplitByTheWrap() {
    Buffer b = buf("riga");
    int first = TextEntry.start(b, 0, 4);
    // the first row fills the 26-column window and ends in the middle of "che"
    b.line(first).setText("nel mezzo del cammin di ch");
    b.line(first + 1).setText("e la diritta via era smarrita");
    TextEntry.Enter end = TextEntry.finish(b, 1, 26);
    assertTrue(end.ended);
    assertFalse(b.line(first).getText().endsWith("ch"));
    StringBuilder all = new StringBuilder();
    for (int i = first; i < b.size(); i++) all.append(b.line(i).getText()).append(' ');
    assertTrue(all.toString().contains("che la diritta via"), all.toString());
    assertFalse(all.toString().contains("ch e la"), all.toString());
  }

  @Test public void finishKeepsTheIndentationOfTheBounds() {
    Buffer b = buf("riga");
    int first = TextEntry.start(b, 0, 4);
    b.line(first).setText("    aaa bbb ccc ddd");
    b.line(first + 1).setText("    eee fff ggg");
    TextEntry.Enter end = TextEntry.finish(b, 5, 24); // 20-column window at col 5
    assertTrue(end.ended);
    assertEquals("    aaa bbb ccc ddd eee", b.line(first).getText());
    assertEquals("    fff ggg", b.line(first + 1).getText());
    for (int i = first; i < b.size(); i++) {
      String t = b.line(i).getText();
      if (!t.isEmpty()) assertTrue(t.startsWith("    "), t);
    }
  }

  @Test public void finishInsertsOneBlankBetweenRowsThatFitTheWindow() {
    Buffer b = buf("riga");
    int first = TextEntry.start(b, 0, 4);
    b.line(first).setText("aaa bbb");
    b.line(first + 1).setText("ccc ddd");
    TextEntry.Enter end = TextEntry.finish(b, 1, 20);
    assertTrue(end.ended);
    assertEquals("aaa bbb ccc ddd", b.line(first).getText());
  }

  @Test public void aNewTeClosesThePreviousArea() {
    Buffer b = buf("riga", "dopo");
    int first = TextEntry.start(b, 0, 3);
    b.line(first).setText("testo");
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "TE2");
    new PrefixEngine().apply(b, m);
    assertEquals(5, b.size());
    assertEquals("testo", b.line(3).getText()); // the old area was flowed first
    assertTrue(b.line(1).isTextEntry());
    assertTrue(b.line(2).isTextEntry());
    assertFalse(b.line(3).isTextEntry());
  }
}
