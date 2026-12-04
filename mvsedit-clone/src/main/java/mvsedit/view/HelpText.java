package mvsedit.view;

import mvsedit.AppVersion;
import mvsedit.i18n.Messages;

import java.util.Locale;

/**
 * Concise help texts: the keyboard reference (F1, HELP and {@code ?}), the
 * prefix line commands, the primary commands of the {@code Command ===>}
 * line in two pages (ISPF commands and clone extensions, both from the Help
 * menu), and the About page.
 *
 * <p>The text is localized like every other popup: the keys {@code help.*} live
 * in the {@code mvsedit} bundle (English base, Italian translation) and follow
 * the JVM locale. The bodies use {@code \n} inside the bundle value, so the
 * line breaks and the alignment are part of the translation.</p>
 *
 * <p>The keyboard page holds keys only: line commands and primary commands are
 * documented by their own entries, so the same text is not repeated in three
 * places. The primary commands have two entries: the ISPF commands and the
 * clone extensions with the deliberate differences from ISPF. The About page
 * shows the version from the jar manifest ({@link AppVersion}) and the
 * credits.</p>
 */
public final class HelpText {
  private HelpText() {}

  public static String title() { return Messages.get("help.keys.title"); }
  public static String title(Locale locale) { return Messages.get("help.keys.title", locale); }

  public static String body() { return Messages.get("help.keys.body"); }
  public static String body(Locale locale) { return Messages.get("help.keys.body", locale); }

  /** Line commands typed in the six-cell prefix area. */
  public static String prefixTitle() { return Messages.get("help.prefix.title"); }
  public static String prefixTitle(Locale locale) { return Messages.get("help.prefix.title", locale); }

  public static String prefixBody() { return Messages.get("help.prefix.body"); }
  public static String prefixBody(Locale locale) { return Messages.get("help.prefix.body", locale); }

  /** ISPF commands typed on the {@code Command ===>} line. */
  public static String primaryTitle() { return Messages.get("help.primary.title"); }
  public static String primaryTitle(Locale locale) { return Messages.get("help.primary.title", locale); }

  public static String primaryBody() { return Messages.get("help.primary.body"); }
  public static String primaryBody(Locale locale) { return Messages.get("help.primary.body", locale); }

  /** Clone extensions and the primary commands that differ from ISPF. */
  public static String extensionsTitle() { return Messages.get("help.extensions.title"); }
  public static String extensionsTitle(Locale locale) { return Messages.get("help.extensions.title", locale); }

  public static String extensionsBody() { return Messages.get("help.extensions.body"); }
  public static String extensionsBody(Locale locale) { return Messages.get("help.extensions.body", locale); }

  /** About page: purpose, version and credits. */
  public static String aboutTitle() { return Messages.get("help.about.title"); }
  public static String aboutTitle(Locale locale) { return Messages.get("help.about.title", locale); }

  public static String aboutBody() { return aboutBody(Locale.getDefault()); }
  public static String aboutBody(Locale locale) { return aboutBody(locale, AppVersion.value()); }

  /** Testable overload: the version is a parameter, not the running jar. */
  public static String aboutBody(Locale locale, String version) {
    return Messages.format("help.about.body", locale, version);
  }
}
