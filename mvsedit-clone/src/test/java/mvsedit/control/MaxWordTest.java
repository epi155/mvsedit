package mvsedit.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MaxWordTest {
  @Test public void maxWords() {
    assertTrue(EditController.isMaxWord("M"));
    assertTrue(EditController.isMaxWord("m"));
    assertTrue(EditController.isMaxWord("MAX"));
    assertTrue(EditController.isMaxWord(" max "));
    assertFalse(EditController.isMaxWord("MA"));
    assertFalse(EditController.isMaxWord("MM"));
    assertFalse(EditController.isMaxWord(""));
    assertFalse(EditController.isMaxWord(null));
    assertFalse(EditController.isMaxWord("FIND M"));
  }
}
