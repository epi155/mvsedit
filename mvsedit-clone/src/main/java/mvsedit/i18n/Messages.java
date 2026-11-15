package mvsedit.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Testi localizzati delle finestre di popup (non dei menu e della status bar,
 * che restano in inglese).
 *
 * <p>La lingua segue la locale della JVM: {@code ResourceBundle.getBundle}
 * cerca prima {@code mvsedit_<lingua>} e ripiega sul bundle di base
 * {@code mvsedit.properties}, che contiene l'inglese. Aggiungere una lingua
 * significa aggiungere un {@code mvsedit_xx.properties} con le stesse chiavi.
 *
 * <p>I messaggi con parametri usano {@link MessageFormat}: nelle traduzioni un
 * apostrofo letterale va raddoppiato ({@code ''}).
 */
public final class Messages {
  /** Nome del bundle sul classpath (senza suffisso di lingua). */
  public static final String BUNDLE = "mvsedit";

  /**
   * Niente ripiego sulla locale di default quando se ne chiede una esplicita:
   * {@code Locale.ENGLISH} deve dare il bundle di base anche su una JVM
   * italiana (altrimenti {@code getBundle} userebbe {@code mvsedit_it}).
   */
  private static final ResourceBundle.Control CONTROL =
      ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

  private Messages() {}

  /** Il testo per la locale corrente della JVM. */
  public static String get(String key) {
    return get(key, Locale.getDefault());
  }

  /** Il bundle per una locale, senza ripiego sulla locale di default. */
  static ResourceBundle bundle(Locale locale) {
    return ResourceBundle.getBundle(BUNDLE, locale == null ? Locale.getDefault() : locale, CONTROL);
  }

  /** Il testo per una locale esplicita (utile nei test e nelle anteprime). */
  public static String get(String key, Locale locale) {
    if (key == null) return "";
    try {
      return bundle(locale).getString(key);
    } catch (MissingResourceException e) {
      // chiave assente: meglio mostrare la chiave che far fallire il popup
      return key;
    }
  }

  /** Il testo con i parametri {@code {0}}, {@code {1}}, ... formattati. */
  public static String format(String key, Object... args) {
    return format(key, Locale.getDefault(), args);
  }

  /** Il testo con i parametri, per una locale esplicita. */
  public static String format(String key, Locale locale, Object... args) {
    return MessageFormat.format(get(key, locale), args);
  }
}
