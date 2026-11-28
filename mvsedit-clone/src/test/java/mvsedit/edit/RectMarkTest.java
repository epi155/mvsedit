package mvsedit.edit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class RectMarkTest {
  @Test public void normalizesBothDirections() {
    RectMark m = RectMark.of(5, 10, 2, 3);
    assertArrayEquals(new int[]{2, 3, 5, 10}, m.normalized());
    assertEquals(4, m.height());
    assertEquals(8, m.width());
  }

  @Test public void startIsSingleCell() {
    RectMark m = RectMark.start(2, 4);
    assertArrayEquals(new int[]{2, 4, 2, 4}, m.normalized());
    assertTrue(m.contains(2, 4));
    assertFalse(m.contains(2, 5));
    assertFalse(m.contains(3, 4));
  }

  @Test public void withCaretFollows() {
    RectMark m = RectMark.start(2, 4).withCaret(4, 8);
    assertArrayEquals(new int[]{2, 4, 4, 8}, m.normalized());
    assertTrue(m.contains(3, 6));
    assertFalse(m.contains(5, 6));
  }

  @Test public void clampsNegativeCols() {
    RectMark m = RectMark.of(0, -5, 1, -1);
    assertArrayEquals(new int[]{0, 0, 1, 0}, m.normalized());
  }

  @Test public void caretAtIsOnlyTheCaretEnd() {
    RectMark m = RectMark.of(2, 4, 4, 8);
    assertTrue(m.caretAt(4, 8));
    assertFalse(m.caretAt(2, 4), "the anchor is not the caret");
    assertFalse(m.caretAt(4, 7));
    assertFalse(m.caretAt(3, 8));
    assertTrue(RectMark.of(0, 0, 1, -1).caretAt(1, -5), "negative columns clamp");
  }

  @Test public void allCoversTheWholeFileAndTrimsOnlyWhenAsked() {    RectMark m = RectMark.all(9, 71, true);
    assertArrayEquals(new int[] { 0, 0, 9, 71 }, m.normalized());
    assertTrue(m.trimsTrailing());
    assertFalse(RectMark.all(9, 71, false).trimsTrailing());
    assertFalse(m.withCaret(0, 3).trimsTrailing(), "extending clears the whole-file trim");
  }
}
