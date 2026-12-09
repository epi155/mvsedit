package mvsedit.edit;

import mvsedit.model.Buffer;

import java.util.ArrayList;
import java.util.List;

/**
 * Copy/cut per una {@link FlowMark} (selezione di flusso): la prima riga
 * parziale, le righe intermedie intere, l'ultima parziale. Non aggiunge
 * padding: gli spazi oltre il testo non fanno parte della selezione.
 *
 * <p>Il taglio svuota le celle selezionate ma non elimina le righe, come
 * {@link RectBlock}: la struttura del file (e i line command) non cambia.
 * Headless-testabile.
 */
public final class FlowBlock {
  private FlowBlock() {}

  private static String slice(Buffer b, FlowMark m, int r) {
    String t = b.text(r);
    String row = t == null ? "" : t;
    int[] sp = m.span(r, row);
    if (sp == null) return "";
    int from = Math.max(0, mvsedit.view.TextColumns.normalize(row, sp[0]));
    int end = sp[1] + 1;
    if (end > 0 && end < row.length() && Character.isLowSurrogate(row.charAt(end))
        && Character.isHighSurrogate(row.charAt(end - 1))) end++; // never split a pair
    return end <= from ? "" : row.substring(from, end);
  }

  /** Righe selezionate come testo, senza padding formale. */
  public static List<String> copy(Buffer b, FlowMark m) {
    List<String> out = new ArrayList<>();
    if (b == null || m == null || b.size() == 0) return out;
    int r0 = Math.max(0, m.firstRow()), r1 = Math.min(b.size() - 1, m.lastRow());
    for (int r = r0; r <= r1; r++) out.add(slice(b, m, r));
    return out;
  }

  /** Svuota le celle selezionate, riga per riga (le righe restano). */
  public static void cut(Buffer b, FlowMark m) {
    if (b == null || m == null || b.size() == 0) return;
    int r0 = Math.max(0, m.firstRow()), r1 = Math.min(b.size() - 1, m.lastRow());
    boolean any = false;
    for (int r = r0; r <= r1; r++) {
      String t = b.line(r).getText();
      String row = t == null ? "" : t;
      int[] sp = m.span(r, row);
      if (sp == null) continue;
      int from = Math.max(0, mvsedit.view.TextColumns.normalize(row, sp[0]));
      int end = sp[1] + 1;
      if (end > 0 && end < row.length() && Character.isLowSurrogate(row.charAt(end))
          && Character.isHighSurrogate(row.charAt(end - 1))) end++;
      if (end <= from) continue;
      if (!any) { b.snapshot(); any = true; }
      StringBuilder s = new StringBuilder(row.length() < end ? padRight(row, end) : row);
      for (int c = from; c < end; c++) s.setCharAt(c, ' ');
      b.setText(r, s.toString());
    }
    if (any) b.touch();
  }

  private static String padRight(String s, int len) {
    StringBuilder b = new StringBuilder(s);
    while (b.length() < len) b.append(' ');
    return b.toString();
  }

  /**
   * Elimina davvero il testo della selezione di flusso: la coda dell'ultima
   * riga si attacca alla prima, le righe comprese fra la prima e l'ultima
   * riga dipinta spariscono. Le righe fuori dal testo dipinto (span nullo,
   * es. una riga vuota oltre la fine) non si toccano, coerentemente con
   * l'evidenziazione. Su un record fisso un'unione che supererebbe LRECL e'
   * rifiutata senza modificare nulla.
   *
   * @return posizione del cursore (inizio della selezione) o
   *         {@link DeleteResult#nothing()} quando non c'era nulla da togliere
   */
  public static DeleteResult delete(Buffer b, FlowMark m) {
    if (b == null || m == null || b.size() == 0) return DeleteResult.nothing();
    int r0 = Math.max(0, m.firstRow()), r1 = Math.min(b.size() - 1, m.lastRow());
    int first = -1, last = -1, firstFrom = 0, lastTo = 0;
    for (int r = r0; r <= r1; r++) {
      String t = b.text(r);
      String row = t == null ? "" : t;
      int[] sp = m.span(r, row);
      if (sp == null) continue;
      int from = Math.max(0, mvsedit.view.TextColumns.normalize(row, sp[0]));
      int end = RectBlock.exclusiveEnd(row, sp[1]);
      if (end <= from) continue;
      if (first < 0) { first = r; firstFrom = from; }
      last = r;
      lastTo = end;
    }
    if (first < 0) return DeleteResult.nothing();
    // A selection that ends at the START of a row selects the line break
    // before that row: the row itself is not painted (span null) but its text
    // must survive, joined to the first row ("abc"/"ghi", 0,1 -> 1,0 = "aghi").
    int endRow = Math.min(r1, m.lastRow());
    if (endRow > last && m.orderedEndCol() == 0) {
      last = endRow;
      lastTo = 0;
    }
    String firstText = text(b, first);
    if (first == last) {
      String merged = firstText.substring(0, firstFrom) + firstText.substring(lastTo);
      if (m.trimsTrailing()) merged = trimTrailing(merged);
      b.snapshot();
      b.setText(first, merged);
      b.touch();
      return DeleteResult.done(first, firstFrom);
    }
    String lastText = text(b, last);
    String merged = firstText.substring(0, firstFrom) + lastText.substring(lastTo);
    if (m.trimsTrailing()) merged = trimTrailing(merged);
    if (!b.fitsRecord(merged))
      return DeleteResult.refused("DELETE would exceed FIXED record of " + b.getLrecl() + " bytes");
    b.snapshot();
    b.setText(first, merged);
    b.removeRows(first + 1, last - first);
    b.touch();
    return DeleteResult.done(first, firstFrom);
  }

  /** Ctrl+A: trailing blanks are not "written text", so the delete drops them. */
  private static String trimTrailing(String s) {
    return s.substring(0, RectBlock.trimmedLength(s));
  }

  private static String text(Buffer b, int row) {
    String t = b.text(row);
    return t == null ? "" : t;
  }

  /**
   * Byte UTF-8 del testo copiato (una newline per riga), interrotto appena
   * supera {@link RectBlock#MAX_SELECTION_BYTES}.
   */
  public static long selectionBytes(Buffer b, FlowMark m) {
    if (b == null || m == null || b.size() == 0) return 0;
    int r0 = Math.max(0, m.firstRow()), r1 = Math.min(b.size() - 1, m.lastRow());
    long total = 0;
    for (int r = r0; r <= r1; r++) {
      total += slice(b, m, r).getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 1;
      if (total > RectBlock.MAX_SELECTION_BYTES) return total;
    }
    return total;
  }

  /**
   * Tutto il file come flusso, con gli spazi in coda esclusi (Ctrl+A in
   * modalità Text). Restituisce null se supera il limite di selezione.
   */
  public static FlowMark selectAll(Buffer b) {
    if (b == null || b.size() == 0) return null;
    int last = b.size() - 1;
    long bytes = 0;
    int longest = 0;
    for (int r = 0; r <= last; r++) {
      String t = b.text(r);
      String row = t == null ? "" : t;
      int len = RectBlock.trimmedLength(row);
      longest = Math.max(longest, len);
      bytes += row.substring(0, len)
          .getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 1;
      if (bytes > RectBlock.MAX_SELECTION_BYTES) return null;
    }
    return FlowMark.all(last, longest, true);
  }
}
