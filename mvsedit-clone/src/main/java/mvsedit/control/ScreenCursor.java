package mvsedit.control;

import mvsedit.view.CmdRow;
import mvsedit.view.ScreenGrid;
import mvsedit.view.VisibleLines;

/**
 * Pure 3270 cursor model: arrows and TAB move the cursor, never the text
 * (only F7/F8/F10/F11 scroll, via ScrollEngine). Headless-testable.
 *
 * Screen order top to bottom: TITLE, COMMAND row, data area
 * ([TOPMARK] + data rows + [BOTMARK]). The bottom status bar is outside the
 * screen (like the top menus): it is never a cursor stop.
 * The command row is one addressable row 0..cols-1 (labels included,
 * protected on write); DATA columns are screen columns: 0-5 prefix,
 * 6 gap (protected), 7+ data.
 */
public class ScreenCursor {
  public enum Area { TITLE, COMMAND, DATA, TOPMARK, BOTMARK, BELOW, RULER, PLACE, BNDS, TABS, MASK, HEX }

  /** Screen snapshot needed for moves (viewport is read-only here). */
  public static class View {
    public final int topLine, pageCap, dataWidth, size, leftCol, visCols;
    public final boolean showTop, showBottom;
    public final int titleLen, cols;
    /** Spare blank rows below the bottom marker (0 when the marker is hidden). */
    public final int belowCap;
    /** The row flags, read on demand (excluded / ruler / boundary rows). */
    public final mvsedit.view.RowFlags flags;
    public final int firstVis, lastVis;
    /** First hidden row of every PAINTED placeholder ("n Line(s) not Displayed")
     *  row: each is an addressable cursor stop with a line-command field. */
    public final int[] gapRows;
    /** Hexadecimal display mode (HEX ON/VERT/DATA): its rows are cursor stops
     *  when the session is in HEX RW. */
    public final mvsedit.model.HexMode hexMode;
    /** Hexadecimal edit mode: only HEX RW makes the nibble rows addressable. */
    public final mvsedit.model.HexEdit hexEdit;

    public View(int topLine, int pageCap, int dataWidth, int size, int leftCol, int visCols,
        boolean showTop, boolean showBottom, int titleLen, int cols, int belowCap,
        boolean[] excluded, int firstVis, int lastVis) {
      this(topLine, pageCap, dataWidth, size, leftCol, visCols, showTop, showBottom,
          titleLen, cols, belowCap, excluded, firstVis, lastVis, null);
    }

    public View(int topLine, int pageCap, int dataWidth, int size, int leftCol, int visCols,
        boolean showTop, boolean showBottom, int titleLen, int cols, int belowCap,
        boolean[] excluded, int firstVis, int lastVis, boolean[] rulerAbove) {
      this(topLine, pageCap, dataWidth, size, leftCol, visCols, showTop, showBottom,
          titleLen, cols, belowCap, excluded, firstVis, lastVis, rulerAbove, null);
    }

    public View(int topLine, int pageCap, int dataWidth, int size, int leftCol, int visCols,
        boolean showTop, boolean showBottom, int titleLen, int cols, int belowCap,
        boolean[] excluded, int firstVis, int lastVis, boolean[] rulerAbove, int[] gapRows) {
      this(topLine, pageCap, dataWidth, size, leftCol, visCols, showTop, showBottom,
          titleLen, cols, belowCap, excluded, firstVis, lastVis, rulerAbove, gapRows, null);
    }

    /** Full snapshot: the =BNDS> boundary rows are addressable cursor stops. */
    public View(int topLine, int pageCap, int dataWidth, int size, int leftCol, int visCols,
        boolean showTop, boolean showBottom, int titleLen, int cols, int belowCap,
        boolean[] excluded, int firstVis, int lastVis, boolean[] rulerAbove, int[] gapRows,
        boolean[] bndsAbove) {
      this(topLine, pageCap, dataWidth, size, leftCol, visCols, showTop, showBottom,
          titleLen, cols, belowCap,
          mvsedit.view.RowFlags.of(excluded, rulerAbove, null, bndsAbove), firstVis, lastVis, gapRows);
    }

    /** Full snapshot with the row flags read on demand (no whole-buffer arrays). */
    public View(int topLine, int pageCap, int dataWidth, int size, int leftCol, int visCols,
        boolean showTop, boolean showBottom, int titleLen, int cols, int belowCap,
        mvsedit.view.RowFlags flags, int firstVis, int lastVis, int[] gapRows) {
      this(topLine, pageCap, dataWidth, size, leftCol, visCols, showTop, showBottom, titleLen,
          cols, belowCap, flags, firstVis, lastVis, gapRows, null, null);
    }

