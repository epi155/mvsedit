package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class ClipPasteTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }
  private Map<Integer,String> marks(Object... kv) {
    Map<Integer,String> m = new HashMap<>();
    for (int i = 0; i < kv.length; i += 2) m.put((Integer) kv[i], (String) kv[i + 1]);
    return m;
  }
  private List<String> clip(String... rows) { return new ArrayList<>(List.of(rows)); }

  @Test public void pasteAfter() {
    Buffer b = buf("A", "B", "C");
    ClipPaste.Result r = ClipPaste.apply(b, clip("X"), marks(1, "A"));
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertTrue(b.line(2).getText().startsWith("X"));
  }

  @Test public void pasteBefore() {
    Buffer b = buf("A", "B");
    ClipPaste.Result r = ClipPaste.apply(b, clip("X"), marks(0, "B"));
    assertTrue(r.ok, r.message);
    assertTrue(b.line(0).getText().startsWith("X"));
    assertEquals(3, b.size());
  }

  @Test public void pasteRepeats() {
    Buffer b = buf("A");
    ClipPaste.Result r = ClipPaste.apply(b, clip("X"), marks(0, "A2"));
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size());
  }

  @Test public void pasteOverlayFillsOnlyTheBlanks() {
    Buffer b = buf("a  d");
    ClipPaste.Result r = ClipPaste.apply(b, clip("XYZW"), marks(0, "O"));
    assertTrue(r.ok, r.message);
    assertEquals("aYZd", b.line(0).getText());
    // a full receiving line is left untouched
    Buffer b2 = buf("abcd");
    assertTrue(ClipPaste.apply(b2, clip("XY"), marks(0, "O")).ok);
    assertEquals("abcd", b2.line(0).getText());
  }

  @Test public void pasteOverlayUsesTheBounds() {
    Buffer b = buf("     ");
    b.getProfile().leftBound = 3;
    b.getProfile().rightBound = 4;
    assertTrue(ClipPaste.apply(b, clip("ABCD"), marks(0, "O")).ok);
    assertEquals("  CD ", b.line(0).getText());
  }

  @Test public void pasteOverlayCountIsTheNumberOfReceivingLines() {
    Buffer b = buf("    ", "    ");
    assertTrue(ClipPaste.apply(b, clip("AB"), marks(0, "O2")).ok);
    assertEquals("AB  ", b.line(0).getText());
    assertEquals("AB  ", b.line(1).getText());
  }

  @Test public void pasteOverlayBlock() {
    Buffer b = buf("  ab", "  cd");
    ClipPaste.Result r = ClipPaste.apply(b, clip("12", "34"), marks(0, "OO", 1, "OO"));
    assertTrue(r.ok, r.message);
    assertEquals("12ab", b.line(0).getText());
    assertEquals("34cd", b.line(1).getText());
  }

  @Test public void pasteOverlayBlockCountMismatch() {
    Buffer b = buf("aaaa", "bbbb");
    ClipPaste.Result r = ClipPaste.apply(b, clip("X"), marks(0, "OO", 1, "OO"));
    assertFalse(r.ok);
    assertTrue(r.message.contains("buffer has"), r.message);
    // unchanged
    assertTrue(b.line(0).getText().startsWith("aaaa"));
    assertTrue(b.line(1).getText().startsWith("bbbb"));
  }

  @Test public void pasteIncompleteOo() {
    Buffer b = buf("A", "B");
    assertFalse(ClipPaste.apply(b, clip("X"), marks(0, "OO")).ok);
  }

  @Test public void pasteNoMarks() {
    Buffer b = buf("A");
    assertFalse(ClipPaste.apply(b, clip("X"), new HashMap<>()).ok);
  }

  @Test public void pasteRejectsForeignMarks() {
    Buffer b = buf("A");
    ClipPaste.Result r = ClipPaste.apply(b, clip("X"), marks(0, "D"));
    assertFalse(r.ok);
    assertTrue(r.message.contains("A/B/O/OO"), r.message);
  }

  @Test public void pasteEmptyClip() {
    Buffer b = buf("A");
    assertFalse(ClipPaste.apply(b, new ArrayList<>(), marks(0, "A")).ok);
  }

  @Test public void pasteAtMarkers() {
    Buffer b = buf("A", "B");
    // Top marker folded to -1 (B) and Bottom marker to size (A)
    ClipPaste.Result r = ClipPaste.apply(b, clip("X"), marks(-1, "B", 2, "A"));
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertTrue(b.line(0).getText().startsWith("X"));       // top
    assertTrue(b.line(3).getText().startsWith("X"));       // bottom
  }

  @Test public void fixedInsertTruncatesByCodePoint() {
    Buffer b = buf("A");
    b.setFixedLrecl(3);
    ClipPaste.Result r = ClipPaste.apply(b, clip("ABCDE", "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00X"),
        marks(0, "A"));
    assertTrue(r.ok, r.message);
    assertEquals("A", b.text(0));
    assertEquals("ABC", b.text(1));
    assertEquals("\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00", b.text(2));
    assertEquals(2, r.truncated);
    assertTrue(r.message.contains("(2 truncated)"), r.message);
  }

  @Test public void fixedOverlayStillRefusedWhenItWouldExceedLrecl() {
    Buffer b = buf("AB");
    b.setFixedLrecl(3);
    ClipPaste.Result r = ClipPaste.apply(b, clip("XYZW"), marks(0, "O"));
    assertFalse(r.ok);
    assertTrue(r.message.contains("FIXED"), r.message);
    assertEquals("AB", b.text(0));
  }

  @Test public void insertAtPositionTruncatesFixedAndReportsFirstRow() {
    Buffer b = buf("A", "B");
    b.setFixedLrecl(2);
    ClipPaste.Result r = ClipPaste.insertAt(b, clip("LONG"), 1);
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "LO", "B"), List.of(b.text(0), b.text(1), b.text(2)));
    assertEquals(1, r.firstRow);
    assertEquals(1, r.truncated);
  }

  @Test public void insertAtClampsPosition() {
    Buffer b = buf("A");
    ClipPaste.Result r = ClipPaste.insertAt(b, clip("X", "Y"), 99);
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size());
    assertEquals(1, r.firstRow);
  }

  @Test public void textPasteRefusesAClipRowWithAnEmbeddedLineBreak() {
    Buffer b = buf("A");
    ClipPaste.Result r = ClipPaste.apply(b, clip("ok", "due\nrighe"), marks(0, "A"));
    assertFalse(r.ok);
    assertTrue(r.message.contains("line 2"), r.message);
    assertTrue(r.message.contains("embedded line break"), r.message);
    assertEquals(1, b.size(), "nothing may be pasted");
    assertEquals("A", b.text(0));
  }

  @Test public void textInsertAtRefusesAClipRowWithAnEmbeddedLineBreak() {
    Buffer b = buf("A");
    ClipPaste.Result r = ClipPaste.insertAt(b, clip("x\ry"), 0);
    assertFalse(r.ok);
    assertTrue(r.message.contains("line 1"), r.message);
    assertEquals(1, b.size(), "nothing may be pasted");
  }

  @Test public void fixedRecordsKeepAnEmbeddedLineBreak() {
    Buffer b = buf("A");
    b.setFixedLrecl(8);
    ClipPaste.Result r = ClipPaste.apply(b, clip("a\nb"), marks(0, "A"));
    assertTrue(r.ok, r.message);
    assertEquals("a\nb", b.text(1));
  }
}
