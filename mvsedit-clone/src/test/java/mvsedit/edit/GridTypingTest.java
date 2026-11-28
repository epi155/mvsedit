package mvsedit.edit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Typing on a data cell stops at the record width instead of truncating. */
public class GridTypingTest {

  @Test public void overwriteInsideTheRecordKeepsTheLength() {
    assertEquals("abXde", GridTyping.type("abcde", 2, 'X', false, 5));
  }

  @Test public void overwriteOnTheLastCellFitsExactly() {
    assertEquals("abcdX", GridTyping.type("abcde", 4, 'X', false, 5));
  }

  @Test public void insertIntoAFullRecordIsRefused() {
    assertNull(GridTyping.type("abcde", 2, 'X', true, 5));
    assertNull(GridTyping.type("abcde", 5, 'X', true, 5)); // caret past the end
  }

  @Test public void growingPastTheRecordIsRefused() {
    // overwrite at a column past the text pads with blanks up to the last cell
    assertEquals("ab  X", GridTyping.type("ab", 4, 'X', false, 5));
    // ...but one cell further would need a sixth character
    assertNull(GridTyping.type("ab", 5, 'X', false, 5));
    assertNull(GridTyping.type("ab   ", 5, 'X', false, 5));
  }

  @Test public void insertWithRoomStillWorks() {
    assertEquals("abXcde", GridTyping.type("abcde", 2, 'X', true, 6));
  }

  @Test public void anAlreadyOverlongRowStaysEditableInPlace() {
    // a narrower LRECL does not truncate existing text: overwrite keeps working
    assertEquals("abcXef", GridTyping.type("abcdef", 3, 'X', false, 4));
    assertNull(GridTyping.type("abcdef", 3, 'X', true, 4)); // any growth is refused
  }

  @Test public void overwriteReplacesAWholeSurrogatePair() {
    String emoji = "\uD83D\uDE00"; // one cell, two chars
    String out = GridTyping.type("a" + emoji + "b", 1, 'X', false, 4);
    assertEquals("aXb", out);
  }

  @Test public void nullTextIsAnEmptyRow() {
    assertEquals("X", GridTyping.type(null, 0, 'X', false, 1));
  }

  @Test public void negativeColumnClampsToTheStart() {
    assertEquals("Xbc", GridTyping.type("abc", -3, 'X', false, 3));
  }

  @Test public void nullMeansTheKeyboardMustLockNotATruncation() {
    // the helper never returns a shortened text: refusal is all-or-nothing
    assertNull(GridTyping.type("abc", 0, 'X', true, 3));
  }
}
