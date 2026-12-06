package mvsedit.view;

import java.util.ArrayList;
import java.util.List;

/**
 * Visible-line mapping over excluded (X/XX) rows. Consecutive excluded rows
 * collapse into one GAP placeholder; everything else is a DATA row.
 * Pure and headless-testable; the single source of truth for paint, cursor,
 * click and status-coordinate mapping.
 */
public final class VisibleLines {
  private VisibleLines() {}

  /** One screen row: a data line, a virtual ruler, a virtual boundary or
   *  tab-definition line, or a collapsed excluded run. */
  public static final class Item {
    public final boolean gap;
    public final boolean ruler; // virtual =COLS> ruler row (not a data line)
    public final boolean bnds;  // virtual =BNDS> boundary row (not a data line)
    public final boolean tabs;  // virtual =TABS> tab-definition row (not a data line)
    public final boolean mask;  // virtual =MASK> mask row (not a data line)
    /** DATA: buffer index (RULER/BNDS/TABS/MASK = the line below it);
     *  GAP: first hidden buffer row of the collapsed run. */
    public final int row;
    public final int count; // GAP: hidden lines collapsed
    /** 0 = the record itself; 1 = its high-nibble hex row; 2 = its low-nibble
     *  hex row (HX/HXX). The hex rows are protected: no prefix, no cursor,
     *  no click. The block is closed by a thin graphic rule (not a text row). */
    public final int part;
    private Item(boolean gap, boolean ruler, boolean bnds, boolean tabs, int row, int count, int part) {
      this(gap, ruler, bnds, tabs, false, row, count, part);
    }
    private Item(boolean gap, boolean ruler, boolean bnds, boolean tabs, boolean mask,
        int row, int count, int part) {
      this.gap = gap; this.ruler = ruler; this.bnds = bnds; this.tabs = tabs; this.mask = mask;
      this.row = row; this.count = count; this.part = part;
    }
    public static Item data(int row) { return new Item(false, false, false, false, row, 0, 0); }
    /** Placeholder for the excluded run starting at {@code first} (count lines). */
    public static Item gap(int first, int count) { return new Item(true, false, false, false, first, count, 0); }
    public static Item ruler(int row) { return new Item(false, true, false, false, row, 0, 0); }
    /** Virtual =BNDS> boundary definition line, shown above the given line. */
    public static Item bnds(int row) { return new Item(false, false, true, false, row, 0, 0); }
    /** Virtual =TABS> tab-definition line, shown above the given line. */
    public static Item tabs(int row) { return new Item(false, false, false, true, row, 0, 0); }
    /** Virtual =MASK> mask line, shown above the given line. */
    public static Item mask(int row) { return new Item(false, false, false, false, true, row, 0, 0); }
    /** Hex row of a data line: {@code part} 1 (high nibbles) or 2 (low nibbles). */
    public static Item hexPart(int row, int part) { return new Item(false, false, false, false, row, 0, part); }
    /** True for the two hexadecimal rows of an HX/HXX record. */
    public boolean isHexPart() { return part == 1 || part == 2; }
    /** True for a real data row (not a placeholder, not a virtual =COLS>,
     *  =BNDS>, =TABS> or =MASK> row, not a hexadecimal row). The scans that look
     *  for "the row of the caret" must use this: the virtual rows carry the row
     *  of the line they belong to, so a plain gap/ruler test would find them first. */
    public boolean isData() { return !gap && !ruler && !bnds && !tabs && !mask && part == 0; }
    /** [first, last] buffer rows collapsed into this placeholder (null when not a gap). */
    public int[] gapRange() { return gap ? new int[]{row, row + Math.max(0, count) - 1} : null; }
  }

  /** Visible window: markers + items + bottom flag. */
  public static final class Win {
    public final boolean showTop;
    public final List<Item> items;
    public final boolean showBottom;
    /** La finestra arriva all'ultima riga del file (niente resta sotto). */
    public final boolean endReached;
    Win(boolean showTop, List<Item> items, boolean showBottom, boolean endReached) {
      this.showTop = showTop; this.items = items; this.showBottom = showBottom;
      this.endReached = endReached;
    }
  }

