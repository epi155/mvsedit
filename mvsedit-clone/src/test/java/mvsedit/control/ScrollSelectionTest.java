package mvsedit.control;

import mvsedit.edit.RectMark;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Scrolling leaves the rectangular selection anchored to the file cells; the
 * next Shift+arrow must start a new selection when the old caret is no longer
 * under the cursor, instead of stretching the old rectangle.
 */
public class ScrollSelectionTest {
  @Test public void noSelectionStartsOne() {
    assertTrue(EditController.startsNewSelection(null, 3, 5));
  }

  @Test public void aSelectionFollowingTheCursorIsExtended() {
    RectMark m = RectMark.of(1, 2, 3, 5).withCaret(3, 5);
    assertFalse(EditController.startsNewSelection(m, 3, 5));
  }

  @Test public void afterAScrollTheCaretIsNoLongerAtTheCursor() {
    // one wheel notch moved the text: the cursor sits on another row, the
    // selection kept its file cells
    RectMark m = RectMark.of(1, 2, 3, 5);
    assertTrue(EditController.startsNewSelection(m, 6, 5), "a new selection starts");
    assertTrue(EditController.startsNewSelection(m, 3, 9), "also after a horizontal scroll");
  }
}
