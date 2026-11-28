package mvsedit.edit;

import mvsedit.model.Buffer;
import mvsedit.model.Line;

import java.util.ArrayList;
import java.util.List;

/**
 * Rectangular copy/cut/paste over data cells (mainframe-style overwrite).
 * Copy pads short lines; cut blanks cells (lines never deleted);
 * paste overlays at cursor, padding/extending as needed.
 * Mutations snapshot for undo and mark dirty. Headless-testable.
 */
public final class RectBlock {
  /**
   * Upper bound of a Ctrl+A selection (UTF-8 bytes of the copied text, one
   * newline per row). Matches {@code ClipStore.MAX_BYTES}: a selection that
   * cannot fit a cut/paste buffer is refused before it is built, instead of
   * materializing hundreds of megabytes and failing later.
   */
  public static final long MAX_SELECTION_BYTES = 8L * 1024 * 1024;

  private RectBlock() {}

  private static String pad(String s, int len) {
    StringBuilder b = new StringBuilder(s == null ? "" : s);
    while (b.length() < len) b.append(' ');
    return b.toString();
  }

  /** Length of the row without its trailing spaces. */
  public static int trimmedLength(String row) {
    if (row == null) return 0;
    int n = row.length();
    while (n > 0 && row.charAt(n - 1) == ' ') n--;
    return n;
  }

  /**
   * Whole-file selection (Ctrl+A): every row, from column 0 to the last
   * column of the file, beyond the terminal width. Text files trim the
   * trailing spaces of every row (the selection is "what is written");
   * fixed records keep the full LRECL rectangle, padding included, because
   * every cell up to LRECL is real record data.
   *
   * @return the mark, or {@code null} when it would exceed
   *         {@link #MAX_SELECTION_BYTES} (the caller reports "Selection too
   *         large"); {@code null} also for an empty buffer
   */
  public static RectMark selectAll(Buffer b) {
    if (b == null || b.size() == 0) return null;
    int last = b.size() - 1;
    if (b.isFixedLrecl()) {
      int lrecl = Math.max(1, b.getLrecl());
      RectMark m = RectMark.all(last, lrecl - 1, false);
      return selectionBytes(b, m, false) > MAX_SELECTION_BYTES ? null : m;
    }
    long bytes = 0;
    int longest = 0;
    for (int r = 0; r <= last; r++) {
      String t = b.text(r);
      String row = t == null ? "" : t;
      int len = trimmedLength(row);
      longest = Math.max(longest, len);
      bytes += row.substring(0, len)
          .getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 1;
      if (bytes > MAX_SELECTION_BYTES) return null;
    }
    return RectMark.all(last, Math.max(0, longest - 1), true);
  }

  /**
   * Bytes of the text this mark would copy (UTF-8, one newline per row).
   * Stops counting past {@link #MAX_SELECTION_BYTES}, so a huge file is not
   * fully materialized just to learn it is too large.
   */
  public static long selectionBytes(Buffer b, RectMark m, boolean excludeFormal) {
    if (b == null || m == null || b.size() == 0) return 0;
    int[] n = m.normalized();
    int r0 = Math.max(0, n[0]), r1 = Math.min(b.size() - 1, n[2]);
    long total = 0;
    for (int r = r0; r <= r1; r++) {
      total += slice(b, m, r, excludeFormal)
          .getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 1;
      if (total > MAX_SELECTION_BYTES) return total;
    }
    return total;
  }

  /** The cells of row {@code r} inside the mark, as a padded string. */
  private static String slice(Buffer b, RectMark m, int r, boolean excludeFormal) {
    int[] n = m.normalized();
    int w = n[3] - n[1] + 1;
    String t = b.text(r);
    String row = t == null ? "" : t;
    int from = Math.max(0, mvsedit.view.TextColumns.normalize(row, n[1]));
    int to = n[1] + w - 1;
    if (excludeFormal) to = Math.min(to, row.length() - 1);
    // Ctrl+A: stop at the last written character of this row
    if (m.trimsTrailing()) to = Math.min(to, trimmedLength(row) - 1);
    int end = to + 1;
    if (end > 0 && end < row.length() && Character.isLowSurrogate(row.charAt(end))
        && Character.isHighSurrogate(row.charAt(end - 1))) end++; // never split a pair
    return end <= from ? "" : pad(row, end).substring(from, end);
  }

  /** Encode clipboard rows as system text (LF-joined, no trailing newline). */
  public static String toText(List<String> rows) {
    if (rows == null || rows.isEmpty()) return "";
    return String.join("\n", rows);
  }

  /** Decode system text into clipboard rows (CRLF/CR/LF; single trailing empty dropped). */
  public static List<String> parseText(String s) {
    List<String> out = new ArrayList<>();
    if (s == null || s.isEmpty()) return out;
    String[] parts = s.split("\\r\\n|\\r|\\n", -1);
    for (String p : parts) out.add(p);
    if (out.size() > 1 && out.get(out.size() - 1).isEmpty()) out.remove(out.size() - 1);
    return out;
  }

  /** Copy rectangle as padded row strings (rows clamped to buffer). */
  public static List<String> copy(Buffer b, RectMark m) {
    return copy(b, m, false);
  }

  /**
   * Copy rectangle. With {@code excludeFormal} (NULLS ON) the cells after the
   * end of each line are not copied: the row stops at its text, so the formal
   * padding never reaches the clipboard. Without it the rectangle stays
   * rectangular and the cells past the text are materialized as real spaces.
   */
  public static List<String> copy(Buffer b, RectMark m, boolean excludeFormal) {
    List<String> out = new ArrayList<>();
    int[] n = m.normalized();
    int r0 = Math.max(0, n[0]), r1 = Math.min(b.size() - 1, n[2]);
    for (int r = r0; r <= r1; r++) out.add(slice(b, m, r, excludeFormal));
    return out;
  }

