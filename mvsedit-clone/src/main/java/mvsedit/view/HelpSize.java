package mvsedit.view;

/**
 * Dimensioni del pannello di aiuto, in celle di un font monospaziato.
 *
 * <p>La larghezza segue la pagina (la riga piu' lunga piu' un margine, entro
 * il massimo {@link #COLUMNS}), cosi' una pagina breve come {@code About} non
 * diventa un riquadro larghissimo; l'altezza e' limitata a {@link #MAX_ROWS}
 * righe e le pagine piu' lunghe, come {@code Primary extensions}, scorrono
 * invece di allungare la finestra a tutto schermo. Puro e
 * headless-testabile.
 */
public final class HelpSize {
  /** Colonne massime del pannello: la riga piu' lunga (76) piu' un margine. */
  public static final int COLUMNS = 78;
  /** Righe visibili al massimo: oltre, la pagina scorre. */
  public static final int MAX_ROWS = 28;
  /** Celle di margine a destra della riga piu' lunga. */
  static final int MARGIN = 2;

  private HelpSize() {}

  /** Colonne del pannello per questa pagina: riga piu' lunga + margine, max {@link #COLUMNS}. */
  public static int columns(String body) {
    return Math.max(1, Math.min(COLUMNS, widest(body) + MARGIN));
  }

  /** Numero di righe del corpo (almeno 1, anche per un corpo vuoto). */
  public static int lines(String body) {
    if (body == null || body.isEmpty()) return 1;
    int n = 1;
    for (int i = 0; i < body.length(); i++) if (body.charAt(i) == '\n') n++;
    return n;
  }

  /** Righe visibili: {@link #lines} limitato a {@link #MAX_ROWS}. */
  public static int rows(String body) {
    return Math.min(lines(body), MAX_ROWS);
  }

  /** True quando il corpo non entra e serve la barra di scorrimento. */
  public static boolean scrolls(String body) {
    return lines(body) > MAX_ROWS;
  }

  /** Lunghezza della riga piu' lunga (0 per un corpo vuoto). */
  public static int widest(String body) {
    if (body == null) return 0;
    int max = 0;
    int start = 0;
    for (int i = 0; i <= body.length(); i++) {
      if (i == body.length() || body.charAt(i) == '\n') {
        max = Math.max(max, i - start);
        start = i + 1;
      }
    }
    return max;
  }

  /** True quando ogni riga sta nelle {@link #COLUMNS} colonne massime del pannello. */
  public static boolean fits(String body) {
    return widest(body) <= COLUMNS;
  }
}