    /**
     * Full snapshot with the hexadecimal mode: in HEX RW the two nibble rows of
     * a record shown in the VERT format are addressable cursor stops (they are
     * protected, like every other read-only cell, in HEX RO and HEX DATA).
     */
    public View(int topLine, int pageCap, int dataWidth, int size, int leftCol, int visCols,
        boolean showTop, boolean showBottom, int titleLen, int cols, int belowCap,
        mvsedit.view.RowFlags flags, int firstVis, int lastVis, int[] gapRows,
        mvsedit.model.HexMode hexMode, mvsedit.model.HexEdit hexEdit) {
      this.topLine = topLine; this.pageCap = pageCap; this.dataWidth = dataWidth;
      this.size = size; this.leftCol = leftCol; this.visCols = visCols;
      this.showTop = showTop; this.showBottom = showBottom;
      this.titleLen = titleLen; this.cols = cols;
      this.belowCap = Math.max(0, belowCap);
      this.flags = flags == null ? mvsedit.view.RowFlags.NONE : flags;
      this.firstVis = firstVis;
      this.lastVis = lastVis;
      this.gapRows = gapRows == null ? new int[0] : gapRows;
      this.hexMode = hexMode == null ? mvsedit.model.HexMode.OFF : hexMode;
      this.hexEdit = hexEdit == null ? mvsedit.model.HexEdit.RO : hexEdit;
    }

    public boolean hasRuler(int row) {
      return flags.rulerAbove(row);
    }

    /** True when a virtual =BNDS> boundary row sits above {@code row}. */
    public boolean hasBnds(int row) {
      return flags.bndsAbove(row);
    }

    /** True when a virtual =TABS> tab-definition row sits above {@code row}. */
    public boolean hasTabs(int row) {
      return flags.tabsAbove(row);
    }

    /** True when a virtual =MASK> mask row sits above {@code row}. */
    public boolean hasMask(int row) {
      return flags.maskAbove(row);
    }

    /** First virtual row painted above {@code row} (ruler, then BNDS, then TABS,
     *  then MASK), or -1 when the row has none: the down/up moves must land on
     *  it first. */
    public int firstVirtual(int row) {
      if (hasRuler(row)) return 1;
      if (hasBnds(row)) return 2;
      if (hasTabs(row)) return 3;
      if (hasMask(row)) return 4;
      return -1;
    }

    /**
     * True when the record is painted with the two VERT nibble rows (HEX ON/VERT
     * or a record left in hex by HX/HXX). HEX DATA is not: its rows are one
     * continuous string, not aligned with the characters.
     */
    public boolean hexVert(int row) {
      if (hexMode == mvsedit.model.HexMode.DATA) return false;
      return hexMode == mvsedit.model.HexMode.VERT || flags.hex(row);
    }

    /** True when the nibble rows of {@code row} are addressable and editable (HEX RW). */
    public boolean hexEditable(int row) {
      return hexEdit.isReadWrite() && hexVert(row);
    }

    /** True when the placeholder of the run starting at {@code first} is painted. */
    public boolean hasGap(int first) {
      for (int g : gapRows) if (g == first) return true;
      return false;
    }

    /** First row of the painted placeholder ending right above {@code row} (-1 = none). */
    public int gapAbove(int row) {
      int hit = -1;
      for (int g : gapRows) {
        int e = VisibleLines.runEnd(flags, g, size);
        if (e >= 0 && e + 1 == row) hit = g; // the run above is contiguous with row
      }
      return hit;
    }

    /** First row of the painted placeholder starting right below {@code row} (-1 = none). */
    public int gapBelow(int row) {
      for (int g : gapRows) if (g == row + 1) return g;
      return -1;
    }

    public int firstVisible() { return firstVis; }
    public int lastVisible() { return lastVis; }
    /** True when at least one data row is painted in the current window. */
    public boolean hasVisibleData() { return firstVis < size; }
    /** Last addressable screen column (the last visible text cell). */
    public int maxScreenCol() { return ScreenGrid.DATA_X0 + Math.max(1, visCols) - 1; }
    /** Last caret column on the single-width command row. */
    public int rowMax() { return Math.max(0, cols - 1); }
  }

  private Area area;
  private int row; // DATA: buffer index
  private int col; // absolute screen/row column
  private int part = 1; // HEX: 1 = high nibbles, 2 = low nibbles

  private ScreenCursor(Area a, int r, int c) { area = a; row = r; col = Math.max(0, c); }

