package mvsedit.highlight;

import java.util.prefs.Preferences;

/** Persisted language override (AUTO = detect per file). Also rewritten on exit. */
public final class LanguagePref {
  private LanguagePref() {}

  private static final String NODE = "mvsedit/clone";
  private static final String KEY = "lang";

  public static Language load() {
    return load(Preferences.userRoot().node(NODE));
  }

  static Language load(Preferences prefs) {
    try { return Language.fromLabel(prefs.get(KEY, Language.AUTO.label())); }
    catch (Exception e) { return Language.AUTO; }
  }

  public static void save(Language lang) {
    save(Preferences.userRoot().node(NODE), lang);
  }

  static void save(Preferences prefs, Language lang) {
    try { prefs.put(KEY, (lang == null ? Language.AUTO : lang).label()); }
    catch (Exception ignored) { /* sandbox: keep default */ }
  }
}