  private static boolean hid(boolean[] excluded, int k) {
    return k >= 0 && k < excluded.length && excluded[k];
  }

  private static boolean rul(boolean[] rulerAbove, int k) {
    return rulerAbove != null && k >= 0 && k < rulerAbove.length && rulerAbove[k];
  }

  /**
   * The flags of the buffer rows, read on demand (no whole-buffer snapshot:
   * a 100k-line file used to cost 13 ms and 400 KB of garbage per paint).
   * The array-based API below is kept for the callers that hold a snapshot.
   */
  public static RowFlags flagsOf(mvsedit.model.Buffer b) { return RowFlags.of(b); }

  /** Excluded flags snapshot of buffer lines (missing = visible). */
  public static boolean[] flags(java.util.List<mvsedit.model.Line> lines) {
    boolean[] out = new boolean[lines == null ? 0 : lines.size()];
    for (int i = 0; i < out.length; i++) out[i] = lines.get(i).isExcluded();
    return out;
  }

  /** Ruler-above flags snapshot of buffer lines (missing = no ruler). */
  public static boolean[] rulerFlags(java.util.List<mvsedit.model.Line> lines) {
    boolean[] out = new boolean[lines == null ? 0 : lines.size()];
    for (int i = 0; i < out.length; i++) out[i] = lines.get(i).isRulerAbove();
    return out;
  }

  /** HX/HXX flags snapshot of buffer lines (missing = shown as text). */
  public static boolean[] hexFlags(java.util.List<mvsedit.model.Line> lines) {
    boolean[] out = new boolean[lines == null ? 0 : lines.size()];
    for (int i = 0; i < out.length; i++) out[i] = lines.get(i).isHex();
    return out;
  }

  /** =BNDS>-above flags snapshot of buffer lines (missing = no boundary row). */
  public static boolean[] bndsFlags(java.util.List<mvsedit.model.Line> lines) {
    boolean[] out = new boolean[lines == null ? 0 : lines.size()];
    for (int i = 0; i < out.length; i++) out[i] = lines.get(i).isBndsAbove();
    return out;
  }

  /** =TABS>-above flags snapshot of buffer lines (missing = no tab row). */
  public static boolean[] tabsFlags(java.util.List<mvsedit.model.Line> lines) {
    boolean[] out = new boolean[lines == null ? 0 : lines.size()];
    for (int i = 0; i < out.length; i++) out[i] = lines.get(i).isTabsAbove();
    return out;
  }

  /** =MASK>-above flags snapshot of buffer lines (missing = no mask row). */
  public static boolean[] maskFlags(java.util.List<mvsedit.model.Line> lines) {
    boolean[] out = new boolean[lines == null ? 0 : lines.size()];
    for (int i = 0; i < out.length; i++) out[i] = lines.get(i).isMaskAbove();
    return out;
  }

  private static boolean hexAt(boolean[] hex, int k) {
    return hex != null && k >= 0 && k < hex.length && hex[k];
  }

  private static boolean bndsAt(boolean[] bndsAbove, int k) {
    return bndsAbove != null && k >= 0 && k < bndsAbove.length && bndsAbove[k];
  }

  /** Screen rows a data line consumes (1, or 3 when shown in hex). */
  public static int rowCost(boolean[] hex, int k) { return hexAt(hex, k) ? 3 : 1; }

  /** Screen rows a data line consumes (1, or 3 when shown in hex). */
  public static int rowCost(RowFlags flags, int k) { return flags.hex(k) ? 3 : 1; }

  /** Next non-excluded buffer index >= i (size = past end). */
  public static int nextData(boolean[] excluded, int i, int size) {
    return nextData(RowFlags.of(excluded, null, null, null), i, size);
  }

