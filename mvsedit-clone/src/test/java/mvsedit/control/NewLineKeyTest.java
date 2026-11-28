package mvsedit.control;

import mvsedit.view.KbdMode;
import org.junit.jupiter.api.Test;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * NEWLINE key: HOST keymap -> plain Enter; PC keymap -> Shift+Enter.
 */
public class NewLineKeyTest {
  private static KeyEvent enter(int mods) {
    return new KeyEvent(new java.awt.Component() {}, 0, 0L, mods,
        KeyEvent.VK_ENTER, KeyEvent.CHAR_UNDEFINED);
  }

  @Test public void hostKeymapUsesThePlainEnter() {
    assertTrue(EditController.isNewLineKey(KbdMode.HOST, enter(0)));
    assertFalse(EditController.isNewLineKey(KbdMode.HOST, enter(InputEvent.SHIFT_DOWN_MASK)));
  }

  @Test public void pcKeymapUsesShiftEnter() {
    assertTrue(EditController.isNewLineKey(KbdMode.PC, enter(InputEvent.SHIFT_DOWN_MASK)));
    assertFalse(EditController.isNewLineKey(KbdMode.PC, enter(0)));
  }

  @Test public void ctrlAndMetaAreNeverNewLine() {
    assertFalse(EditController.isNewLineKey(KbdMode.HOST, enter(InputEvent.CTRL_DOWN_MASK)));
    assertFalse(EditController.isNewLineKey(KbdMode.PC, enter(InputEvent.SHIFT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK)));
    assertFalse(EditController.isNewLineKey(KbdMode.PC, enter(InputEvent.META_DOWN_MASK)));
  }

  @Test public void aNullKeymapFallsBackToPcAndNullEventIsNeverNewLine() {
    assertTrue(EditController.isNewLineKey(null, enter(InputEvent.SHIFT_DOWN_MASK)));
    assertFalse(EditController.isNewLineKey(null, enter(0)));
    assertFalse(EditController.isNewLineKey(KbdMode.HOST, null));
    assertFalse(EditController.isNewLineKey(KbdMode.PC, null));
  }
}
