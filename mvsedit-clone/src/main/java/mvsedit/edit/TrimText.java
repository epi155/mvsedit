package mvsedit.edit;

/**
 * Helper puri del comando {@code TRIM}: il testo logico di una riga senza i
 * blank ({@code 0x20}) in coda.
 *
 * <p>Solo lo spazio e' un blank: tab e altri whitespace non esistono nel
 * modello (nessun carattere di tab logico) e non vengono toccati. Il padding
 * formale ({@code NULLS ON}) non fa parte del testo, quindi non entra mai nel
 * calcolo. Headless-testabile.
 */
public final class TrimText {
  private TrimText() {}

  /** Lunghezza del testo senza i blank finali (0 per una riga di soli blank). */
  public static int trailingLength(String text) {
    if (text == null || text.isEmpty()) return 0;
    int n = text.length();
    while (n > 0 && text.charAt(n - 1) == ' ') n--;
    return n;
  }

  /** True quando la riga ha almeno un blank in coda da rimuovere. */
  public static boolean hasTrailingBlanks(String text) {
    return text != null && trailingLength(text) != text.length();
  }

  /** La riga senza i blank finali (la stessa stringa quando non ce ne sono). */
  public static String trim(String text) {
    if (text == null) return "";
    int n = trailingLength(text);
    return n == text.length() ? text : text.substring(0, n);
  }

  /**
   * Stima della pre-immagine undo di una riga cambiata: come il conto di
   * {@code Buffer.UndoFrame} (48 byte di overhead + testo UTF-16). Serve alla
   * soglia oltre la quale TRIM scarta la storia undo invece di conservarla.
   */
  public static long undoBytes(int textLength) {
    return 48L + 2L * Math.max(0, textLength);
  }
}
