package mvsedit.control;

import org.junit.jupiter.api.Test;

import java.awt.event.KeyEvent;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class KeyboardLockTest {
  @Test public void lockReset() {
    KeyboardLock l = new KeyboardLock();
    assertFalse(l.isLocked());
    assertFalse(l.reset()); // nothing to clear
    l.lock("protected position");
    assertTrue(l.isLocked());
    assertTrue(l.reset());
    assertFalse(l.isLocked());
  }
  @Test public void protectedWriteLocks() {
    KeyboardLock l = new KeyboardLock();
    ScreenCursor gap = ScreenCursor.atGap(2);
    assertTrue(gap.isProtected());
    if (gap.isProtected()) l.lock("protected position");
    assertTrue(l.isLocked());
  }
  @Test public void onlyEscPassesWhenLocked() {
    assertFalse(EditController.inhibitedWhenLocked(KeyEvent.VK_ESCAPE));
    assertTrue(EditController.inhibitedWhenLocked(KeyEvent.VK_DOWN));
    assertTrue(EditController.inhibitedWhenLocked(KeyEvent.VK_ENTER));
    assertTrue(EditController.inhibitedWhenLocked(KeyEvent.VK_F8));
    assertTrue(EditController.inhibitedWhenLocked(KeyEvent.VK_TAB));
    assertTrue(EditController.inhibitedWhenLocked((int) 'A'));
  }
}
