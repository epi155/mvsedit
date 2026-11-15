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
  private RectBlock() {}

  private static String pad(String s, int len) {
    StringBuilder b = new StringBuilder(s == null ? "" : s);
    while (b.length() < len) b.append(' ');
    return b.toString();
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
    int w = n[3] - n[1] + 1;
    for (int r = r0; r <= r1; r++) {
      String t = b.text(r);
      String row = t == null ? "" : t;
      int from = Math.max(0, mvsedit.view.TextColumns.normalize(row, n[1]));
      int to = n[1] + w - 1;
      if (excludeFormal) to = Math.min(to, row.length() - 1);
      int end = to + 1;
      if (end > 0 && end < row.length() && Character.isLowSurrogate(row.charAt(end))
          && Character.isHighSurrogate(row.charAt(end - 1))) end++; // never split a pair
      out.add(end <= from ? "" : pad(row, end).substring(from, end));
    }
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
      int end = to + 1;
      if (end > 0 && end < row.length() && Character.isLowSurrogate(row.charAt(end))
          && Character.isHighSurrogate(row.charAt(end - 1))) end++; // never split a pair
      if (end <= from) continue;
      StringBuilder s = new StringBuilder(pad(row, end));
      for (int c = from; c < end; c++) s.setCharAt(c, ' ');
      b.line(r).setText(cap(b, s.toString()));
    }
    b.touch();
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
      b.line(r).setText(results.get(i));
    }
    b.touch();
    return true;
  }

  /** Text is never cut: the record width is a scroll limit, not a truncation. */
  private static String cap(Buffer b, String t) {
    return t;
  }
}