  public static ScreenCursor atTitle(int c) { return new ScreenCursor(Area.TITLE, 0, c); }
  public static ScreenCursor atCommand(int c) { return new ScreenCursor(Area.COMMAND, 0, c); }
  /** The prefix field: {@code pc} is the cell index (0-5), cols 2-7 of the screen. */
  public static ScreenCursor atPrefix(int row, int pc) {
    return new ScreenCursor(Area.DATA, row, ScreenGrid.prefixScreenCol(pc));
  }
  /** The separator (the blank between the prefix field and the text). */
  public static ScreenCursor atGap(int row) { return new ScreenCursor(Area.DATA, row, ScreenGrid.SEP_X0); }
  /** A text cell: {@code dc} is the 0-based column WITHIN THE VISIBLE WINDOW
   *  (0 = the first visible text cell, whatever the horizontal scroll is). The
   *  cursor works in screen columns: the file column is leftCol + dc. */
  public static ScreenCursor atData(int row, int dc) {
    return new ScreenCursor(Area.DATA, row, ScreenGrid.screenCol(dc));
  }
  public static ScreenCursor atTopMarker(int mc) {
    return new ScreenCursor(Area.TOPMARK, 0, ScreenGrid.addressableCol(mc));
  }
  public static ScreenCursor atBotMarker(int mc) {
    return new ScreenCursor(Area.BOTMARK, 0, ScreenGrid.addressableCol(mc));
  }
  /** Placeholder row of the excluded run starting at {@code firstRow}: writable
   *  line-command cells 0-5 (the message cells are protected). */
  public static ScreenCursor atPlace(int firstRow, int mc) { return new ScreenCursor(Area.PLACE, Math.max(0, firstRow), mc); }
  /** Blank row k (1-based) below the bottom marker: cursor stop, typing locks. */
  public static ScreenCursor atBelow(int k, int mc) { return new ScreenCursor(Area.BELOW, Math.max(1, k), mc); }
  /** Virtual =COLS&gt; ruler above data row {@code row}: protected cursor stop. */
  public static ScreenCursor atRuler(int row, int mc) { return new ScreenCursor(Area.RULER, Math.max(0, row), Math.max(0, mc)); }
  /** Virtual =BNDS&gt; boundary line above data row {@code row}: editable cursor
   *  stop ('&lt;' and '&gt;' move the bounds, the other characters are ignored). */
  public static ScreenCursor atBnds(int row, int mc) { return new ScreenCursor(Area.BNDS, Math.max(0, row), Math.max(0, mc)); }
  /** Virtual =TABS&gt; tab-definition line above data row {@code row}: the marks
   *  ({@code -}, {@code _}, {@code *}) are typed on it, like the =BNDS> markers. */
  public static ScreenCursor atTabs(int row, int mc) { return new ScreenCursor(Area.TABS, Math.max(0, row), Math.max(0, mc)); }
  /** Virtual =MASK&gt; mask line above data row {@code row}: the mask text is
   *  typed on it, like the tab marks on the =TABS&gt; row. */
  public static ScreenCursor atMask(int row, int mc) { return new ScreenCursor(Area.MASK, Math.max(0, row), Math.max(0, mc)); }
  /**
   * A nibble cell of a record shown in the VERT format (HEX RW): {@code part} 1
   * is the high-nibble row, 2 the low-nibble one; {@code dc} is the 0-based
   * column inside the visible window, like {@link #atData}.
   */
  public static ScreenCursor atHex(int row, int part, int dc) {
    ScreenCursor c = new ScreenCursor(Area.HEX, Math.max(0, row), ScreenGrid.screenCol(dc));
    c.part = part == 2 ? 2 : 1;
    return c;
  }

  public Area getArea() { return area; }
  public int getRow() { return row; }
  public int getCol() { return col; }
  /** HEX: 1 = the high-nibble row, 2 = the low-nibble row (0 elsewhere). */
  public int getPart() { return area == Area.HEX ? part : 0; }
  public boolean isPrefix() { return area == Area.DATA && ScreenGrid.isPrefix(col); }
  public boolean isGap() { return area == Area.DATA && ScreenGrid.isSeparator(col); }
  /** Cursor on the "n Line(s) not Displayed" placeholder row. */
  public boolean isPlace() { return area == Area.PLACE; }
  public int dataCol() { return col - ScreenGrid.DATA_X0; }

  /** Protected cells: the cursor may sit on them, but writing locks the keyboard (Esc unlocks).
   *  Marker rows are writable in the 6 prefix cells, protected from the gap on;
   *  the placeholder row is writable in its 6-cell line-command field;
   *  the virtual =COLS&gt; ruler row is fully protected;
   *  the virtual =BNDS&gt; boundary row accepts the two bound markers (the other
   *  characters are ignored, they never lock the keyboard);
   *  the virtual =TABS&gt; tab-definition row accepts the tab marks (the other
   *  characters are ignored, they never lock the keyboard);
   *  blank rows below the bottom marker are fully protected. */
  public boolean isProtected() {
    switch (area) {
      case TITLE: case BELOW: case RULER: return true;
      case BNDS: return false; // the bound markers are typed here
      case TABS: return false; // the tab marks are typed here
      case MASK: return false; // the mask text is typed here
      // a nibble cell exists only in HEX RW: it is a writable field (a digit
      // rebuilds the byte, a character that is not a digit is refused)
      case HEX: return false;
      // the marker/placeholder command field is at cols 2-7: writable there,
      // protected from the separator on
      case TOPMARK: case BOTMARK: case PLACE:
        return !ScreenGrid.isPrefix(col) && !ScreenGrid.isTapp(col);
      // in the data area the separator (col 8) and the tappo (col 1) are protected
      case DATA: return ScreenGrid.isSeparator(col) || ScreenGrid.isTapp(col);
      default: return false;
    }
  }

