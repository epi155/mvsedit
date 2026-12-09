package mvsedit.edit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class RectMarkTest {
  @Test public void normalizesBothDirections() {
    // anchor and caret are boundaries: (5,10) .. (2,3) selects columns 3..9
    RectMark m = RectMark.of(5, 10, 2, 3);
    assertArrayEquals(new int[]{2, 3, 5, 9}, m.normalized());
    assertEquals(4, m.height());
    assertEquals(7, m.width());
  }

  @Test public void ofAndCellsBuildTheSameInclusiveRectangle() {
    assertArrayEquals(new int[]{0, 2, 1, 5}, RectMark.cells(0, 2, 1, 5).normalized());
    assertArrayEquals(new int[]{0, 2, 1, 5}, RectMark.cells(1, 5, 0, 2).normalized());
    // cells preserves the direction: the backward range keeps its anchor below
    RectMark back = RectMark.cells(1, 5, 0, 2);
    assertTrue(back.caretAt(0, 2));
    assertFalse(back.caretAt(1, 6));
  }

  @Test public void startHasNoCells() {
    RectMark m = RectMark.start(2, 4);
    assertTrue(m.isEmpty());
    assertNull(m.span(2, "abcdef"));
  }

  @Test public void withCaretFollowsTheCaretBoundary() {
    RectMark m = RectMark.start(2, 4).withCaret(4, 8);
    assertArrayEquals(new int[]{2, 4, 4, 7}, m.normalized());
    assertTrue(m.contains(3, 6));
    assertFalse(m.contains(4, 8), "the caret boundary is not a selected cell");
    assertFalse(m.contains(5, 6));
  }

  @Test public void aVerticalMoveKeepsOneColumn() {
    RectMark m = RectMark.of(0, 4, 2, 4);
    assertArrayEquals(new int[]{0, 4, 2, 4}, m.normalized());
    assertEquals(1, m.width());
    assertArrayEquals(new int[]{4, 4}, m.span(1, "abcdefgh"));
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

  @Test public void allCoversTheWholeFileAndTrimsOnlyWhenAsked() {
    RectMark m = RectMark.all(9, 71, true);
    // 71 is the exclusive caret boundary: the last selected column is 70
    assertArrayEquals(new int[] { 0, 0, 9, 70 }, m.normalized());
    assertTrue(m.trimsTrailing());
    assertFalse(RectMark.all(9, 71, false).trimsTrailing());
    assertFalse(m.withCaret(0, 3).trimsTrailing(), "extending clears the whole-file trim");
  }
}