  /** Next non-excluded buffer index >= i (size = past end). */
  public static int nextData(RowFlags flags, int i, int size) {
    int k = Math.max(0, i);
    if (k >= size) return size;
    if (!flags.excluded(k)) return k;
    // salta l'intero run: su un file enorme la VIEW lo risolve nel BitSet
    int end = flags.runEnd(k, size);
    return Math.min(end + 1, size);
  }

  /** Prev non-excluded buffer index {@code <= i} (-1 = none). */
  public static int prevData(boolean[] excluded, int i, int size) {
    return prevData(RowFlags.of(excluded, null, null, null), i, size);
  }

  /** Prev non-excluded buffer index {@code <= i} (-1 = none). */
  public static int prevData(RowFlags flags, int i, int size) {
    int k = Math.min(i, size - 1);
    if (k < 0) return -1;
    if (!flags.excluded(k)) return k;
    return flags.runStart(k, size) - 1;
  }

  /** First row of the excluded run containing i (-1 when row i is visible or out of range). */
  public static int runStart(boolean[] excluded, int i, int size) {
    return runStart(RowFlags.of(excluded, null, null, null), i, size);
  }

  /** First row of the excluded run containing i (-1 when row i is visible or out of range). */
  public static int runStart(RowFlags flags, int i, int size) {
    if (i < 0 || i >= size || !flags.excluded(i)) return -1;
    return flags.runStart(i, size);
  }

  /** Last row of the excluded run containing i (-1 when row i is visible or out of range). */
  public static int runEnd(boolean[] excluded, int i, int size) {
    return runEnd(RowFlags.of(excluded, null, null, null), i, size);
  }

  /** Last row of the excluded run containing i (-1 when row i is visible or out of range). */
  public static int runEnd(RowFlags flags, int i, int size) {
    if (i < 0 || i >= size || !flags.excluded(i)) return -1;
    return flags.runEnd(i, size);
  }

  /** Buffer index of the page-th visible data row from topLine. */
  public static int lastVisibleRow(boolean[] excluded, int topLine, int pageCap, int size) {
    return lastVisibleRow(RowFlags.of(excluded, null, null, null), topLine, pageCap, size);
  }

  /** Buffer index of the page-th visible data row from topLine. */
  public static int lastVisibleRow(RowFlags flags, int topLine, int pageCap, int size) {
    int r = nextData(flags, topLine, size);
    for (int seen = 1; seen < Math.max(1, pageCap); seen++) {
      int n = nextData(flags, r + 1, size);
      if (n >= size) break;
      r = n;
    }
    return r;
  }

  /**
   * Screen window from buffer topLine: DATA rows and GAP placeholders up to
   * {@code rows} screen rows (top marker consumes one when shown).
   */
  public static Win window(int topLine, int rows, int size, boolean[] excluded) {
    return window(topLine, rows, size, excluded, null, null);
  }

  /**
   * Screen window from buffer topLine: DATA rows and GAP placeholders up to
   * {@code rows} screen rows (top marker consumes one when shown). The row flags
   * are read on demand, so the cost depends on the rows on screen, not on the
   * size of the file.
   */
  public static Win window(int topLine, int rows, int size, RowFlags flags) {
    return window(topLine, rows, size, flags, flags, flags, flags, flags, flags,
        mvsedit.model.HexMode.OFF);
  }

  /** The window with the row flags and the hexadecimal display mode. */
  public static Win window(int topLine, int rows, int size, RowFlags flags,
      mvsedit.model.HexMode mode) {
    return window(topLine, rows, size, flags, flags, flags, flags, flags, flags, mode);
  }

  /**
   * As {@link #window(int,int,int,boolean[])}, but weaves a virtual ruler row
   * before every data line flagged in {@code rulerAbove}. A ruler and its line
   * are drawn together or not at all, so every painted ruler is always followed
   * by its data row (cursor/scroll stay consistent).
   */
  public static Win window(int topLine, int rows, int size, boolean[] excluded, boolean[] rulerAbove) {
    return window(topLine, rows, size, excluded, rulerAbove, null);
  }