  /** Blanks the rectangle cells (callers copy the payload first if needed). */
  public static void cut(Buffer b, RectMark m) {
    cut(b, m, false);
  }

  /**
   * Blanks the rectangle cells. With {@code excludeFormal} (NULLS ON) the cells
   * past the end of a line are left alone: they are not part of the file, so a
   * cut must not materialize them as real spaces.
   */
  public static void cut(Buffer b, RectMark m, boolean excludeFormal) {
    if (b.size() == 0) return;
    b.snapshot();
    int[] n = m.normalized();
    int r0 = Math.max(0, n[0]), r1 = Math.min(b.size() - 1, n[2]);
    for (int r = r0; r <= r1; r++) {
      String t = b.line(r).getText();
      String row = t == null ? "" : t;
      int from = Math.max(0, mvsedit.view.TextColumns.normalize(row, n[1]));
      int to = n[3];
      if (excludeFormal) to = Math.min(to, row.length() - 1);
      if (m.trimsTrailing()) to = Math.min(to, trimmedLength(row) - 1);
      int end = to + 1;
      if (end > 0 && end < row.length() && Character.isLowSurrogate(row.charAt(end))
          && Character.isHighSurrogate(row.charAt(end - 1))) end++; // never split a pair
      if (end <= from) continue;
      StringBuilder s = new StringBuilder(pad(row, end));
      for (int c = from; c < end; c++) s.setCharAt(c, ' ');
      b.setText(r, cap(b, s.toString()));
    }
    b.touch();
  }

  /**
   * Elimina davvero il rettangolo: su ogni riga toglie le colonne selezionate e
   * fa scorrere a sinistra la coda, quindi la riga puo' accorciarsi (nessuna
   * riga viene eliminata ne' unita). Con {@code trimsTrailing} (Ctrl+A) ogni
   * riga si ferma al suo ultimo carattere scritto, come la selezione dipinta.
   *
   * @return posizione del cursore (angolo in alto a sinistra) o
   *         {@link DeleteResult#nothing()} quando non c'era nulla da togliere
   */
  public static DeleteResult delete(Buffer b, RectMark m) {
    if (b == null || m == null || b.size() == 0) return DeleteResult.nothing();
    int[] n = m.normalized();
    int r0 = Math.max(0, n[0]), r1 = Math.min(b.size() - 1, n[2]);
    boolean any = false;
    for (int r = r0; r <= r1; r++) {
      String t = b.line(r).getText();
      String row = t == null ? "" : t;
      int to = n[3];
      if (m.trimsTrailing()) to = row.length() - 1; // Ctrl+A: trailing blanks go too
      if (to < n[1]) continue;
      int from = Math.max(0, mvsedit.view.TextColumns.normalize(row, n[1]));
      int end = exclusiveEnd(row, to);
      if (end <= from) continue;
      if (!any) { b.snapshot(); any = true; }
      b.setText(r, row.substring(0, from) + row.substring(end));
    }
    if (any) b.touch();
    return any ? DeleteResult.done(r0, n[1]) : DeleteResult.nothing();
  }

  /**
   * Indice {@code char} successivo all'ultima cella di {@code [.., inclusiveTo]},
   * senza spezzare una coppia di surrogati (se l'estremo cade fra le due meta'
   * la cella intera viene inclusa).
   */
  static int exclusiveEnd(String row, int inclusiveTo) {
    int end = Math.min(inclusiveTo + 1, row.length());
    if (end > 0 && end < row.length() && Character.isLowSurrogate(row.charAt(end))
        && Character.isHighSurrogate(row.charAt(end - 1))) end++;
    return end;
  }

  /**
   * Paste rows at (row, col) with overwrite semantics; extends the buffer
   * with blank lines when pasting past the end. On a fixed-record EDIT a paste
   * that would grow a row past LRECL is refused as a whole (no silent cut).
   *
   * @return true when the paste was applied, false when it would exceed the
   *         fixed record length
   */
  public static boolean paste(Buffer b, int row, int col, List<String> clip) {
    if (clip == null || clip.isEmpty()) return true;
    // The anchor column is a display cell: a UTF-8 4-byte character (surrogate
    // pair) is one cell and overwrites one whole character, not half of it.
    String anchor = row >= 0 && row < b.size() ? b.line(row).getText() : "";
    int startCell = mvsedit.view.TextColumns.cellOfColumn(anchor, Math.max(0, col));
    List<String> results = new ArrayList<>();
    for (int i = 0; i < clip.size(); i++) {
      int r = row + i;
      String rowText = r >= 0 && r < b.size() ? b.line(r).getText() : "";
      StringBuilder t = new StringBuilder(rowText);
      int at = mvsedit.view.TextColumns.charColumn(rowText, startCell);
      String s = clip.get(i);
      for (int cp : s.codePoints().toArray()) {
        while (t.length() < at) t.append(' ');
        int oldLen = at < t.length() ? Character.charCount(Character.codePointAt(t, at)) : 0;
        t.replace(at, at + oldLen, new String(Character.toChars(cp)));
        at += Character.charCount(cp);
      }
      String result = cap(b, t.toString());
      if (!b.fitsRecord(result)) return false;
      results.add(result);
    }
    b.snapshot();
    for (int i = 0; i < results.size(); i++) {
      int r = row + i;
      while (r >= b.size()) b.getLines().add(new Line(""));
      b.setText(r, results.get(i));
    }
    b.touch();
    return true;
  }

  /** Text is never cut: the record width is a scroll limit, not a truncation. */
  private static String cap(Buffer b, String t) {
    return t;
  }
}
