package mvsedit.prefix;

import mvsedit.io.TextRows;
import mvsedit.model.Buffer;
import mvsedit.model.Line;

import java.util.*;

/**
 * Pastes an internal clipboard buffer at the PREFIX marks A/B/O/OO.
 * A[n] inserts after, B[n] inserts before (repeated n times); O[n] overlays n
 * receiving lines from the marked line down, OO..OO overlays a block and
 * requires the same line count as the buffer. The overlay follows ISPF: it
 * fills only the blank characters of the receiving lines inside the current
 * column boundaries (see {@link OverlayMerge}). Every target is validated
 * before any mutation, so a mismatch (e.g. OO line count) leaves the buffer
 * untouched. On fixed records the inserted rows are truncated to LRECL by code
 * point (reported in the message) while an overlay that would exceed LRECL is
 * refused, because cutting the merge would drop the tail of the target line.
 * Headless-testable.
 */
public final class ClipPaste {
  private ClipPaste() {}

  public static class Result {
    public boolean ok = true;
    public String message = "";
    /** Righe inserite accorciate a LRECL (record fissi). */
    public int truncated;
    /** Prima riga incollata nel buffer risultante, -1 se nessuna. */
    public int firstRow = -1;
  }

  /** Paste clip at the marks. {@code marks} maps line index -> raw prefix text. */
  public static Result apply(Buffer b, List<String> clip, Map<Integer, String> marks) {
    Result r = new Result();
    if (clip == null || clip.isEmpty()) { r.ok = false; r.message = "clipboard buffer is empty"; return r; }
    if (!textRowsOk(b, clip, r)) return r;

    // ---- parse + validate (no mutation yet) ----
    Map<Integer, Integer> after = new LinkedHashMap<>(), before = new LinkedHashMap<>(), overlay = new LinkedHashMap<>();
    List<Integer> oo = new ArrayList<>();
    if (marks != null) {
      for (Map.Entry<Integer, String> e : marks.entrySet()) {
        PrefixParser.Parsed p = PrefixParser.parse(e.getValue());
        if (!p.valid) { r.ok = false; r.message = "Invalid prefix '" + e.getValue() + "'"; return r; }
        int n = p.count <= 0 ? 1 : p.count;
        switch (p.op) {
          case "A": after.put(e.getKey(), n); break;
          case "B": before.put(e.getKey(), n); break;
          case "O": overlay.put(e.getKey(), n); break;
          case "OO": oo.add(e.getKey()); break;
          default:
            r.ok = false; r.message = "PASTE accepts only A/B/O/OO marks (found '" + e.getValue() + "')";
            return r;
        }
      }
    }
    if (after.isEmpty() && before.isEmpty() && overlay.isEmpty() && oo.isEmpty()) {
      r.ok = false; r.message = "mark A/B/O/OO lines first"; return r;
    }
    oo.sort(Integer::compareTo);
    if (oo.size() % 2 != 0) { r.ok = false; r.message = "Incomplete OO block - mark two lines"; return r; }
    List<int[]> blocks = new ArrayList<>();
    for (int i = 0; i + 1 < oo.size(); i += 2) {
      int from = oo.get(i), to = oo.get(i + 1);
      if (to < from) { int t = from; from = to; to = t; }
      int len = to - from + 1;
      if (len != clip.size()) {
        r.ok = false;
        r.message = "PASTE OO: buffer has " + clip.size() + " line(s), block has " + len;
        return r;
      }
      blocks.add(new int[]{from, to});
    }

    // ---- fixed records ----
    // Le righe inserite vengono troncate a LRECL (per code point); un overlay
    // che non sta nel record viene invece rifiutato: tagliare il merge
    // eliminerebbe la coda della riga di destinazione.
    List<String> inserted = clip;
    int truncated = 0;
    if (b.isFixedEdit()) {
      int max = b.getLrecl();
      if (!after.isEmpty() || !before.isEmpty()) {
        inserted = new ArrayList<>(clip.size());
        for (String s : clip) {
          String f = fit(s, max);
          if (!f.equals(s == null ? "" : s)) truncated++;
          inserted.add(f);
        }
      }
      for (Map.Entry<Integer, Integer> e : overlay.entrySet())
        for (int i = 0; i < e.getValue() && e.getKey() + i < b.size(); i++)
          if (!b.fitsRecord(OverlayMerge.merge(b.line(e.getKey() + i).getText(),
              clip.get(i % clip.size()), b.getProfile().leftBound, b.getProfile().rightBound))) {
            r.ok = false;
            r.message = "PASTE would exceed FIXED record of " + max + " bytes";
            return r;
          }
      for (int[] blk : blocks)
        for (int i = 0; i < clip.size(); i++)
          if (!b.fitsRecord(OverlayMerge.merge(b.line(blk[0] + i).getText(),
              clip.get(i), b.getProfile().leftBound, b.getProfile().rightBound))) {
            r.ok = false;
            r.message = "PASTE would exceed FIXED record of " + max + " bytes";
            return r;
          }
    }

    // ---- apply ----
    b.snapshot();
    // overlays first (index-stable), then inserts bottom-up
    int left = b.getProfile().leftBound, right = b.getProfile().rightBound;
    int first = -1;
    for (Map.Entry<Integer, Integer> e : overlay.entrySet()) {
      int from = e.getKey();
      first = first < 0 ? from : Math.min(first, from);
      for (int i = 0; i < e.getValue() && from + i < b.size(); i++)
        b.setText(from + i, OverlayMerge.merge(b.text(from + i),
            clip.get(i % clip.size()), left, right));
    }
    for (int[] blk : blocks) {
      first = first < 0 ? blk[0] : Math.min(first, blk[0]);
      for (int i = 0; i < clip.size(); i++)
        b.setText(blk[0] + i, OverlayMerge.merge(b.text(blk[0] + i),
            clip.get(i), left, right));
    }
    TreeMap<Integer, List<Line>> inserts = new TreeMap<>();
    for (Map.Entry<Integer, Integer> e : after.entrySet()) {
      int at = clampPos(e.getKey() + 1, b.size());
      first = first < 0 ? at : Math.min(first, at);
      addInserts(inserts, b, at, inserted, e.getValue());
    }
    for (Map.Entry<Integer, Integer> e : before.entrySet()) {
      int at = clampPos(e.getKey(), b.size());
      first = first < 0 ? at : Math.min(first, at);
      addInserts(inserts, b, at, inserted, e.getValue());
    }
    for (Map.Entry<Integer, List<Line>> e : inserts.descendingMap().entrySet()) {
      int at = clampPos(e.getKey(), b.size());
      b.getLines().addAll(at, e.getValue());
    }
    b.touch();
    b.clamp();

    int positions = after.size() + before.size() + overlay.size() + blocks.size();
    r.firstRow = first;
    r.truncated = truncated;
    r.message = clip.size() + (clip.size() == 1 ? " line" : " lines") + " pasted at "
        + positions + (positions == 1 ? " position" : " positions")
        + (truncated > 0 ? " (" + truncated + " truncated)" : "");
    return r;
  }