  /**
   * As above, plus HX/HXX: a record flagged in {@code hex} is displayed as three
   * screen rows (the record itself, then its high-nibble and low-nibble rows).
   * The three rows are added together or not at all, so a hex record is never
   * cut in half by the bottom of the panel.
   */
  public static Win window(int topLine, int rows, int size, boolean[] excluded,
      boolean[] rulerAbove, boolean[] hex) {
    return window(topLine, rows, size, excluded, rulerAbove, hex, null);
  }

  /**
   * As above, plus the BOUNDS line command: a record flagged in {@code bnds}
   * is preceded by a virtual {@code =BNDS>} row (the boundary definition line)
   * showing the {@code <} and {@code >} markers on the current bound columns. The virtual
   * row and its line are drawn together or not at all.
   */
  public static Win window(int topLine, int rows, int size, boolean[] excluded,
      boolean[] rulerAbove, boolean[] hex, boolean[] bndsAbove) {
    return window(topLine, rows, size, excluded, rulerAbove, hex, bndsAbove, null);
  }

  /**
   * As above, plus the TABS line command: a record flagged in {@code tabsAbove}
   * is preceded by the virtual {@code =TABS>} tab-definition row. The virtual
   * row and its line are drawn together or not at all.
   */
  public static Win window(int topLine, int rows, int size, boolean[] excluded,
      boolean[] rulerAbove, boolean[] hex, boolean[] bndsAbove, boolean[] tabsAbove) {
    return window(topLine, rows, size, excluded, rulerAbove, hex, bndsAbove, tabsAbove, null);
  }

  /**
   * As above, plus the MASK line command: a record flagged in {@code maskAbove}
   * is preceded by the virtual {@code =MASK>} mask row. The virtual row and its
   * line are drawn together or not at all.
   */
  public static Win window(int topLine, int rows, int size, boolean[] excluded,
      boolean[] rulerAbove, boolean[] hex, boolean[] bndsAbove, boolean[] tabsAbove,
      boolean[] maskAbove) {
    return window(topLine, rows, size,
        RowFlags.of(excluded, rulerAbove, hex, bndsAbove, tabsAbove, maskAbove),
        mvsedit.model.HexMode.OFF);
  }

  /**
   * The window with the row flags read on demand (one source for the excluded,
   * ruler, hex, bounds and tabs flags) and the hexadecimal display mode.
   */
  public static Win window(int topLine, int rows, int size, RowFlags excluded,
      RowFlags rulerAbove, RowFlags hex, RowFlags bndsAbove) {
    return window(topLine, rows, size, excluded, rulerAbove, hex, bndsAbove, null,
        mvsedit.model.HexMode.OFF);
  }

  /**
   * The window with the hexadecimal display mode: when it is on, EVERY data row
   * is shown in hexadecimal (the record, its two hexadecimal rows and the dashed
   * rule that closes the block). A row flagged by HX/HXX is shown in
   * hexadecimal too, in the vertical format.
   */
  public static Win window(int topLine, int rows, int size, RowFlags excluded,
      RowFlags rulerAbove, RowFlags hex, RowFlags bndsAbove, mvsedit.model.HexMode mode) {
    return window(topLine, rows, size, excluded, rulerAbove, hex, bndsAbove, null, mode);
  }

  /**
   * The full window: excluded runs, virtual {@code =COLS>}, {@code =BNDS>},
   * {@code =TABS>} and {@code =MASK>} rows (in this order, above their line)
   * and the hexadecimal display mode.
   */
  public static Win window(int topLine, int rows, int size, RowFlags excluded,
      RowFlags rulerAbove, RowFlags hex, RowFlags bndsAbove, RowFlags tabsAbove,
      mvsedit.model.HexMode mode) {
    return window(topLine, rows, size, excluded, rulerAbove, hex, bndsAbove, tabsAbove, null, mode);
  }

  /** As above, with the HIDE display mode. */
  public static Win window(int topLine, int rows, int size, RowFlags excluded,
      mvsedit.model.HexMode mode, boolean hideGaps) {
    return window(topLine, rows, size, excluded, excluded, excluded, excluded, excluded,
        excluded, mode, hideGaps);
  }

