package mvsedit.edit;

/**
 * Un carattere digitato su una cella dati, applicato al testo della riga.
 *
 * <p>La larghezza record (LRECL) e' un limite di scrittura: se il carattere
 * farebbe crescere la riga oltre il record, la scrittura e' rifiutata
 * ({@link #type} restituisce {@code null}) e il chiamante blocca la tastiera,
 * cosi' nessun testo viene perso in silenzio. Una riga gia' piu' lunga del
 * record (per esempio dopo aver ridotto LRECL) resta modificabile in place:
 * solo una crescita ulteriore viene rifiutata.
 *
 * <p>Classe pura e testabile headless: nessun accesso a Swing o al Buffer.
 */
public final class GridTyping {
  private GridTyping() {}

  /**
   * Applica un carattere alla colonna {@code col} del testo.
   *
   * @param text   testo corrente della riga ({@code null} = vuota)
   * @param col    colonna in caratteri (0-based; i valori negativi valgono 0)
   * @param ch     carattere digitato
   * @param insert true = insert mode, false = overwrite
   * @param lrecl  larghezza del record
   * @return il nuovo testo, oppure {@code null} quando la scrittura supererebbe
   *         LRECL (la tastiera va bloccata e il testo lasciato com'era)
   */
  public static String type(String text, int col, char ch, boolean insert, int lrecl) {
    String src = text == null ? "" : text;
    int at = Math.max(0, col);
    StringBuilder sb = new StringBuilder(src);
    if (insert) {
      // insert at the caret: only the blanks BEFORE it are real padding; the
      // cell under the caret shifts right, so padding up to at + 1 would add
      // a blank that was never typed (and eat the last record cell).
      while (sb.length() < at) sb.append(' ');
      sb.insert(at, ch);
    } else {
      // overwrite replaces the whole code point: a surrogate pair is one cell
      int end = at < sb.length() ? at + Character.charCount(sb.codePointAt(at)) : at + 1;
      while (sb.length() < end) sb.append(' ');
      sb.replace(at, end, String.valueOf(ch));
    }
    if (sb.length() > lrecl && sb.length() > src.length()) return null; // record full
    return sb.toString();
  }
}
