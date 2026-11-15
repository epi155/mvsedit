package mvsedit.model;

import java.util.prefs.Preferences;

/** Persisted scroll amount (PAGE/CSR/HALF/DATA/MAX/n). Also rewritten on exit. */
public final class ScrollPref {
  private ScrollPref() {}

  private static final String NODE = "mvsedit/clone";
  private static final String KEY = "scroll";
  /** Default when nothing has been stored yet (ISPF starts on PAGE). */
  private static final String DEFAULT = "PAGE";

  public static String load() {
    return load(Preferences.userRoot().node(NODE));
  }

  static String load(Preferences prefs) {
    try {
      String s = prefs.get(KEY, DEFAULT);
      return s == null || s.isBlank() ? DEFAULT : s.trim();
    } catch (Exception e) { return DEFAULT; }
  }

  public static void save(String scroll) {
    save(Preferences.userRoot().node(NODE), scroll);
  }

  static void save(Preferences prefs, String scroll) {
    try { prefs.put(KEY, scroll == null || scroll.isBlank() ? DEFAULT : scroll.trim()); }
    catch (Exception ignored) { /* sandbox: keep default */ }
  }
}
