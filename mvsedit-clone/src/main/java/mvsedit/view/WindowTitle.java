package mvsedit.view;

/**
 * Titolo della finestra: {@code nome-file — ISPF/PDF Editor}, con il nome del
 * dataset del tab attivo (non troncato: il titolo ha spazio, a differenza
 * dell'etichetta del tab) e il trattino lungo U+2014. Puro e
 * headless-testabile, come {@link TabLabel}.
 *
 * <p>Senza file ({@code null}, vuoto, {@code UNNAMED}) il nome e'
 * {@link TabLabel#NONAME}, cosi' un terminale nuovo mostra
 * {@code noname — ISPF/PDF Editor}.
 */
public final class WindowTitle {
  private WindowTitle() {}

  /** Nome dell'applicazione, invariato in ogni lingua. */
  public static final String APP = "ISPF/PDF Editor";

  /** Separatore fra nome del file e nome dell'applicazione (U+2014). */
  public static final String SEPARATOR = " \u2014 ";

  /** Titolo per il nome del dataset dato (puo' essere null). */
  public static String of(String datasetName) {
    return TabLabel.fullName(datasetName) + SEPARATOR + APP;
  }
}
