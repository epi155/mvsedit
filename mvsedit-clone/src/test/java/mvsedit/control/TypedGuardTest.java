package mvsedit.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ctrl-combos must never land in the text (their keyTyped carries a control char). */
public class TypedGuardTest {
  @Test public void controlCharsIgnored() {
    assertTrue(EditController.ignoreTypedChar('\u0003')); // Ctrl+C
    assertTrue(EditController.ignoreTypedChar('\u0018')); // Ctrl+X
    assertTrue(EditController.ignoreTypedChar('\u0016')); // Ctrl+V
    assertTrue(EditController.ignoreTypedChar('\u0001')); // Ctrl+A
    assertTrue(EditController.ignoreTypedChar((char) 127)); // DEL
  }

  @Test public void realGlyphsPass() {
    assertFalse(EditController.ignoreTypedChar('a'));
    assertFalse(EditController.ignoreTypedChar('@')); // incl. AltGr glyphs
    assertFalse(EditController.ignoreTypedChar('é'));
    assertFalse(EditController.ignoreTypedChar(' '));
    // newline/tab/esc are filtered by the caller line, not here
    assertFalse(EditController.ignoreTypedChar('\n'));
    assertFalse(EditController.ignoreTypedChar('\t'));
    assertFalse(EditController.ignoreTypedChar((char) 27));
  }
}
