package mvsedit.view;

import mvsedit.i18n.Messages;

import java.util.Locale;

/**
 * Concise help texts: the keyboard reference (F1, HELP and {@code ?}), the
 * prefix line commands and the primary commands of the {@code Command ===>}
 * line (the last two from the Help menu).
 *
 * <p>The text is localized like every other popup: the keys {@code help.*} live
 * in the {@code mvsedit} bundle (English base, Italian translation) and follow
 * the JVM locale. The bodies use {@code \n} inside the bundle value, so the
 * line breaks and the alignment are part of the translation.</p>
 *
 * <p>The keyboard page holds keys only: line commands and primary commands are
 * documented by their own entries, so the same text is not repeated in three
 * places. The primary page also marks the commands that are clone extensions
 * or that deliberately differ from ISPF.</p>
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

  /** Commands typed on the {@code Command ===>} line. */
  public static String primaryTitle() { return Messages.get("help.primary.title"); }
  public static String primaryTitle(Locale locale) { return Messages.get("help.primary.title", locale); }

  public static String primaryBody() { return Messages.get("help.primary.body"); }
  public static String primaryBody(Locale locale) { return Messages.get("help.primary.body", locale); }
}
