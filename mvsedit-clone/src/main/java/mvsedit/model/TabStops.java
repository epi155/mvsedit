package mvsedit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeMap;

/**
 * Tabs defined on the virtual {@code =TABS>} row.
 *
 * <p>Software tab positions are the hyphen ({@code -}) or underscore
 * ({@code _}) marks, hardware tab positions are the asterisks ({@code *}).
 * Two or more consecutive software marks define a <b>software field</b>: Enter
 * moves the caret to the first nonblank character of the field (or to its
 * beginning when the field is all blanks), like ISPF.
 *
 * <p>Pure and headless-testable: columns are 1-based data columns, the text is
 * passed in by the caller (the model never sees the buffer). The definitions
 * live in the session {@link Profile}, so they survive the removal of the row.
 */
public class TabStops {
  /** Software tab marker (hyphen). */
  public static final char SOFTWARE = '-';
  /** Software tab marker (underscore): same meaning as the hyphen. */
  public static final char SOFTWARE_UNDERSCORE = '_';
  /** Hardware tab marker. */
  public static final char HARDWARE = '*';

  /** Marks keyed by 1-based data column ({@code -}, {@code _} or {@code *}). */
  private final TreeMap<Integer, Character> marks = new TreeMap<>();

  public TabStops() {}

  /** Deep copy (the profile of another buffer). */
  public TabStops(TabStops other) {
    if (other != null) marks.putAll(other.marks);
  }

  /** True for the two software markers. */
  public static boolean isSoftware(char c) { return c == SOFTWARE || c == SOFTWARE_UNDERSCORE; }

  /** True for a software or hardware mark. */
  public static boolean isMark(char c) { return isSoftware(c) || c == HARDWARE; }

  /** Define (or replace) the mark of column {@code col} (1-based). */
  public void set(int col, char mark) {
    if (col < 1 || !isMark(mark)) return;
    marks.put(col, mark);
  }

  /** Remove the mark of column {@code col}, if any. */
  public void clear(int col) { marks.remove(col); }

  public void clearAll() { marks.clear(); }

  public boolean isEmpty() { return marks.isEmpty(); }

  public int size() { return marks.size(); }

  /** Mark of column {@code col} (a space when none). */
  public char markAt(int col) {
    Character c = marks.get(col);
    return c == null ? ' ' : c;
  }

  public boolean hasSoftware() {
    for (char c : marks.values()) if (isSoftware(c)) return true;
    return false;
  }

  public boolean hasHardware() { return !hardwareColumns().isEmpty(); }

  /** Columns with a software mark, sorted. */
  public SortedSet<Integer> softwareColumns() {
    java.util.TreeSet<Integer> out = new java.util.TreeSet<>();
    for (Map.Entry<Integer, Character> e : marks.entrySet())
      if (isSoftware(e.getValue())) out.add(e.getKey());
    return out;
  }

  /** Columns with a hardware mark, sorted. */
  public SortedSet<Integer> hardwareColumns() {
    java.util.TreeSet<Integer> out = new java.util.TreeSet<>();
    for (Map.Entry<Integer, Character> e : marks.entrySet())
      if (e.getValue() == HARDWARE) out.add(e.getKey());
    return out;
  }

  public void copyFrom(TabStops other) {
    marks.clear();
    if (other != null) marks.putAll(other.marks);
  }

  /**
   * Software fields (maximal runs of consecutive software marks), sorted by
   * first column. Every field is {@code {start, end}}, 1-based inclusive.
   */
  public List<int[]> softwareFields() {
    List<int[]> out = new ArrayList<>();
    int start = -1, end = -1;
    for (Map.Entry<Integer, Character> e : marks.entrySet()) {
      if (!isSoftware(e.getValue())) {
        if (start > 0) out.add(new int[] { start, end });
        start = end = -1;
        continue;
      }
      int c = e.getKey();
      if (start < 0) { start = end = c; }
      else if (c == end + 1) { end = c; }
      else { out.add(new int[] { start, end }); start = end = c; }
    }
    if (start > 0) out.add(new int[] { start, end });
    return out;
  }

  /**
   * First software field whose start is right of {@code afterCol}, wrapping to
   * the first field. Returns {@code null} when no software tab is defined.
   */
  public int[] nextSoftwareField(int afterCol) {
    List<int[]> fields = softwareFields();
    if (fields.isEmpty()) return null;
    for (int[] f : fields) if (f[0] > afterCol) return f;
    return fields.get(0);
  }

  /**
   * First software field whose start is right of {@code afterCol}, without
   * wrapping. Returns {@code null} when no software field starts after that
   * column (the caret is already on the last one).
   */
  public int[] softwareFieldAfter(int afterCol) {
    for (int[] f : softwareFields()) if (f[0] > afterCol) return f;
    return null;
  }

  /**
   * Last software field whose start is left of {@code beforeCol}, wrapping to
   * the last field. Returns {@code null} when no software tab is defined.
   */
  public int[] previousSoftwareField(int beforeCol) {
    List<int[]> fields = softwareFields();
    if (fields.isEmpty()) return null;
    for (int i = fields.size() - 1; i >= 0; i--) if (fields.get(i)[0] < beforeCol) return fields.get(i);
    return fields.get(fields.size() - 1);
  }

  /**
   * Caret target of a software field: the first nonblank character inside the
   * field, or the beginning of the field when it is all blanks (ISPF rule).
   */
  public static int fieldTarget(int[] field, CharSequence text) {
    int start = field[0], end = field[1];
    for (int col = start; col <= end; col++) {
      int i = col - 1;
      if (i >= 0 && i < text.length() && !Character.isWhitespace(text.charAt(i))) return col;
    }
    return start;
  }

  /**
   * First hardware target right of {@code afterCol}: one space to the right of
   * the asterisk (ISPF: the Tab key stops there). Cyclic; {@code -1} when no
   * hardware tab is defined.
   */
  public int nextHardware(int afterCol, int width) {
    SortedSet<Integer> hw = hardwareColumns();
    if (hw.isEmpty()) return -1;
    int max = Math.max(1, width);
    for (int h : hw) {
      int target = Math.min(max, h + 1);
      if (target > afterCol) return target;
    }
    return Math.min(max, hw.first() + 1);
  }

  /**
   * Last hardware target left of {@code beforeCol} (one space to the right of
   * the asterisk). Cyclic; {@code -1} when no hardware tab is defined.
   */
  public int previousHardware(int beforeCol, int width) {
    SortedSet<Integer> hw = hardwareColumns();
    if (hw.isEmpty()) return -1;
    int max = Math.max(1, width);
    int last = Math.min(max, hw.last() + 1);
    List<Integer> cols = new ArrayList<>(hw);
    for (int i = cols.size() - 1; i >= 0; i--) {
      int target = Math.min(max, cols.get(i) + 1);
      if (target < beforeCol) return target;
    }
    return last;
  }

  /**
   * The data area of the {@code =TABS>} row: blanks with the marks on their
   * columns (marks scrolled out of the window are simply missing).
   *
   * @param leftCol first visible file column (0-based)
   * @param visCols number of visible text columns
   */
  public String text(int leftCol, int visCols) {
    int w = Math.max(0, visCols);
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < w; i++) sb.append(' ');
    for (Map.Entry<Integer, Character> e : marks.entrySet()) {
      int cell = e.getKey() - 1 - leftCol;
      if (cell >= 0 && cell < w) sb.setCharAt(cell, e.getValue());
    }
    return sb.toString();
  }
}
