package mvsedit.control;

/**
 * Limite per TREE/JTREE/STRUCT: l'albero PERFORM e il layout STRUCT caricano
 * tutto il programma/copybook in memoria (una {@code String} per riga) e lo
 * analizzano. Su un file enorme — aperto in VIEW, oppure in EDIT su disco
 * proprio perche' non ci sta — sarebbe un secondo OutOfMemory. Regola: rifiuto
 * sopra 200.000 righe e, quando il testo non e' gia' in memoria (VIEW o EDIT su
 * disco), quando la dimensione stimata ({@code righe × LRECL}) supera 256 MB.
 *
 * <p>Puro e headless-testabile.
 */
public final class TreeLimit {
  /** Righe massime accettate da TREE/JTREE/STRUCT. */
  public static final int MAX_LINES = 200_000;
  /** Byte stimati massimi per l'analisi quando il testo va materializzato. */
  public static final long MAX_BYTES = 256L * 1024 * 1024;

  private TreeLimit() {}

  /**
   * @param notInMemory true per VIEW e EDIT su disco, dove le righe vanno
   *                    lette (e tenute in memoria) solo per l'albero
   * @return null quando l'albero puo' essere costruito, altrimenti il messaggio
   *         di rifiuto (inglese, come i messaggi di stato)
   */
  public static String refusal(String verb, boolean notInMemory, int lines, int lrecl) {
    String v = verb == null || verb.isEmpty() ? "TREE" : verb;
    if (lines > MAX_LINES) {
      return v + " refused: " + lines + " lines, limit " + MAX_LINES;
    }
    if (notInMemory) {
      long est = (long) Math.max(0, lines) * Math.max(1, lrecl);
      if (est > MAX_BYTES) {
        return v + " refused: file too large for the tree (" + (est / (1024 * 1024)) + " MB estimated)";
      }
    }
    return null;
  }
}
