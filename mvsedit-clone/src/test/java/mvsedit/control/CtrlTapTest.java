package mvsedit.control;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.event.KeyEvent;

import static mvsedit.control.CtrlTap.Out.*;
import static mvsedit.control.CtrlTap.Side.LEFT;
import static mvsedit.control.CtrlTap.Side.RIGHT;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class CtrlTapTest {
  private KeyEvent key(int id, int location) {
    return new KeyEvent(new JPanel(), id, System.currentTimeMillis(), 0,
        KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED, location);
  }

  @Test public void sideOf() {
    assertEquals(RIGHT, CtrlTap.sideOf(key(KeyEvent.KEY_PRESSED, KeyEvent.KEY_LOCATION_RIGHT)));
    assertEquals(LEFT, CtrlTap.sideOf(key(KeyEvent.KEY_PRESSED, KeyEvent.KEY_LOCATION_LEFT)));
    assertEquals(LEFT, CtrlTap.sideOf(key(KeyEvent.KEY_PRESSED, KeyEvent.KEY_LOCATION_UNKNOWN)));
    assertEquals(LEFT, CtrlTap.sideOf(key(KeyEvent.KEY_PRESSED, KeyEvent.KEY_LOCATION_STANDARD)));
  }

  @Test public void rightTapFiresEnterOnce() {
    CtrlTap t = new CtrlTap();
    assertEquals(ENTER_NOW, t.press(RIGHT, false));
    assertEquals(NONE, t.press(RIGHT, false)); // held-key auto-repeat suppressed
    assertEquals(NONE, t.release(RIGHT));
    assertEquals(ENTER_NOW, t.press(RIGHT, false)); // re-armed by release
  }

  @Test public void leftNeverEnters() {
    CtrlTap t = new CtrlTap();
    assertEquals(NONE, t.press(LEFT, false)); // free: waits for C/V/X
    assertEquals(NONE, t.release(LEFT));
    assertEquals(NONE, t.press(LEFT, false));
  }

  @Test public void leftResetsOnlyWhenLocked() {
    CtrlTap t = new CtrlTap();
    assertEquals(RESET_NOW, t.press(LEFT, true));
    assertEquals(NONE, t.release(LEFT));
  }

  @Test public void rightWhileLockedStillEnters() {
    // lock handling lives in the caller (same message as the Enter key)
    CtrlTap t = new CtrlTap();
    assertEquals(ENTER_NOW, t.press(RIGHT, true));
  }
}
