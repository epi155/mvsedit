package mvsedit.scroll;

/**
 * Mouse wheel amount: the wheel scrolls the text by a fixed number of data
 * rows, independently of the {@code Scroll ===>} field (which keeps driving
 * F7/F8, F10/F11 and the {@code UP}/{@code DOWN} commands).
 *
 * <p>Three rows per notch is the desktop convention and stays useful on a
 * 61-row screen; a whole page per notch would be too coarse and a half page is
 * not a gesture users recognise. The sign follows the wheel: a positive
 * rotation (wheel turned down) scrolls down, as F8 does. A pathological
 * rotation is clamped, so a spinning wheel cannot jump across the file.
 *
 * <p>Pure and headless-testable; the Swing/HID details stay in {@code
 * EditPanel} and the buffer mechanics in {@code EditController}.
 */
public final class WheelScroll {
  /** Data rows per notch. */
  public static final int ROWS = 3;
  /** Upper bound of one event (a free-spinning wheel may report a huge rotation). */
  public static final int MAX_ROWS = 60;

  private WheelScroll() {}

  /**
   * Signed number of data rows for this wheel rotation: positive down, negative
   * up, 0 when the event carries no rotation (some touchpads do).
   */
  public static int rows(int rotation) {
    return rows(rotation, ROWS, MAX_ROWS);
  }

  /** Same with explicit step and bound (tests, alternative tunings). */
  public static int rows(int rotation, int step, int maxRows) {
    if (rotation == 0) return 0;
    int s = Math.max(1, step);
    int max = Math.max(s, maxRows);
    long r = (long) rotation * s;
    if (r > max) return max;
    if (r < -max) return -max;
    return (int) r;
  }
}
