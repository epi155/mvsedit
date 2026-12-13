package mvsedit.edit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

  @Test public void insertOnTheLastCellOfTheRecordFitsExactly() {
    // "abc" + X is four characters: the last cell must be writable
    assertEquals("abcX", GridTyping.type("abc", 3, 'X', true, 4));
  }

  @Test public void insertNeverPadsAfterTheCaret() {
    // the cell under the caret shifts right: no blank that was never typed
    assertEquals("abcX", GridTyping.type("abc", 3, 'X', true, 10));
    String once = GridTyping.type("abc", 3, 'X', true, 10);
    assertEquals("abcXY", GridTyping.type(once, 4, 'Y', true, 10));
  }

  @Test public void insertPadsOnlyUpToTheCaret() {
    // blanks before the caret are real padding, the caret cell is the character
    assertEquals("ab  X", GridTyping.type("ab", 4, 'X', true, 10));
    assertNull(GridTyping.type("ab", 4, 'X', true, 4));
  }

  @Test public void insertOnTheLastColumnOfAFullWidthRecordIsAccepted() {
    String out = GridTyping.type("ab", 79, 'X', true, 80);
    assertEquals(80, out.length());
    assertEquals('X', out.charAt(79));
  }

  @Test public void aWholeRecordCanBeTypedInInsertMode() {
    int lrecl = 80;
    String text = "";
    for (int i = 0; i < lrecl; i++) {
      String next = GridTyping.type(text, i, (char) ('A' + i % 26), true, lrecl);
      assertNotNull(next, "keystroke " + (i + 1) + " refused");
      text = next;
    }
    assertEquals(lrecl, text.length());
    assertNull(GridTyping.type(text, lrecl, 'X', true, lrecl)); // record really full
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
