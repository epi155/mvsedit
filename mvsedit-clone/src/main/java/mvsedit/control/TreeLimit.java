package mvsedit.control;

/**
 * Limite per TREE/JTREE: l'albero PERFORM carica tutto il programma in memoria
 * (una {@code String} per riga) e lo analizza. Su un file enorme — tipicamente
 * aperto in VIEW proprio perche' non ci sta — sarebbe un secondo OutOfMemory.
 * Regola: rifiuto sopra 200.000 righe e, in VIEW, quando la dimensione stimata
 * ({@code righe × LRECL}) supera 256 MB.
 *
 * <p>Puro e headless-testabile.
 */
public final class TreeLimit {
  /** Righe massime accettate da TREE/JTREE. */
  public static final int MAX_LINES = 200_000;
  /** Byte stimati massimi ({@code righe × LRECL}) per l'albero in VIEW. */
  public static final long MAX_BYTES = 256L * 1024 * 1024;

  private TreeLimit() {}

  /**
   * @return null quando l'albero puo' essere costruito, altrimenti il messaggio
   *         di rifiuto (inglese, come i messaggi di stato)
   */
  public static String refusal(String verb, boolean view, int lines, int lrecl) {
    String v = verb == null || verb.isEmpty() ? "TREE" : verb;
    if (lines > MAX_LINES) {
      return v + " refused: " + lines + " lines, limit " + MAX_LINES;
    }
    if (view) {
      long est = (long) Math.max(0, lines) * Math.max(1, lrecl);
      if (est > MAX_BYTES) {
        return v + " refused: file too large for the tree (" + (est / (1024 * 1024)) + " MB estimated)";
      }
    }
    return null;
  }
}