  private static int caret(int c, int len) { return Math.max(0, Math.min(Math.max(0, len), c)); }

  /** Area of the first virtual row above a line: 1 ruler, 2 BNDS, 3 TABS, 4 MASK. */
  private static Area virtualArea(int marker) {
    return marker == 1 ? Area.RULER : marker == 2 ? Area.BNDS : marker == 3 ? Area.TABS
        : marker == 4 ? Area.MASK : Area.DATA;
  }

  public void up(View v) {
    switch (area) {
      case TITLE:
        // wrap across the screen to the bottom of the data area
        if (v.showBottom) { area = Area.BOTMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.DATA; row = v.lastVisible(); col = Math.min(col, v.maxScreenCol()); }
        break;
      case COMMAND: area = Area.TITLE; col = caret(col, v.titleLen); break;
      case TOPMARK: area = Area.COMMAND; col = Math.min(col, v.rowMax()); break;
      case DATA: {
        // the virtual rows above the line (ruler, boundary, tabs, mask) are
        // stops: from the line up, mask comes first, then tabs, then the
        // boundary, then the ruler
        if (v.hasMask(row)) { area = Area.MASK; col = Math.min(col, v.maxScreenCol()); break; }
        if (v.hasTabs(row)) { area = Area.TABS; col = Math.min(col, v.maxScreenCol()); break; }
        if (v.hasBnds(row)) { area = Area.BNDS; col = Math.min(col, v.maxScreenCol()); break; }
        if (v.hasRuler(row)) { area = Area.RULER; col = Math.min(col, v.maxScreenCol()); break; }
        int g = v.gapAbove(row); // collapsed hidden run ending right above this row
        if (g >= 0) { area = Area.PLACE; row = g; col = Math.min(col, v.maxScreenCol()); break; }
        // HEX RW: the low-nibble row of the record above is the stop right above this line
        int p = VisibleLines.prevData(v.flags, row - 1, v.size);
        if (row > v.firstVisible() && p >= v.firstVisible() && v.hexEditable(p)) {
          area = Area.HEX; row = p; part = 2; col = Math.min(col, v.maxScreenCol()); break;
        }
        if (row > v.firstVisible())
          row = Math.max(v.firstVisible(), VisibleLines.prevData(v.flags, row - 1, v.size));
        else if (v.showTop) { area = Area.TOPMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.COMMAND; col = Math.min(col, v.rowMax()); }
        break;
      }
      case HEX: {
        if (part == 2) { part = 1; break; } // low nibbles -> high nibbles
        area = Area.DATA;                   // high nibbles -> the character row above
        col = Math.min(col, v.maxScreenCol());
        break;
      }
      case PLACE: {
        // row = first hidden row of the run: the visible row above it is in the window
        if (row > v.topLine) { area = Area.DATA; row = row - 1; col = Math.min(col, v.maxScreenCol()); }
        else if (v.showTop) { area = Area.TOPMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.COMMAND; col = Math.min(col, v.rowMax()); }
        break;
      }
      case RULER:
        if (row > v.firstVisible()) {
          area = Area.DATA;
          row = Math.max(v.firstVisible(), VisibleLines.prevData(v.flags, row - 1, v.size));
          col = Math.min(col, v.maxScreenCol());
        }
        else if (v.showTop) { area = Area.TOPMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.COMMAND; col = Math.min(col, v.rowMax()); }
        break;
      case BNDS: // the boundary line sits below the ruler and above the tabs row
        if (v.hasRuler(row)) { area = Area.RULER; col = Math.min(col, v.maxScreenCol()); break; }
        if (row > v.firstVisible()) {
          area = Area.DATA;
          row = Math.max(v.firstVisible(), VisibleLines.prevData(v.flags, row - 1, v.size));
          col = Math.min(col, v.maxScreenCol());
        }
        else if (v.showTop) { area = Area.TOPMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.COMMAND; col = Math.min(col, v.rowMax()); }
        break;
      case TABS: // the tabs row sits above its own line, below the boundary/ruler
        if (v.hasBnds(row)) { area = Area.BNDS; col = Math.min(col, v.maxScreenCol()); break; }
        if (v.hasRuler(row)) { area = Area.RULER; col = Math.min(col, v.maxScreenCol()); break; }
        if (row > v.firstVisible()) {
          area = Area.DATA;
          row = Math.max(v.firstVisible(), VisibleLines.prevData(v.flags, row - 1, v.size));
          col = Math.min(col, v.maxScreenCol());
        }
        else if (v.showTop) { area = Area.TOPMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.COMMAND; col = Math.min(col, v.rowMax()); }
        break;
      case MASK: // the mask row sits just above its own line, below the tabs row
        if (v.hasTabs(row)) { area = Area.TABS; col = Math.min(col, v.maxScreenCol()); break; }
        if (v.hasBnds(row)) { area = Area.BNDS; col = Math.min(col, v.maxScreenCol()); break; }
        if (v.hasRuler(row)) { area = Area.RULER; col = Math.min(col, v.maxScreenCol()); break; }
        if (row > v.firstVisible()) {
          area = Area.DATA;
          row = Math.max(v.firstVisible(), VisibleLines.prevData(v.flags, row - 1, v.size));
          col = Math.min(col, v.maxScreenCol());
        }
        else if (v.showTop) { area = Area.TOPMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.COMMAND; col = Math.min(col, v.rowMax()); }
        break;
      case BOTMARK:
        if (v.size <= 0) { // empty file: the two markers are adjacent
          if (v.showTop) { area = Area.TOPMARK; col = Math.min(col, v.maxScreenCol()); }
          else { area = Area.COMMAND; col = Math.min(col, v.rowMax()); }
          break;
        }
        if (!v.hasVisibleData()) { // nothing above the marker is painted
          if (v.showTop) { area = Area.TOPMARK; col = Math.min(col, v.maxScreenCol()); }
          else { area = Area.COMMAND; col = Math.min(col, v.rowMax()); }
          break;
        }
        area = Area.DATA; row = v.size - 1; col = Math.min(col, v.maxScreenCol()); break;
      case BELOW:
        if (row > 1) row--;
        else { area = Area.BOTMARK; col = Math.min(col, v.maxScreenCol()); }
        break;
    }
  }