  /** As above, with the virtual {@code =MASK>} mask row. */
  public static Win window(int topLine, int rows, int size, RowFlags excluded,
      RowFlags rulerAbove, RowFlags hex, RowFlags bndsAbove, RowFlags tabsAbove,
      RowFlags maskAbove, mvsedit.model.HexMode mode) {
    return window(topLine, rows, size, excluded, rulerAbove, hex, bndsAbove, tabsAbove,
        maskAbove, mode, false);
  }

  /**
   * As above, with the HIDE display mode: when {@code hideGaps} is true the
   * excluded runs produce no placeholder row at all, so the hidden rows are
   * skipped and the screen capacity is filled with the following visible rows.
   */
  public static Win window(int topLine, int rows, int size, RowFlags excluded,
      RowFlags rulerAbove, RowFlags hex, RowFlags bndsAbove, RowFlags tabsAbove,
      RowFlags maskAbove, mvsedit.model.HexMode mode, boolean hideGaps) {
    RowFlags noTabs = RowFlags.NONE;
    RowFlags tabsAt = tabsAbove == null ? noTabs : tabsAbove;
    RowFlags maskAt = maskAbove == null ? noTabs : maskAbove;
    boolean top = topLine <= 0;
    int capacity = Math.max(0, rows - (top ? 1 : 0));
    List<Item> items = new ArrayList<>();
    int i = Math.max(0, topLine);
    int lead = i;
    int run = i < size && excluded.excluded(i) ? excluded.runEnd(i, size) - i + 1 : 0;
    i += run; // leading hidden run collapses too
    if (run > 0 && !hideGaps && items.size() < capacity) items.add(Item.gap(lead, run));
    while (i < size) {
      boolean ruler = rulerAbove != null && rulerAbove.rulerAbove(i);
      boolean bndsRow = bndsAbove != null && bndsAbove.bndsAbove(i);
      boolean tabsRow = tabsAt.tabsAbove(i);
      boolean maskRow = maskAt.maskAbove(i);
      boolean hexLine = (mode != null && mode.isOn()) || (hex != null && hex.hex(i));
      // a hexadecimal record costs three screen rows: the record and its two
      // hexadecimal rows (the block is closed by a thin graphic rule, not by a
      // text row)
      int group = (ruler ? 1 : 0) + (bndsRow ? 1 : 0) + (tabsRow ? 1 : 0)
          + (maskRow ? 1 : 0) + (hexLine ? 3 : 1);
      if (items.size() + group > capacity) break; // the whole group must fit
      if (ruler) items.add(Item.ruler(i));
      if (bndsRow) items.add(Item.bnds(i));
      if (tabsRow) items.add(Item.tabs(i));
      if (maskRow) items.add(Item.mask(i));
      items.add(Item.data(i));
      if (hexLine) {
        items.add(Item.hexPart(i, 1));
        items.add(Item.hexPart(i, 2));
      }
      i++;
      int hStart = i;
      int hidden = i < size && excluded.excluded(i) ? excluded.runEnd(i, size) - i + 1 : 0;
      i += hidden;
      if (hidden > 0 && !hideGaps) {
        if (items.size() < capacity) items.add(Item.gap(hStart, hidden));
        else break; // no room for the placeholder: stop at the data row
      }
    }
    boolean endReached = i >= size;
    boolean showBottom = endReached && (items.size() + (top ? 1 : 0) + 1 <= rows);
    return new Win(top, items, showBottom, endReached);
  }

  /** The window the paint builds for this buffer (flags and display modes). */
  public static Win windowFor(mvsedit.model.Buffer b, int topLine, int capacity) {
    if (b == null) {
      return window(topLine, capacity, 0, RowFlags.NONE, mvsedit.model.HexMode.OFF, false);
    }
    return window(topLine, capacity, b.size(), RowFlags.of(b),
        b.getProfile().hexMode, b.getProfile().hideExcluded);
  }

