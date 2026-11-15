package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pastes an internal clipboard buffer at the PREFIX marks A/B/O/OO.
 * A[n] inserts after, B[n] inserts before (repeated n times); O[n] overlays n
 * receiving lines from the marked line down, OO..OO overlays a block and
 * requires the same line count as the buffer. The overlay follows ISPF: it
 * fills only the blank characters of the receiving lines inside the current
 * column boundaries (see {@link OverlayMerge}). Every target is validated
 * before any mutation, so a mismatch (e.g. OO line count) leaves the buffer
 * untouched. Headless-testable.
 */
public final class ClipPaste {
  private ClipPaste() {}

  public static class Result {
    public boolean ok = true;
    public String message = "";
  }

  /** Paste clip at the marks. {@code marks} maps line index -> raw prefix text. */
  public static Result apply(Buffer b, List<String> clip, Map<Integer, String> marks) {
    Result r = new Result();
    if (clip == null || clip.isEmpty()) { r.ok = false; r.message = "clipboard buffer is empty"; return r; }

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

    // ---- fixed records: nessuna riga puo' superare LRECL ----
    if (b.isFixedEdit()) {
      int max = b.getLrecl();
      if (!after.isEmpty() || !before.isEmpty())
        for (String s : clip)
          if (s != null && s.length() > max) {
            r.ok = false;
            r.message = "PASTE: line longer than FIXED record of " + max + " bytes";
            return r;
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
    for (Map.Entry<Integer, Integer> e : overlay.entrySet()) {
      int from = e.getKey();
      for (int i = 0; i < e.getValue() && from + i < b.size(); i++)
        b.line(from + i).setText(OverlayMerge.merge(b.line(from + i).getText(),
            clip.get(i % clip.size()), left, right));
    }
    for (int[] blk : blocks) {
      for (int i = 0; i < clip.size(); i++)
        b.line(blk[0] + i).setText(OverlayMerge.merge(b.line(blk[0] + i).getText(),
            clip.get(i), left, right));
    }
    TreeMap<Integer, List<Line>> inserts = new TreeMap<>();
    for (Map.Entry<Integer, Integer> e : after.entrySet())
      addInserts(inserts, b, clampPos(e.getKey() + 1, b.size()), clip, e.getValue());
    for (Map.Entry<Integer, Integer> e : before.entrySet())
      addInserts(inserts, b, clampPos(e.getKey(), b.size()), clip, e.getValue());
    for (Map.Entry<Integer, List<Line>> e : inserts.descendingMap().entrySet()) {
      int at = clampPos(e.getKey(), b.size());
      b.getLines().addAll(at, e.getValue());
    }
    b.touch();
    b.clamp();

    int positions = after.size() + before.size() + overlay.size() + blocks.size();
    r.message = clip.size() + (clip.size() == 1 ? " line" : " lines") + " pasted at "
        + positions + (positions == 1 ? " position" : " positions");
    return r;
  }

  private static void addInserts(TreeMap<Integer, List<Line>> out, Buffer b, int pos, List<String> clip, int times) {
    List<Line> lines = out.computeIfAbsent(pos, k -> new ArrayList<>());
    for (int t = 0; t < times; t++)
      for (String s : clip) lines.add(new Line(s == null ? "" : s));
  }

  private static int clampPos(int p, int size) { return Math.max(0, Math.min(p, size)); }

}