  public void down(View v) {
    switch (area) {
      case TITLE: area = Area.COMMAND; col = Math.min(col, v.rowMax()); break;
      case COMMAND:
        if (v.showTop) { area = Area.TOPMARK; col = Math.min(col, v.maxScreenCol()); }
        else if (v.hasGap(v.topLine)) { // leading placeholder under the command row
          area = Area.PLACE; row = v.topLine; col = Math.min(col, v.maxScreenCol());
        }
        else if (!v.hasVisibleData()) { // only Bottom of Data (or nothing) is drawn
          if (v.showBottom) { area = Area.BOTMARK; col = Math.min(col, v.maxScreenCol()); }
          else { area = Area.TITLE; col = caret(col, v.titleLen); }
        }
        else {
          int m = v.firstVirtual(v.firstVisible());
          area = virtualArea(m); row = v.firstVisible(); col = Math.min(col, v.maxScreenCol());
        }
        break;
      case TOPMARK:
        if (v.size <= 0) { // empty file: top marker -> bottom marker
          if (v.showBottom) { area = Area.BOTMARK; col = Math.min(col, v.maxScreenCol()); }
          else { area = Area.TITLE; col = caret(col, v.titleLen); }
          break;
        }
        if (v.hasGap(v.topLine)) { // the window opens on a collapsed hidden run
          area = Area.PLACE; row = v.topLine; col = Math.min(col, v.maxScreenCol());
        }
        else if (!v.hasVisibleData()) { // no data row between the two markers
          if (v.showBottom) { area = Area.BOTMARK; col = Math.min(col, v.maxScreenCol()); }
          else { area = Area.TITLE; col = caret(col, v.titleLen); }
        }
        else {
          int m = v.firstVirtual(v.firstVisible());
          area = virtualArea(m); row = v.firstVisible(); col = Math.min(col, v.maxScreenCol());
        }
        break;
      case DATA: {
        // HEX RW: the high-nibble row of this record comes first
        if (v.hexEditable(row)) { area = Area.HEX; part = 1; col = Math.min(col, v.maxScreenCol()); break; }
        int g = v.gapBelow(row); // collapsed hidden run starting right below this row
        if (g >= 0) { area = Area.PLACE; row = g; col = Math.min(col, v.maxScreenCol()); break; }
        if (row < v.lastVisible()) {
          int n = Math.min(v.lastVisible(), VisibleLines.nextData(v.flags, row + 1, v.size));
          int m = v.firstVirtual(n);
          if (m > 0) { area = virtualArea(m); row = n; col = Math.min(col, v.maxScreenCol()); }
          else { area = Area.DATA; row = n; }
        }
        // leaving the last file row lands on the bottom marker when shown
        else if (v.showBottom) { area = Area.BOTMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.TITLE; col = caret(col, v.titleLen); }
        break;
      }
      case HEX: {
        if (part == 1) { part = 2; break; } // high nibbles -> low nibbles
        // low nibbles -> the next visible record (its ruler/boundary row first)
        if (row < v.lastVisible()) {
          int n = Math.min(v.lastVisible(), VisibleLines.nextData(v.flags, row + 1, v.size));
          int m = v.firstVirtual(n);
          if (m > 0) { area = virtualArea(m); row = n; col = Math.min(col, v.maxScreenCol()); }
          else { area = Area.DATA; row = n; col = Math.min(col, v.maxScreenCol()); }
        }
        else if (v.showBottom) { area = Area.BOTMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.TITLE; col = caret(col, v.titleLen); }
        break;
      }
      case PLACE: {
        int end = VisibleLines.runEnd(v.flags, row, v.size);
        int n = VisibleLines.nextData(v.flags, (end < 0 ? row : end) + 1, v.size);
        if (n < v.size && n <= v.lastVisible()) {
          int m = v.firstVirtual(n);
          area = virtualArea(m);
          row = n;
          col = Math.min(col, v.maxScreenCol());
        }
        else if (v.showBottom) { area = Area.BOTMARK; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.TITLE; col = caret(col, v.titleLen); }
        break;
      }
      case RULER:
        if (v.hasBnds(row)) { area = Area.BNDS; col = Math.min(col, v.maxScreenCol()); break; }
        if (v.hasTabs(row)) { area = Area.TABS; col = Math.min(col, v.maxScreenCol()); break; }
        if (v.hasMask(row)) { area = Area.MASK; col = Math.min(col, v.maxScreenCol()); break; }
        area = Area.DATA; col = Math.min(col, v.maxScreenCol()); // the ruler's own line, below it
        break;
      case BNDS:
        if (v.hasTabs(row)) { area = Area.TABS; col = Math.min(col, v.maxScreenCol()); break; }
        if (v.hasMask(row)) { area = Area.MASK; col = Math.min(col, v.maxScreenCol()); break; }
        area = Area.DATA; col = Math.min(col, v.maxScreenCol()); // the boundary line's own line, below it
        break;
      case TABS:
        if (v.hasMask(row)) { area = Area.MASK; col = Math.min(col, v.maxScreenCol()); break; }
        area = Area.DATA; col = Math.min(col, v.maxScreenCol()); // the tab row's own line, below it
        break;
      case MASK:
        area = Area.DATA; col = Math.min(col, v.maxScreenCol()); // the mask row's own line, below it
        break;
      case BOTMARK:
        if (v.belowCap > 0) { area = Area.BELOW; row = 1; col = Math.min(col, v.maxScreenCol()); }
        else { area = Area.TITLE; col = caret(col, v.titleLen); }
        break;
      case BELOW:
        if (row < v.belowCap) row++;
        else { area = Area.TITLE; col = caret(col, v.titleLen); }
        break;
    }
  }

