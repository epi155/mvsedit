package mvsedit.edit;

/**
 * La selezione di flusso dei text editor: un intervallo ordinato dall'ancora
 * al cursore, non un rettangolo. La prima riga va dalla colonna dell'estremo
 * iniziale alla fine del testo, le righe intermedie sono intere, l'ultima va
 * dall'inizio del testo alla colonna dell'estremo finale; il verso è
 * indifferente (anche all'indietro).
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

  public static FlowMark of(int anchorRow, int anchorCol, int caretRow, int caretCol) {
    return new FlowMark(anchorRow, anchorCol, caretRow, caretCol, false);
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
   * Lo stesso intervallo (stessi estremi e ancora) come rettangolo, per il
   * passaggio Text -> Block in {@code Settings > Selection}.
   */
  public RectMark asBlock() {
    return RectMark.withTrim(anchorRow, anchorCol, caretRow, caretCol, trimTrailing);
  }

  /**
   * Tutto il file come flusso: dall'inizio alla riga/colonna indicata. Con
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

  @Override public boolean caretAt(int row, int col) {
    return caretRow == row && caretCol == Math.max(0, col);
  }

  @Override public int firstRow() { return Math.min(anchorRow, caretRow); }

  @Override public int lastRow() { return Math.max(anchorRow, caretRow); }

  @Override public int[] bounds() {
    return new int[] { firstRow(), Math.min(anchorCol, caretCol),
        lastRow(), Math.max(anchorCol, caretCol) };
  }

  @Override public int[] normalized() { return bounds(); }

  @Override public boolean isBlock() { return false; }

  /** True when copy/cut (and the delete) drop the trailing blanks (Ctrl+A). */
  public boolean trimsTrailing() { return trimTrailing; }

  @Override public boolean isSingleCell() {
    return anchorRow == caretRow && anchorCol == caretCol;
  }

  /** Inizio e fine ordinati: {startRow, startCol, endRow, endCol}. */
  private int[] ordered() {
    boolean forward = anchorRow < caretRow
        || (anchorRow == caretRow && anchorCol <= caretCol);
    return forward
        ? new int[] { anchorRow, anchorCol, caretRow, caretCol }
        : new int[] { caretRow, caretCol, anchorRow, anchorCol };
  }

  @Override public int[] span(int row, String text) {
    if (row < firstRow() || row > lastRow()) return null;
    String t = text == null ? "" : text;
    int len = t.length();
    if (len == 0) return null;
    int[] o = ordered();
    int from = row == o[0] ? o[1] : 0;
    int to = row == o[2] ? o[3] : len - 1;
    if (trimTrailing) to = Math.min(to, RectBlock.trimmedLength(t) - 1);
    if (from >= len) return null; // the selection starts past this row's text
    to = Math.min(to, len - 1);
    return from > to ? null : new int[] { from, to };
  }
}
