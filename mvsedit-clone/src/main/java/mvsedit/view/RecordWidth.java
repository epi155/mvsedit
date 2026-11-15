package mvsedit.view;

/**
 * Testi della <b>larghezza record</b> nella status bar bassa (puri e
 * headless-testabili, cosi' la formattazione non vive dentro il JFrame).
 *
 * <p>In una sessione normale la larghezza e' un valore del profilo, ricalcolato
 * dal contenuto e modificabile (doppio click): si mostra {@code LRECL nnn}. In
 * una VIEW a record fissi ({@code --lrecl}) e' un attributo del file, fissato
 * all'apertura: si mostra {@code FIXED nnn} e non si tocca.
 */
public final class RecordWidth {
  private RecordWidth() {}

  /** Cifre massime del campo di input (fino a {@link Integer#MAX_VALUE}). */
  public static final int MAX_DIGITS = 10;

  /** "LRECL 80" oppure "FIXED 250" (al posto della parola LRECL). */
  public static String label(int lrecl, boolean fixed) {
    return (fixed ? "FIXED " : "LRECL ") + Math.max(0, lrecl);
  }

  /**
   * Il valore digitato nel popup: la larghezza record come intero positivo.
   * La larghezza e' un {@code int} e non ha un limite piu' stretto: valgono
   * {@code 1..Integer.MAX_VALUE}, quindi 10 cifre bastano al campo.
   *
   * @return il valore, oppure -1 quando il testo non e' un intero positivo
   *         (vuoto, zero, troppe cifre, oltre {@link Integer#MAX_VALUE})
   */
  public static int parse(String text) {
    if (text == null) return -1;
    String t = text.trim();
    if (t.isEmpty() || t.length() > MAX_DIGITS) return -1;
    for (int i = 0; i < t.length(); i++) {
      char c = t.charAt(i);
      if (c < '0' || c > '9') return -1;
    }
    try {
      int n = Integer.parseInt(t);
      return n >= 1 ? n : -1;
    } catch (NumberFormatException e) {
      return -1; // oltre Integer.MAX_VALUE
    }
  }

  /**
   * Tooltip del campo nella status bar (in inglese, come la status bar).
   */
  public static String tooltip(boolean fixed) {
    return fixed
        ? "FIXED: record length set by the file (--lrecl), cannot be changed"
        : "LRECL: maximum characters per line (double click to change)";
  }

  /** Messaggio del doppio click quando la lunghezza e' fissa (status bar: inglese). */
  public static String fixedMessage(int lrecl) {
    return "FIXED: record of " + Math.max(0, lrecl)
        + " bytes (--lrecl), the length cannot be changed here";
  }
}
