package mvsedit.view;

import java.awt.Rectangle;
import java.util.prefs.Preferences;

/**
 * Multi-monitor window placement, headless-testable.
 * Screens are described by parallel id/bounds arrays (no live AWT objects).
 */
public final class WindowPlace {
  private WindowPlace() {}

  /** Saved placement: frame location plus the screen it was on. */
  public static final class Saved {
    public final int x, y;
    public final String screenId;
    public Saved(int x, int y, String screenId) {
      this.x = x; this.y = y;
      this.screenId = screenId == null ? "" : screenId;
    }
  }

  private static final String NODE = "mvsedit/clone";

  public static Saved loadWin() {
    return loadWin(Preferences.userRoot().node(NODE));
  }

  static Saved loadWin(java.util.prefs.Preferences prefs) {
    try {
      return new Saved(prefs.getInt("win.x", Integer.MIN_VALUE),
          prefs.getInt("win.y", Integer.MIN_VALUE), prefs.get("screen.id", ""));
    } catch (Exception e) { return new Saved(Integer.MIN_VALUE, Integer.MIN_VALUE, ""); }
  }

  public static void saveWin(int x, int y, String screenId) {
    saveWin(Preferences.userRoot().node(NODE), x, y, screenId);
  }

  static void saveWin(java.util.prefs.Preferences prefs, int x, int y, String screenId) {
    try {
      prefs.putInt("win.x", x);
      prefs.putInt("win.y", y);
      prefs.put("screen.id", screenId == null ? "" : screenId);
    } catch (Exception ignored) { /* sandbox: keep default */ }
  }

  /**
   * Pick where to put a window of size (w,h).
   * @return top-left point: saved spot when its screen still exists (clamped
   * inside it), else the saved spot when it falls on any current screen, else
   * centered on the first screen. Never null.
   */
  public static java.awt.Point placeFor(String[] ids, Rectangle[] bounds, Saved saved, int w, int h) {
    if (bounds == null || bounds.length == 0 || ids == null)
      return new java.awt.Point(0, 0);
    int n = Math.min(ids.length, bounds.length);
    for (int i = 0; i < n; i++) {
      if (!saved.screenId.isEmpty() && saved.screenId.equals(ids[i]))
        return clamp(bounds[i], saved.x, saved.y, w, h);
    }
    for (Rectangle b : bounds) {
      if (b != null && b.contains(saved.x, saved.y))
        return new java.awt.Point(saved.x, saved.y);
    }
    Rectangle first = bounds[0] != null ? bounds[0] : new Rectangle(0, 0, 800, 600);
    return new java.awt.Point(
        first.x + Math.max(0, (first.width - w) / 2),
        first.y + Math.max(0, (first.height - h) / 2));
  }

  private static java.awt.Point clamp(Rectangle b, int x, int y, int w, int h) {
    int nx = Math.min(Math.max(b.x, x), Math.max(b.x, b.x + Math.max(0, b.width - w)));
    int ny = Math.min(Math.max(b.y, y), Math.max(b.y, b.y + Math.max(0, b.height - h)));
    return new java.awt.Point(nx, ny);
  }

  /** Center a rectangle of size (w,h) inside bounds (pure, for popups). */
  public static java.awt.Point centerIn(Rectangle b, int w, int h) {
    if (b == null) b = new Rectangle(0, 0, 800, 600);
    return new java.awt.Point(
        b.x + Math.max(0, (b.width - w) / 2),
        b.y + Math.max(0, (b.height - h) / 2));
  }

  /**
   * Screen on which a popup must be centred: the saved one when that screen
   * still exists, else the screen holding the saved point, else the first one.
   * Used when the popup has no owner window to centre on (open from the
   * command line: the frame does not exist yet).
   */
  public static Rectangle screenFor(String[] ids, Rectangle[] bounds, Saved saved) {
    final Rectangle none = new Rectangle(0, 0, 800, 600);
    if (bounds == null || bounds.length == 0) return none;
    Saved s = saved != null ? saved : new Saved(Integer.MIN_VALUE, Integer.MIN_VALUE, "");
    int n = Math.min(ids == null ? 0 : ids.length, bounds.length);
    for (int i = 0; i < n; i++) {
      if (!s.screenId.isEmpty() && s.screenId.equals(ids[i]) && bounds[i] != null)
        return bounds[i];
    }
    for (Rectangle b : bounds) {
      if (b != null && b.contains(s.x, s.y)) return b;
    }
    return bounds[0] != null ? bounds[0] : none;
  }
}
