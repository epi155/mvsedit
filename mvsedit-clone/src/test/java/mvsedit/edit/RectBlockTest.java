package mvsedit.edit;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class RectBlockTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void copyPadsShortLines() {
    Buffer b = buf("abcdefgh", "xy");
    List<String> c = RectBlock.copy(b, RectMark.of(0, 2, 1, 5));
    assertEquals(Arrays.asList("cdef", "    "), c);
  }

  @Test public void copyClampsRows() {
    Buffer b = buf("abcdef");
    List<String> c = RectBlock.copy(b, RectMark.of(0, 0, 5, 2));
    assertEquals(Arrays.asList("abc"), c);
  }

  @Test public void copyWithNullsOffMaterializesTheFormalCells() {
    Buffer b = buf("abcdefgh", "xy");
    // the rectangle is rectangular: the short line is padded with real spaces
    List<String> c = RectBlock.copy(b, RectMark.of(0, 2, 1, 5), false);
    assertEquals(Arrays.asList("cdef", "    "), c);
  }

  @Test public void copyWithNullsOnExcludesTheFormalCells() {
    Buffer b = buf("abcdefgh", "xy");
    // row 1 stops at its text (column 1), the selection starts at column 2
    List<String> c = RectBlock.copy(b, RectMark.of(0, 2, 1, 5), true);
    assertEquals(Arrays.asList("cdef", ""), c);
    // a partial overlap copies only the real characters of the short line
    c = RectBlock.copy(b, RectMark.of(0, 0, 1, 5), true);
    assertEquals(Arrays.asList("abcdef", "xy"), c);
  }

  @Test public void cutBlanksCellsKeepsLines() {
    Buffer b = buf("abcdef", "ghijkl");
    RectBlock.cut(b, RectMark.of(0, 1, 1, 3));
    assertEquals(2, b.size());
    assertEquals("a   ef", b.line(0).getText());
    assertEquals("g   kl", b.line(1).getText());
    assertTrue(b.isDirty());
    assertTrue(b.undo());
    assertEquals("abcdef", b.line(0).getText());
  }

  @Test public void cutWithNullsOnLeavesTheFormalCellsAlone() {
    Buffer b = buf("ab", "cdefgh");
    RectBlock.cut(b, RectMark.of(0, 1, 1, 5), true);
    // row 0 has only column 1: no real spaces are materialized past the text
    assertEquals("a ", b.line(0).getText());
    assertEquals("c     ", b.line(1).getText());
  }

  @Test public void pasteOverlaysAndExtends() {
    Buffer b = buf("----------", "----------");
    RectBlock.paste(b, 1, 3, Arrays.asList("AB", "CDEF"));
    assertEquals(3, b.size());
    assertEquals("----------", b.line(0).getText());
    assertEquals("---AB-----", b.line(1).getText());
    assertEquals("   CDEF", b.line(2).getText());
    assertTrue(b.isDirty());
    assertTrue(b.undo());
    assertEquals(2, b.size());
  }

  @Test public void pasteOfAFourByteCharacterOverwritesOneCell() {
    // U+1F600 is a surrogate pair: one character, one cell. It must replace
    // one whole character, not the two halves of itself.
    String emoji = "\uD83D\uDE00";
    Buffer b = buf("ABCDE");
    RectBlock.paste(b, 0, 1, Arrays.asList(emoji));
    assertEquals("A" + emoji + "CDE", b.line(0).getText());
  }

  @Test public void pasteAfterAPairKeepsThePairWhole() {
    String emoji = "\uD83D\uDE00";
    Buffer b = buf(emoji + "XY");
    RectBlock.paste(b, 0, 2, Arrays.asList("Z")); // char index 2 = the cell after the pair
    assertEquals(emoji + "ZY", b.line(0).getText());
  }

  @Test public void pasteEmptyDoesNothing() {
    Buffer b = buf("abc");
    RectBlock.paste(b, 0, 0, Arrays.asList());
    assertFalse(b.isDirty());
    RectBlock.paste(b, 0, 0, null);
    assertFalse(b.isDirty());
  }

  @Test public void pasteIsNotTruncated() {
    // the record width is a scroll limit, not a truncation: the text grows
    Buffer b = buf("x".repeat(72));
    RectBlock.paste(b, 0, 70, Arrays.asList("ABCDE"));
    assertEquals(75, b.line(0).getText().length());
    assertTrue(b.line(0).getText().endsWith("ABCDE"));
  }

  @Test public void textCodecRoundTrip() {
    assertEquals("", RectBlock.toText(null));
    assertEquals("", RectBlock.toText(Arrays.asList()));
    assertEquals("AB\nCDEF", RectBlock.toText(Arrays.asList("AB", "CDEF")));
    assertEquals(Arrays.asList("AB", "CDEF"), RectBlock.parseText("AB\nCDEF"));
    assertEquals(Arrays.asList("AB", "CDEF"), RectBlock.parseText("AB\r\nCDEF\r\n")); // trailing newline dropped
    assertEquals(Arrays.asList("AB", "", "CD"), RectBlock.parseText("AB\n\nCD")); // middle empty kept
    assertTrue(RectBlock.parseText("").isEmpty());
    assertTrue(RectBlock.parseText(null).isEmpty());
  }
}
