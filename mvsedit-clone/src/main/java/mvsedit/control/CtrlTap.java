package mvsedit.control;

import java.awt.event.KeyEvent;

/**
 * Pure RightCtrl-tap / LeftCtrl-reset disambiguation for the HOST keymap.
 * RightCtrl fires Enter on PRESS (combos there need two hands anyway);
 * auto-repeat is suppressed (one shot per physical press). LeftCtrl never
 * fires on its own: Reset only when the terminal is locked (combos are dead
 * then), otherwise the press is not consumed and LeftCtrl works as a plain
 * modifier for the composite events (Ctrl+C/X/V/Z, Ctrl+Home/End,
 * Ctrl+Left/Right, Shift+Ctrl+Left/Right...). Headless-testable.
 */
public final class CtrlTap {
  public enum Side { LEFT, RIGHT }
  public enum Out { NONE, RESET_NOW, ENTER_NOW }

  private boolean rightDown = false;

  /** Key location to side; UNKNOWN/STANDARD conservatively count as LEFT
   *  (taps stay inert there, combos and locked-Reset keep working). */
  public static Side sideOf(KeyEvent e) {
    return e.getKeyLocation() == KeyEvent.KEY_LOCATION_RIGHT ? Side.RIGHT : Side.LEFT;
  }

  public Out press(Side side, boolean locked) {
    if (side == Side.LEFT) return locked ? Out.RESET_NOW : Out.NONE;
    if (rightDown) return Out.NONE; // held-key auto-repeat
    rightDown = true;
    return Out.ENTER_NOW;
  }

  public Out release(Side side) {
    if (side == Side.RIGHT) rightDown = false;
    return Out.NONE;
  }

  public void reset() { rightDown = false; }
}
