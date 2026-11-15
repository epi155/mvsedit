package mvsedit.view;

import java.util.prefs.Preferences;

/** Keyboard mapping: PC (Ctrl keys inert) or HOST (RightCtrl=Enter,
 *  LeftCtrl=Reset when locked). Persisted like the other chrome prefs. */
public enum KbdMode {
  PC, HOST;

  public String label() { return name(); }

  public static KbdMode fromLabel(String s) {
    if (s != null && s.trim().equalsIgnoreCase("HOST")) return HOST;
    return PC;
  }

  private static final String NODE = "mvsedit/clone";
  private static final String KEY = "keymap";

  public static KbdMode load() {
    return load(Preferences.userRoot().node(NODE));
  }

  static KbdMode load(Preferences prefs) {
    try { return fromLabel(prefs.get(KEY, PC.label())); }
    catch (Exception e) { return PC; }
  }

  public static void save(KbdMode m) {
    save(Preferences.userRoot().node(NODE), m);
  }

  static void save(Preferences prefs, KbdMode m) {
    try {
      prefs.put(KEY, (m == null ? PC : m).label());
      prefs.flush(); // cross-process visibility (the file opened in a new window reads it right away)
    } catch (Exception ignored) { /* sandbox: keep default */ }
  }
}