  /**
   * Incolla la clipboard in una posizione esplicita (PASTE AFTER/BEFORE label).
   * Nei record fissi le righe vengono troncate a LRECL per code point.
   */
  public static Result insertAt(Buffer b, List<String> clip, int pos) {
    Result r = new Result();
    if (clip == null || clip.isEmpty()) { r.ok = false; r.message = "clipboard buffer is empty"; return r; }
    if (!textRowsOk(b, clip, r)) return r;
    List<String> rows = clip;
    if (b.isFixedEdit()) {
      int max = b.getLrecl();
      rows = new ArrayList<>(clip.size());
      for (String s : clip) {
        String f = fit(s, max);
        if (!f.equals(s == null ? "" : s)) r.truncated++;
        rows.add(f);
      }
    }
    int at = clampPos(pos, b.size());
    b.snapshot();
    List<Line> lines = new ArrayList<>(rows.size());
    for (String s : rows) lines.add(new Line(s == null ? "" : s));
    b.getLines().addAll(at, lines);
    b.touch();
    b.clamp();
    r.firstRow = at;
    r.message = clip.size() + (clip.size() == 1 ? " line" : " lines") + " pasted at "
        + "1 position" + (r.truncated > 0 ? " (" + r.truncated + " truncated)" : "");
    return r;
  }

  /**
   * In un file di testo una riga con un terminatore incorporato non puo'
   * essere salvata (la rilettura la spezzerebbe in due record): si rifiuta la
   * clipboard <b>prima</b> di toccare il buffer. I record fissi sono
   * binary-safe e non hanno questo vincolo.
   */
  private static boolean textRowsOk(Buffer b, List<String> clip, Result r) {
    if (b.isFixedEdit()) return true;
    for (int i = 0; i < clip.size(); i++) {
      if (TextRows.hasLineBreak(clip.get(i))) {
        r.ok = false;
        r.message = "PASTE: clipboard line " + (i + 1)
            + " contains an embedded line break (not valid in a text file)";
        return false;
      }
    }
    return true;
  }

  /** Accorcia una stringa a {@code max} code point (record fissi). */
  static String fit(String s, int max) {
    String t = s == null ? "" : s;
    if (max <= 0) return "";
    int i = 0, cells = 0;
    while (i < t.length() && cells < max) {
      i += Character.charCount(t.codePointAt(i));
      cells++;
    }
    return i >= t.length() ? t : t.substring(0, i);
  }

  private static void addInserts(TreeMap<Integer, List<Line>> out, Buffer b, int pos, List<String> clip, int times) {
    List<Line> lines = out.computeIfAbsent(pos, k -> new ArrayList<>());
    for (int t = 0; t < times; t++)
      for (String s : clip) lines.add(new Line(s == null ? "" : s));
  }

  private static int clampPos(int p, int size) { return Math.max(0, Math.min(p, size)); }

}
