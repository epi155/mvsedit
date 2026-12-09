package mvsedit.edit;

/**
 * La selezione di flusso dei text editor: un intervallo ordinato dall'ancora
 * al cursore, non un rettangolo. La prima riga va dalla colonna dell'estremo
 * iniziale alla fine del testo, le righe intermedie sono intere, l'ultima va
 * dall'inizio del testo alla colonna dell'estremo finale; il verso è
 * indifferente (anche all'indietro).
 *
 * <p>Ancora e cursore sono <b>confini</b> di inserimento, come in un text
 * editor: la selezione è {@code [inizio, fine)} nello spazio dei caratteri.
 * Quindi {@code Shift+Right} seleziona un solo carattere e il caret resta
 * sulla cella successiva. {@link #cells} costruisce la stessa selezione da
 * estremi inclusivi (doppio clic, FIND mark). {@link #span} continua a
 * restituire celle incluse, così pittura e appunti non cambiano.
 *
 * <p>Gli spazi oltre la fine del testo non fanno parte della selezione: una
 * selezione di testo finisce dove finisce il testo. L'opzione
 * {@code trimTrailing} (usata da Ctrl+A) toglie anche gli spazi in coda a
 * ogni riga.
 *
 * <p>Immutable e headless-testabile come {@link RectMark}.
 */
public final class FlowMark implements Selection {
  private final int anchorRow, anchorCol, caretRow, caretCol;
  private final boolean trimTrailing;

  private FlowMark(int aR, int aC, int cR, int cC, boolean trimTrailing) {
    this.anchorRow = aR;
    this.anchorCol = Math.max(0, aC);
    this.caretRow = cR;
    this.caretCol = Math.max(0, cC);
    this.trimTrailing = trimTrailing;
  }

  /** Selezione da due confini: il confine del caret non è una cella selezionata. */
  public static FlowMark of(int anchorRow, int anchorCol, int caretRow, int caretCol) {
    return new FlowMark(anchorRow, anchorCol, caretRow, caretCol, false);
  }

  /**
   * Selezione da estremi inclusivi: {@code (r0,c0)..(r1,c1)} sono tutte celle
   * selezionate, in qualunque verso. L'ordine del flusso è per riga, quindi il
   * confine iniziale include la cella iniziale e quello finale la supera.
   */
  public static FlowMark cells(int r0, int c0, int r1, int c1) {
    boolean anchorFirst = r0 < r1 || (r0 == r1 && c0 <= c1);
    int sR = anchorFirst ? r0 : r1, sC = anchorFirst ? c0 : c1;
    int eR = anchorFirst ? r1 : r0, eC = anchorFirst ? c1 : c0;
    return anchorFirst
        ? new FlowMark(sR, sC, eR, eC + 1, false)
        : new FlowMark(eR, eC + 1, sR, sC, false);
  }

  /** Selezione che parte dalla cella (row, col) con il caret sulla stessa. */
  public static FlowMark start(int row, int col) {
    return new FlowMark(row, Math.max(0, col), row, Math.max(0, col), false);
  }

  /** Stesso intervallo/ancora con l'opzione di trim (conversione Block -> Text). */
  static FlowMark withTrim(int aR, int aC, int cR, int cC, boolean trimTrailing) {
    return new FlowMark(aR, aC, cR, cC, trimTrailing);
  }

  /**
   * Tutto il file come flusso: dall'inizio alla riga e al confine indicati
   * (l'ultima colonna è esclusa, come {@link RectMark#all}). Con
   * {@code trimTrailing} (Ctrl+A) ogni riga si ferma al suo ultimo carattere
   * scritto invece di includere gli spazi in coda.
   */
  public static FlowMark all(int lastRow, int lastCol, boolean trimTrailing) {
    return new FlowMark(0, 0, Math.max(0, lastRow), Math.max(0, lastCol), trimTrailing);
  }

  @Override public FlowMark withCaret(int row, int col) {
    // estendere a mano torna a una selezione di flusso normale
    return new FlowMark(anchorRow, anchorCol, row, Math.max(0, col), false);
  }

  /**
   * Lo stesso intervallo (stessi confini e stessa ancora) come rettangolo, per
   * il passaggio Text -> Block in {@code Settings > Selection}. Anche il
   * {@code trimTrailing} di Ctrl+A sopravvive alla conversione.
   */
  public RectMark asBlock() {
    return RectMark.withTrim(anchorRow, anchorCol, caretRow, caretCol, trimTrailing);
  }

  @Override public boolean caretAt(int row, int col) {
    return caretRow == row && caretCol == Math.max(0, col);
  }

  @Override public boolean isEmpty() {
    return anchorRow == caretRow && anchorCol == caretCol;
  }

  @Override public int firstRow() { return Math.min(anchorRow, caretRow); }

  @Override public int lastRow() { return Math.max(anchorRow, caretRow); }

  /** Estremi inclusivi: l'ultima colonna è il confine finale meno uno. */
  @Override public int[] bounds() {
    int[] o = ordered();
    return new int[] { o[0], o[1], o[2], Math.max(o[1], o[3] - 1) };
  }

  @Override public int[] normalized() { return bounds(); }

  @Override public boolean isBlock() { return false; }

  /** True when copy/cut (and the delete) drop the trailing blanks (Ctrl+A). */
  public boolean trimsTrailing() { return trimTrailing; }

  @Override public boolean isSingleCell() {
    if (isEmpty()) return true;
    int[] b = bounds();
    return b[0] == b[2] && b[1] == b[3];
  }

  /** Inizio e fine ordinati: {startRow, startCol, endRow, endCol} (confini). */
  private int[] ordered() {
    boolean forward = anchorRow < caretRow
        || (anchorRow == caretRow && anchorCol <= caretCol);
    return forward
        ? new int[] { anchorRow, anchorCol, caretRow, caretCol }
        : new int[] { caretRow, caretCol, anchorRow, anchorCol };
  }

  /** Colonna del confine finale ordinato (per il taglio vero di {@link FlowBlock}). */
  int orderedEndCol() { return ordered()[3]; }

  @Override public int[] span(int row, String text) {
    if (isEmpty()) return null;
    if (row < firstRow() || row > lastRow()) return null;
    String t = text == null ? "" : text;
    int len = t.length();
    if (len == 0) return null;
    int[] o = ordered();
    int from = row == o[0] ? o[1] : 0;
    int to = (row == o[2] ? o[3] : len) - 1; // the caret boundary is excluded
    if (trimTrailing) to = Math.min(to, RectBlock.trimmedLength(t) - 1);
    if (from >= len) return null; // the selection starts past this row's text
    to = Math.min(to, len - 1);
    return from > to ? null : new int[] { from, to };
  }
}