  public void left(View v) {
    switch (area) {
      case TITLE: col = col > 0 ? col - 1 : Math.max(0, v.titleLen); break;
      case COMMAND: col = col > 0 ? col - 1 : v.rowMax(); break;
      case DATA: case TOPMARK: case BOTMARK: case BELOW: case RULER: case PLACE: case BNDS: case TABS: case MASK:
        // the technical blank (col 1) is not addressable: the cursor stops at
        // the first prefix cell and wraps to the right edge from there
        if (col > ScreenGrid.PREFIX_X0) col = col - 1;
        else if (col == ScreenGrid.PREFIX_X0) col = v.maxScreenCol();
        else col = v.maxScreenCol();
        break;
      case HEX:
        // the nibble rows have no prefix area: the cells are the text columns
        col = col > ScreenGrid.DATA_X0 ? col - 1 : v.maxScreenCol();
        break;
    }
  }

  public void right(View v) {
    switch (area) {
      case TITLE: col = col < Math.max(0, v.titleLen) ? col + 1 : 0; break;
      case COMMAND: col = col < v.rowMax() ? col + 1 : 0; break;
      case DATA: case TOPMARK: case BOTMARK: case BELOW: case RULER: case PLACE: case BNDS: case TABS: case MASK:
        // the wrap goes to the first prefix cell, never to the technical blank
        col = col < v.maxScreenCol() ? col + 1 : ScreenGrid.PREFIX_X0;
        break;
      case HEX:
        // no prefix area here: the wrap stays inside the text columns
        col = col < v.maxScreenCol() ? col + 1 : ScreenGrid.DATA_X0;
        break;
    }
  }

