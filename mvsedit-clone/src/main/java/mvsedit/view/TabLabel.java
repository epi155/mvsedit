package mvsedit.view;

/**
 * Etichetta di un tab: nome del file troncato, oppure {@code noname} per un
 * buffer senza file. Puro e headless-testabile.
 *
 * <p>Regola (decisa con l'utente): al massimo 20 caratteri. Oltre si mostra
 * {@code left(nome, 10) + "…" + right(nome, 9)} con il carattere di ellissi
 * U+2026, cosi' il tab resta esattamente 20 caratteri. Il taglio e' per
 * <b>code point</b>, non per {@code char}: un'emoji fuori dal BMP (una
 * coppia di surrogati) non viene mai spezzata e conta come un carattere.
 *
 * <p>Il tooltip del tab e' il path completo, che vive fuori da questa classe:
 * qui c'e' solo il testo visibile.
 */
public final class TabLabel {
  private TabLabel() {}

  /** Caratteri massimi dell'etichetta. */
  public static final int MAX_CHARS = 20;

  /** Etichetta di un tab senza file (terminale nuovo). */
  public static final String NONAME = "noname";

  /** Carattere di ellissi usato dal troncamento (U+2026). */
  public static final char ELLIPSIS = '\u2026';

  /**
   * Nome del dataset cosi' com'e' (non troncato), {@code noname} quando manca.
   * Serve a chi ha spazio per il nome intero, ad esempio il titolo della
   * finestra ({@link WindowTitle}).
   */
  public static String fullName(String datasetName) {
    if (datasetName == null || datasetName.trim().isEmpty()
        || "UNNAMED".equals(datasetName)) return NONAME;
    return datasetName;
  }

  /**
   * Etichetta per un nome di file: {@code noname} quando il nome e' assente o
   * fatto solo di spazi, altrimenti il nome troncato a {@link #MAX_CHARS}.
   */
  public static String of(String fileName) {
    if (fileName == null || fileName.trim().isEmpty() || "UNNAMED".equals(fileName))
      return NONAME;
    return shorten(fileName, MAX_CHARS);
  }

  /** Come {@link #of}, ma su un nome gia' sicuramente presente. */
  public static String shorten(String name) {
    return shorten(name, MAX_CHARS);
  }

  /**
   * Tronca {@code name} a {@code max} code point: se ci sta lo restituisce
   * intatto, altrimenti {@code left(max / 2) + "…" + right(max - 1 - max / 2)}.
   * Con {@code max = 20} sono 10 caratteri, l'ellissi e gli ultimi 9.
   */
  public static String shorten(String name, int max) {
    if (name == null || max <= 0) return "";
    int[] cps = name.codePoints().toArray();
    if (cps.length <= max) return name;
    if (max == 1) return String.valueOf(ELLIPSIS);
    int left = max / 2;
    int right = max - 1 - left;
    StringBuilder b = new StringBuilder(max);
    for (int i = 0; i < left; i++) b.appendCodePoint(cps[i]);
    b.append(ELLIPSIS);
    for (int i = cps.length - right; i < cps.length; i++) b.appendCodePoint(cps[i]);
    return b.toString();
  }
}