  /** Red 6-cell prefix of a placeholder row ("- - - "). */
  public static String placeholderPrefix() { return "- - - "; }

  /**
   * HIDE display mode: true when the line-number field of the data row
   * {@code row} must be underlined because a hidden run starts right below it.
   * The excluded run has no placeholder row, so the underline is the only
   * indication that part of the data is not displayed.
   */
  public static boolean underlinesLineNumber(RowFlags excluded, int row, int size, boolean hide) {
    return hide && excluded != null && row >= 0 && row + 1 < size && excluded.excluded(row + 1);
  }

  /**
   * HIDE display mode: true when the excluded run starts at the very first row,
   * so there is no preceding data line: the Top of Data marker carries the
   * underline instead.
   */
  public static boolean underlinesTopMarker(RowFlags excluded, int size, boolean hide) {
    return hide && excluded != null && size > 0 && excluded.excluded(0);
  }

  /**
   * Index (in the window items) of the painted DATA row {@code row}, or -1 when
   * it is not in the window. Only the real data rows count: the virtual
   * =COLS&gt;/=BNDS&gt; rows carry the row of the line they belong to, so a
   * naive scan would find them first and draw the caret one row too high.
   */
  public static int dataRowIndex(Win win, int row) {
    if (win == null) return -1;
    for (int k = 0; k < win.items.size(); k++) {
      Item it = win.items.get(k);
      if (it.isData() && it.row == row) return k;
    }
    return -1;
  }

  /**
   * Top line that makes {@code target} visible without touching the view when
   * it is already on screen. When the row is below the last painted row the
   * text scrolls up one visible data row at a time: hidden runs and the
   * virtual {@code =COLS>}/{@code =BNDS>}/{@code =TABS>}/{@code =MASK>} rows
   * (plus the hex rows) are accounted for by {@link #window}, so the test is
   * on real screen rows, not on buffer indexes. A row above the window becomes
   * the first line, as in the old behaviour.
   */
  public static int revealTop(int topLine, int target, int rows, int size,
      RowFlags flags, mvsedit.model.HexMode mode, boolean hideGaps) {
    if (size <= 0) return 0;
    int t = Math.max(0, Math.min(size - 1, topLine));
    int goal = Math.max(0, Math.min(size - 1, target));
    if (goal < t) return goal; // sopra la finestra: la riga diventa la prima
    for (int guard = 0; guard <= size; guard++) {
      Win win = window(t, rows, size, flags, mode, hideGaps);
      if (dataRowIndex(win, goal) >= 0) return t;
      if (t >= goal) return t; // riga nascosta: non c'e' nulla da mostrare
      // un salto lontano (LOCATE, comando di riga) non deve costruire la
      // finestra una riga per volta: la riga va in cima. Il passo singolo
      // resta per l'insert, dove la riga nuova e' subito sotto il cursore.
      if (goal - t > Math.max(1, rows) * 2) return goal;
      // una sola riga VISIBILE per volta: le righe escluse non consumano scroll
      int next = nextData(flags, t + 1, size);
      t = Math.min(goal, Math.max(t + 1, next));
    }
    return t;
  }

  /**
   * White placeholder text (data width): dashes with "N Line(s) not Displayed"
   * centered. Pure (paint only draws it).
   */
  public static String placeholderText(int n, int width) {
    int w = Math.max(1, width);
    StringBuilder sb = new StringBuilder();
    while (sb.length() < w) sb.append(sb.length() % 2 == 0 ? "-" : " ");
    String msg = n + " Line(s) not Displayed";
    if (msg.length() >= w) return msg.substring(0, w);
    int at = Math.max(0, (w - msg.length()) / 2);
    // land on an even cell: the fill puts a SPACE on every odd cell, so a dash
    // can never sit glued in front of the number ("-3 Line(s)" would read as a
    // negative number). The one-cell shift keeps the message centered enough.
    if (at % 2 != 0) at--;
    for (int k = 0; k < msg.length(); k++) sb.setCharAt(at + k, msg.charAt(k));
    return sb.toString();
  }
}
