package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The {@code TF} prefix command (ISPF Text Flow): the paragraph that starts on
 * the marked line is joined and re-wrapped at word boundaries up to the
 * requested column, inside the current BOUNDS. The example is the one in the
 * ISPF manual (TF50, bounds 1-72).
 */
public class TextFlowTest {

  /** The paragraph of Figure 101, one line per array element. */
  private static final String[] BEFORE = {
    "When inserting new text. The text flow (or",
    "TF) line command can be helpful in",
    "realizing your paragraph.  For example, you might begin typing a word",
    "at the right side of the panel with it ending on the next line at the",
    "left side.  When you press the Enter key to end text entry, the data is",
    "flowed together into a paragraph and any embedded blanks are preserved.",
    "The left and right sides of the paragraph are determined by the current",
    "bounds."
  };

  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  private Buffer beforeBuffer() {
    String[] rows = new String[BEFORE.length + 2];
    System.arraycopy(BEFORE, 0, rows, 0, BEFORE.length);
    rows[BEFORE.length] = "";              // the blank line that ends the paragraph
    rows[BEFORE.length + 1] = "altra riga"; // ... and the rest of the file
    return buf(rows);
  }

  @Test public void wrapReproducesTheManualExample() {
    List<String> out = TextFlow.wrap(TextFlow.join(List.of(BEFORE)), 50);
    assertEquals(List.of(
        "When inserting new text. The text flow (or TF)",
        "line command can be helpful in realizing your",
        "paragraph.  For example, you might begin typing a",
        "word at the right side of the panel with it ending",
        "on the next line at the left side.  When you press",
        "the Enter key to end text entry, the data is",
        "flowed together into a paragraph and any embedded",
        "blanks are preserved. The left and right sides of",
        "the paragraph are determined by the current",
        "bounds."), out);
  }

  @Test public void embeddedBlanksArePreservedAndLineBreaksBecomeOneBlank() {
    assertEquals("aaa  bbb ccc", TextFlow.join(List.of("aaa  bbb", "   ccc")));
  }

  @Test public void aWordSplitByTheDisplayWrapIsRejoined() {
    // the first row fills the whole window and ends on a non-blank: the next
    // row continues the same word ("ch" + "e" = "che"), no blank between them
    assertEquals("una selva oscura che la diritta via",
        TextFlow.joinWrapped(List.of("una selva oscura ch", "e la diritta via"), 19));
  }

  @Test public void aRowThatEndsBeforeTheBoundGetsOneBlank() {
    assertEquals("aaa bbb ccc", TextFlow.joinWrapped(List.of("aaa bbb", "ccc"), 20));
    // a wrapped continuation that starts on a blank is a new word too
    assertEquals("aaaaaaaaaaaaaaaaaaa ccc",
        TextFlow.joinWrapped(List.of("aaaaaaaaaaaaaaaaaaa", " ccc"), 19));
  }

  @Test public void tfFlowsTheMarkedParagraphAndLeavesTheRest() {
    Buffer b = beforeBuffer();
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "TF50");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("Text flowed to column 50 (10 lines)", r.message);
    assertEquals(12, b.size()); // 10 flowed lines + the blank + the following line
    assertEquals("When inserting new text. The text flow (or TF)", b.line(0).getText());
    assertEquals("line command can be helpful in realizing your", b.line(1).getText());
    assertEquals("bounds.", b.line(9).getText());
    assertEquals("", b.line(10).getText());       // the paragraph separator is untouched
    assertEquals("altra riga", b.line(11).getText());
    assertEquals(0, r.cursorRow);
    assertEquals(0, r.cursorCol);
  }

  @Test public void theParagraphEndsAtTheFirstBlankLine() {
    Buffer b = buf("aaa bbb", "ccc ddd", "", "eee fff");
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "TF");
    new PrefixEngine().apply(b, m);
    assertEquals(3, b.size());
    assertEquals("aaa bbb ccc ddd", b.line(0).getText()); // joined, fits the bounds
    assertEquals("", b.line(1).getText());
    assertEquals("eee fff", b.line(2).getText());
  }

  @Test public void aBareTfUsesTheRightBoundAndANumberPastItIsClamped() {
    assertEquals(80, TextFlow.column(0, false, 1, 80));
    assertEquals(50, TextFlow.column(50, true, 1, 80));
    assertEquals(80, TextFlow.column(120, true, 1, 80)); // clamped to the right bound
    assertEquals(2, TextFlow.column(1, true, 1, 80));     // at least one text column
  }

  @Test public void nothingHappensOnABlankLine() {
    Buffer b = buf("", "aaa bbb");
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "TF50");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(2, b.size());
    assertEquals("aaa bbb", b.line(1).getText());
    assertEquals("No text to flow", r.message);
  }

  @Test public void textOutsideTheBoundsStaysOnItsLine() {
    // sequence number field outside the flow window (cols 73-80)
    String pad = " ".repeat(72);
    Buffer b = buf("aaa bbb" + pad + "00000010", "ccc ddd" + pad + "00000020");
    b.getProfile().rightBound = 72;
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "TF");
    new PrefixEngine().apply(b, m);
    assertEquals(1, b.size()); // the paragraph became one line
    assertTrue(b.line(0).getText().startsWith("aaa bbb ccc ddd"));
    assertTrue(b.line(0).getText().endsWith("00000010")); // the first line keeps its field
  }

  @Test public void joinWrappedToleratesADegenerateWidth() {
    assertEquals("abc", TextFlow.joinWrapped(List.of("abc"), 0));
    assertEquals("abc", TextFlow.joinWrapped(List.of("abc"), 1));
    // width 1: una riga piena e non blank e' una parola spezzata
    assertEquals("ab", TextFlow.joinWrapped(List.of("a", "b"), 0));
    assertEquals("a b", TextFlow.joinWrapped(List.of("a", " b"), 0));
    assertEquals("abc", TextFlow.joinWrapped(List.of("abc"), -3));
  }
}
