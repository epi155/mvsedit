package mvsedit.view;

/**
 * Whether the 3270 block cursor is painted.
 *
 * <p>Only one cursor is shown at a time: the focused component paints it. When
 * the whole window loses the focus (another application, a dialog, the
 * desktop) the cursor of the component that had the focus is <b>frozen</b>
 * instead of disappearing, so the screen keeps showing where the terminal
 * cursor is. Focus moving between components of the same window still hides
 * the cursor of the component that lost it.
 *
 * <p>Pure and headless-testable.
 */
public final class CursorVisibility {
  private CursorVisibility() {}

  /**
   * @param hasFocus the component is the focus owner
   * @param windowActive the window that owns the component is focused
   * @param lastFocus the component was the last one with the focus
   * @return {@code true} when the component must paint its cursor
   */
  public static boolean show(boolean hasFocus, boolean windowActive, boolean lastFocus) {
    return hasFocus || (!windowActive && lastFocus);
  }
}
