package mvsedit.view;

/**
 * Titolo della finestra: {@code nome-file — ISPF/PDF Editor 80x24}, con il nome
 * del dataset del tab attivo (non troncato: il titolo ha spazio, a differenza
 * dell'etichetta del tab), il trattino lungo U+2014 e la geometria 3270 della
 * finestra ({@code CxR}, la stessa del menu Screen). Puro e headless-testabile,
 * come {@link TabLabel}.
 *
 * <p>Senza file ({@code null}, vuoto, {@code UNNAMED}) il nome e'
 * {@link TabLabel#NONAME}, cosi' un terminale nuovo mostra
 * {@code noname — ISPF/PDF Editor 80x24}. Una geometria {@code null} omette il
 * suffisso.
 */
public final class WindowTitle {
  private WindowTitle() {}

  /** Nome dell'applicazione, invariato in ogni lingua. */
  public static final String APP = "ISPF/PDF Editor";

  /** Separatore fra nome del file e nome dell'applicazione (U+2014). */
  public static final String SEPARATOR = " \u2014 ";

  /** Separatore fra nome dell'applicazione e geometria (un solo spazio). */
  public static final String SIZE_SEPARATOR = " ";

  /** Titolo per il nome del dataset dato (puo' essere null) e la geometria. */
  public static String of(String datasetName, ScreenGeometry geometry) {
    String title = TabLabel.fullName(datasetName) + SEPARATOR + APP;
    return geometry == null ? title : title + SIZE_SEPARATOR + geometry.label();
  }
}
