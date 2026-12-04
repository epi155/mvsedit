package mvsedit.control;

import mvsedit.i18n.Messages;

import java.util.Locale;

/**
 * Avviso di un file gia' aperto in modifica in un'<b>altra finestra</b>
 * dell'applicazione (JVM separata): non e' possibile portare davanti l'altra
 * finestra, quindi si puo' solo proseguire consapevolmente o annullare. Il
 * testo e' nel bundle {@code mvsedit}; la classe e' headless-testabile.
 */
public final class OpenElsewhere {
  private OpenElsewhere() {}

  /** Titolo del popup (localizzato). */
  public static String title() { return title(Locale.getDefault()); }

  /** Titolo del popup per una locale esplicita (test). */
  public static String title(Locale locale) {
    return Messages.get("file.openElsewhere.title", locale);
  }

  /** Messaggio con il nome del file (localizzato). */
  public static String message(String name) { return message(name, Locale.getDefault()); }

  /** Messaggio per una locale esplicita (test). */
  public static String message(String name, Locale locale) {
    String n = name == null || name.trim().isEmpty() ? "noname" : name;
    return Messages.format("file.openElsewhere.message", locale, n);
  }

  /** Etichette dei due bottoni, nell'ordine: prosegui, annulla. */
  public static String[] labels() { return labels(Locale.getDefault()); }

  /** Etichette per una locale esplicita (test). */
  public static String[] labels(Locale locale) {
    return new String[] {
        Messages.get("file.openElsewhere.open", locale),
        Messages.get("file.openElsewhere.cancel", locale)
    };
  }

  /** Indice del bottone "prosegui" (0); qualsiasi altro valore annulla. */
  public static boolean proceed(int index) {
    return index == 0;
  }
}
