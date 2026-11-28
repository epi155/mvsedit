package mvsedit.edit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The stream selection: ordered range, first/last row partial, either direction. */
public class FlowMarkTest {
  @Test public void forwardAcrossRowsLeavesTheFirstAndLastPartial() {
    FlowMark m = FlowMark.of(0, 2, 2, 2);
    assertArrayEquals(new int[] { 2, 5 }, m.span(0, "abcdef"));
    assertArrayEquals(new int[] { 0, 1 }, m.span(1, "xy"));
    assertArrayEquals(new int[] { 0, 2 }, m.span(2, "12345"));
    assertNull(m.span(3, "outside"));
    assertEquals(0, m.firstRow());
    assertEquals(2, m.lastRow());
    assertFalse(m.isBlock());
  }

  @Test public void backwardSelectionHasTheSameSpans() {
    FlowMark m = FlowMark.of(2, 2, 0, 2);
    assertArrayEquals(new int[] { 2, 5 }, m.span(0, "abcdef"));
    assertArrayEquals(new int[] { 0, 1 }, m.span(1, "xy"));
    assertArrayEquals(new int[] { 0, 2 }, m.span(2, "12345"));
  }

  @Test public void sameRowInBothDirections() {
    assertArrayEquals(new int[] { 1, 4 }, FlowMark.of(1, 4, 1, 1).span(1, "abcdef"));
    assertArrayEquals(new int[] { 1, 4 }, FlowMark.of(1, 1, 1, 4).span(1, "abcdef"));
  }

  @Test public void aRowPastTheTextContributesNothing() {
    FlowMark m = FlowMark.of(0, 8, 1, 1); // starts past the end of the first line
    assertNull(m.span(0, "abc"));
    assertArrayEquals(new int[] { 0, 1 }, m.span(1, "xy"));
    assertNull(m.span(1, ""), "an empty line has no cells");
  }

  @Test public void trimTrailingStopsAtTheLastWrittenCharacter() {
    FlowMark m = FlowMark.all(1, 3, true);
    assertArrayEquals(new int[] { 0, 0 }, m.span(0, "a   "));
    assertArrayEquals(new int[] { 0, 1 }, m.span(1, "bc  "));
    assertArrayEquals(new int[] { 0, 3 }, FlowMark.all(1, 3, false).span(0, "a   "));
    assertArrayEquals(new int[] { 0, 2 }, m.withCaret(0, 2).span(0, "a   "),
        "extending the whole-file selection goes back to the normal range");
  }

  @Test public void aSingleCellIsThePlainClick() {
    FlowMark m = FlowMark.start(3, 4);
    assertTrue(m.isSingleCell());
    assertTrue(m.caretAt(3, 4));
    assertFalse(m.caretAt(3, 5));
    assertFalse(FlowMark.of(3, 4, 3, 5).isSingleCell());
    assertFalse(FlowMark.of(3, 4, 4, 4).isSingleCell());
  }
}