  /**
   * NEWLINE (the mainframe Enter of the data area): the cursor goes to the
   * first character of the PREFIX area of the row below the current one; on
   * the last row it goes back to the command line; from the command line it
   * goes to the first prefix area (the first data row).
   *
   * <p>Pure and headless-testable: the same call works for the 3270 rows and
   * for the placeholders (a collapsed excluded run) and the markers.
   */
  public void newLine(View v) {
    if (area == Area.HEX) area = Area.DATA; // NEWLINE of the character row
    switch (area) {
      case COMMAND:
        // command line -> the first prefix area of the first data row
        if (v.size <= 0) { area = Area.TOPMARK; col = ScreenGrid.PREFIX_X0; break; }
        if (v.hasGap(v.topLine)) { area = Area.PLACE; row = v.topLine; col = ScreenGrid.PREFIX_X0; break; }
        if (!v.hasVisibleData()) { // only Bottom of Data (or nothing) is drawn
          if (v.showBottom) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; }
          else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
          break;
        }
        { int m = v.firstVirtual(v.firstVisible());
          area = virtualArea(m); row = v.firstVisible(); col = ScreenGrid.PREFIX_X0; } // the first prefix cell (col 2)
        break;
      case TITLE:
        area = Area.COMMAND; col = CmdRow.cmdStart(); break;
      case DATA: {
        int n = VisibleLines.nextData(v.flags, row + 1, v.size);
        if (n < v.size) {
          // the next data row: its first virtual row (if any), then its prefix
          area = virtualArea(v.firstVirtual(n)); row = n; col = ScreenGrid.PREFIX_X0;
        } else if (v.showBottom) {
          area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0;
        } else {
          area = Area.COMMAND; col = CmdRow.cmdStart();
        }
        break;
      }
      case PLACE: {
        // a collapsed excluded run: the next visible row below it
        int end = VisibleLines.runEnd(v.flags, row, v.size);
        int n = VisibleLines.nextData(v.flags, (end < 0 ? row : end) + 1, v.size);
        if (n < v.size) {
          area = virtualArea(v.firstVirtual(n)); row = n; col = ScreenGrid.PREFIX_X0;
        } else if (v.showBottom) {
          area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0;
        } else {
          area = Area.COMMAND; col = CmdRow.cmdStart();
        }
        break;
      }
      case RULER:
        // the ruler belongs to the row below it: its next virtual row, then the line
        if (row < v.size) {
          if (v.hasBnds(row)) { area = Area.BNDS; row = row; }
          else if (v.hasTabs(row)) { area = Area.TABS; row = row; }
          else if (v.hasMask(row)) { area = Area.MASK; row = row; }
          else { area = Area.DATA; row = row; }
          col = ScreenGrid.PREFIX_X0;
        }
        else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
        break;
      case BNDS:
        // the boundary line belongs to the row below it: tabs, mask, then the line
        if (row < v.size) {
          area = v.hasTabs(row) ? Area.TABS : v.hasMask(row) ? Area.MASK : Area.DATA;
          row = row; col = ScreenGrid.PREFIX_X0;
        }
        else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
        break;
      case TABS:
        // the tab-definition line belongs to the row below it: mask, then the line
        if (row < v.size) {
          area = v.hasMask(row) ? Area.MASK : Area.DATA;
          row = row; col = ScreenGrid.PREFIX_X0;
        }
        else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
        break;
      case MASK:
        // the mask line belongs to the row below it
        if (row < v.size) { area = Area.DATA; row = row; col = ScreenGrid.PREFIX_X0; }
        else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
        break;
      case TOPMARK:
        if (v.size <= 0) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; break; }
        if (v.hasGap(v.topLine)) { area = Area.PLACE; row = v.topLine; col = ScreenGrid.PREFIX_X0; }
        else if (!v.hasVisibleData()) { // no data row between the two markers
          if (v.showBottom) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; }
          else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
        }
        else { area = virtualArea(v.firstVirtual(v.firstVisible())); row = v.firstVisible(); col = ScreenGrid.PREFIX_X0; }
        break;
      case BOTMARK:
        // last row of the data: back to the command line
        area = Area.COMMAND; col = CmdRow.cmdStart(); break;
      case BELOW:
        area = Area.COMMAND; col = CmdRow.cmdStart(); break;
    }
  }

  /** TAB chain: command -> scroll -> first marker -> data row by row, then the
   *  bottom marker (when shown) and back to the command line. Stays in viewport.
   *  The nibble rows of HEX RW are skipped: TAB treats them as their record. */
  public void tab(View v) {
    if (area == Area.HEX) area = Area.DATA; // the TAB rule of the character row
    switch (area) {
      case COMMAND:
        if (col >= CmdRow.scrollStart(v.cols)) firstMarker(v); // scroll -> first marker
        else col = CmdRow.scrollStart(v.cols); // command -> scroll
        break;
      case DATA: {
        int g = v.gapBelow(row); // text -> placeholder below (next stop), else next row
        if (col < ScreenGrid.DATA_X0) col = ScreenGrid.screenCol(0); // prefix/separator -> data home, same row
        else if (g >= 0) { area = Area.PLACE; row = g; col = ScreenGrid.PREFIX_X0; }
        else if (row < v.lastVisible()) {
          row = Math.min(v.lastVisible(), VisibleLines.nextData(v.flags, row + 1, v.size));
          col = ScreenGrid.PREFIX_X0; // text -> next visible prefix
        }
        else if (v.showBottom) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; } // last row -> bottom marker
        else { area = Area.COMMAND; col = CmdRow.cmdStart(); } // ...else command line
        break;
      }
      case PLACE: {
        int end = VisibleLines.runEnd(v.flags, row, v.size);
        int n = VisibleLines.nextData(v.flags, (end < 0 ? row : end) + 1, v.size);
        if (n < v.size && n <= v.lastVisible()) { area = Area.DATA; row = n; col = ScreenGrid.PREFIX_X0; }
        else if (v.showBottom) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; }
        else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
        break;
      }
      case TOPMARK:
        if (v.size <= 0) { // empty file: marker -> marker -> command line
          if (v.showBottom) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; }
          else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
          break;
        }
        if (v.hasGap(v.topLine)) { area = Area.PLACE; row = v.topLine; col = ScreenGrid.PREFIX_X0; } // marker -> placeholder below
        else if (!v.hasVisibleData()) { // no data row between the two markers
          if (v.showBottom) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; }
          else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
        }
        else { area = Area.DATA; row = v.firstVisible(); col = ScreenGrid.PREFIX_X0; } // top marker -> next marker
        break;
      case RULER:
        area = Area.DATA; col = ScreenGrid.PREFIX_X0; break; // protected ruler is skipped: to its line's prefix
      case BNDS:
        area = Area.DATA; col = ScreenGrid.PREFIX_X0; break; // the boundary line: to its line's prefix
      case TABS:
        area = Area.DATA; col = ScreenGrid.PREFIX_X0; break; // the tab row: to its line's prefix
      case MASK:
        area = Area.DATA; col = ScreenGrid.PREFIX_X0; break; // the mask row: to its line's prefix
      case BOTMARK:
        area = Area.COMMAND; col = CmdRow.cmdStart(); break; // bottom marker -> command line
      default: area = Area.COMMAND; col = CmdRow.cmdStart(); break;
    }
  }

  /** First marker stop: top marker when shown, else the first data-row prefix
   *  (or the leading placeholder when the window opens on one). */
  private void firstMarker(View v) {
    if (v.showTop) { area = Area.TOPMARK; col = ScreenGrid.PREFIX_X0; }
    else if (v.hasGap(v.topLine)) { area = Area.PLACE; row = v.topLine; col = ScreenGrid.PREFIX_X0; }
    else if (!v.hasVisibleData()) {
      // only the Bottom of Data marker (or nothing) is painted: no data row
      // can take the caret
      if (v.showBottom) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; }
      else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
    }
    else { area = Area.DATA; row = v.firstVisible(); col = ScreenGrid.PREFIX_X0; }
  }

  public void shiftTab(View v) {
    if (area == Area.HEX) area = Area.DATA; // the nibble rows belong to their record
    switch (area) {
      case COMMAND:
        if (v.size <= 0) { // empty file: back to the bottom marker when shown
          if (v.showBottom) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; }
          break;
        }
        if (!v.hasVisibleData()) { // only Bottom of Data (or nothing) is drawn
          if (v.showBottom) { area = Area.BOTMARK; col = ScreenGrid.PREFIX_X0; }
          else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
          break;
        }
        area = Area.DATA; row = v.lastVisible(); col = ScreenGrid.screenCol(0); break;
      case DATA: {
        if (col >= ScreenGrid.DATA_X0) { col = ScreenGrid.PREFIX_X0; break; } // data -> prefix, same row
        int g = v.gapAbove(row); // prefix -> placeholder above (previous stop)
        if (g >= 0) { area = Area.PLACE; row = g; col = 5; }
        else if (row > v.firstVisible()) {
          row = Math.max(v.firstVisible(), VisibleLines.prevData(v.flags, row - 1, v.size));
          col = ScreenGrid.screenCol(0); // -> previous visible data
        }
        else { area = Area.COMMAND; col = CmdRow.cmdStart(); } // -> command input
        break;
      }
      case PLACE:
        if (col > ScreenGrid.PREFIX_X0 + ScreenGrid.PREFIX_W - 1) col = ScreenGrid.PREFIX_X0; // message cells -> the line-command field
        else if (row > v.topLine) { area = Area.DATA; row = row - 1; col = ScreenGrid.screenCol(0); }
        else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
        break;
      case RULER: case BNDS: case TABS: case MASK:
        if (row > v.firstVisible()) {
          area = Area.DATA;
          row = Math.max(v.firstVisible(), VisibleLines.prevData(v.flags, row - 1, v.size));
          col = ScreenGrid.screenCol(0); // -> previous visible data
        }
        else { area = Area.COMMAND; col = CmdRow.cmdStart(); }
        break;
      default: area = Area.COMMAND; col = CmdRow.cmdStart(); break;
    }
  }

  public void home() { area = Area.COMMAND; col = CmdRow.cmdStart(); }
}
