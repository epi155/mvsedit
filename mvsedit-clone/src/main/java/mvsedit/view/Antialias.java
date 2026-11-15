package mvsedit.view;

import java.awt.RenderingHints;
import java.util.prefs.Preferences;

/** Text antialiasing choice (Settings &gt; Antialias): Off / HRGB / GASP.
 *  Applied live to the grid (Graphics hint) and to the Swing chrome
 *  (KEY_TEXT_ANTIALIASING client property). Persisted like the other chrome prefs. */
public enum Antialias {
  OFF("Off", RenderingHints.VALUE_TEXT_ANTIALIAS_OFF),
  HRGB("HRGB", RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB),
  GASP("GASP", RenderingHints.VALUE_TEXT_ANTIALIAS_GASP);

  private final String label;
  private final Object hint;

  Antialias(String label, Object hint) {
    this.label = label;
    this.hint = hint;
  }

  public String label() { return label; }

  /** RenderingHints value for KEY_TEXT_ANTIALIASING (grid + client property). */
  public Object hint() { return hint; }

  /** Accepts the menu label ("Off"/"HRGB"/"GASP") or the enum name; default HRGB. */
  public static Antialias fromLabel(String s) {
    if (s != null) {
      String t = s.trim();
      for (Antialias a : values()) {
        if (t.equalsIgnoreCase(a.label) || t.equalsIgnoreCase(a.name())) return a;
      }
    }
    return HRGB;
  }

  private static final String NODE = "mvsedit/clone";
  private static final String KEY = "antialias";

  public static Antialias load() {
    return load(Preferences.userRoot().node(NODE));
  }

  static Antialias load(Preferences prefs) {
    try { return fromLabel(prefs.get(KEY, HRGB.label())); }
    catch (Exception e) { return HRGB; }
  }

  public static void save(Antialias a) {
    save(Preferences.userRoot().node(NODE), a);
  }

  static void save(Preferences prefs, Antialias a) {
    try {
      prefs.put(KEY, (a == null ? HRGB : a).label());
      prefs.flush(); // cross-process visibility (the file opened in a new window reads it right away)
    } catch (Exception ignored) { /* sandbox: keep default */ }
  }
}
