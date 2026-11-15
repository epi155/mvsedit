package mvsedit.scroll;

import mvsedit.model.Buffer;
import mvsedit.model.ScrollMode;
import mvsedit.view.VisibleLines;

/** Computes vertical/horizontal scroll amounts. */
public class ScrollEngine {
  public int verticalAmount(ScrollMode m, int pageSize, boolean cursorInData, Buffer b) {
    switch (m.getKind()) {
      case FIXED: return m.getFixed();
      case PAGE: return Math.max(1, pageSize);
      case HALF: return Math.max(1, pageSize / 2);
      case MAX: return Math.max(0, b.size());
      case DATA: return Math.max(1, pageSize - 2);
      case CSR:
      default:
        return Math.max(1, pageSize); // only a fallback: up()/down() handle CSR via cursor
    }
  }

  public int horizontalAmount(ScrollMode m, int pageWidth, boolean cursorInData, Buffer b, int cursorCol) {
    switch (m.getKind()) {
      case FIXED: return m.getFixed();
      case PAGE: return Math.max(1, pageWidth);
      case HALF: return Math.max(1, pageWidth / 2);
      case MAX: return b.getLrecl();
      case DATA: return Math.max(1, pageWidth - 2);
      case CSR:
      default:
        if (cursorInData) {
          // scroll so cursor column becomes visible at left edge
          return Math.max(0, cursorCol - b.getLeftCol());
        }
        return Math.max(1, pageWidth);
    }
  }

  private static int clampTop(int t, Buffer b) { return Math.max(0, Math.min(Math.max(0, b.size() - 1), t)); }

  /**
   * Screen rows occupied by the display group of data row {@code row}: the
   * service rows above it ({@code =COLS>}, {@code =BNDS>}, {@code =TABS>},
   * {@code =MASK>}) plus the row itself (three rows when shown in hex).
   * The PAGE/HALF amounts are screen capacities, so these rows must count.
   */
  private static int groupCost(Buffer b, mvsedit.view.RowFlags f, int row, boolean hexOn) {
    int c = (hexOn || f.hex(row)) ? 3 : 1;
    if (f.rulerAbove(row)) c++;
    if (f.bndsAbove(row)) c++;
    if (f.tabsAbove(row)) c++;
    if (f.maskAbove(row)) c++;
    return c;
  }

  /**
   * The collapsed excluded run immediately above visible row {@code row}
   * occupies one screen row ("N Line(s) not Displayed"), or none with HIDE.
   */
  private static int gapBefore(Buffer b, mvsedit.view.RowFlags f, int row) {
    if (b.getProfile().hideExcluded) return 0;
    return row > 0 && f.excluded(row - 1) ? 1 : 0;
  }

  /**
   * CSR edge test: the cursor is already on the landing edge, so CSR behaves as
   * PAGE. The edge is a ROW OF THE DISPLAY, not the last drawn data line: in
   * fondo al file il marker {@code Bottom of Data} sta sotto l'ultima riga e una
   * vista parziale ha le righe vuote sotto, quindi il cursore sull'ultima riga
   * dati non e' ancora "in fondo" e F7 allinea (la riga del cursore diventa
   * l'ultima) invece di saltare una pagina. Shared by engine and controller.
   */
  public static boolean csrAtEdge(Buffer b, int topLine, int page, boolean up) {
    if (up) {
      int lastRow = Math.max(0, topLine) + Math.max(1, page) - 1;
      return b.getCursorRow() >= lastRow;
    }
    return b.getCursorRow() <= VisibleLines.nextData(mvsedit.view.RowFlags.of(b), topLine, b.size());
  }

  /** Step topLine by n VISIBLE data rows (hidden rows don't consume scroll). */
  private static int stepVisible(Buffer b, int top, int n, boolean down) {
    mvsedit.view.RowFlags ex = mvsedit.view.RowFlags.of(b); // per riga: niente snapshot del file
    int t = top;
    int steps = Math.max(0, n);
    if (down) {
      for (int k = 0; k < steps; k++) {
        int nx = VisibleLines.nextData(ex, t + 1, b.size());
        if (nx >= b.size()) { t = nx; break; }
        t = nx;
      }
    } else {
      for (int k = 0; k < steps; k++) {
        int pv = VisibleLines.prevData(ex, t - 1, b.size());
        if (pv < 0) { t = 0; break; }
        t = pv;
      }
    }
    return Math.max(0, t);
  }

  /**
   * Step topLine by {@code n} SCREEN rows: the service rows (`=COLS>`,
   * `=BNDS>`, `=TABS>`, `=MASK>`), the hexadecimal rows and the collapsed
   * excluded-run placeholders consume display space exactly like the data rows
   * do, so a PAGE must contain the same number of painted rows before and
   * after the scroll. {@code n} is the capacity of a whole page (marker
   * included), not the rows drawn right now.
   */
  private static int stepScreen(Buffer b, int top, int n, boolean down) {
    mvsedit.view.RowFlags f = mvsedit.view.RowFlags.of(b);
    boolean hexOn = b.getProfile().hexMode.isOn();
    int amount = Math.max(1, n);
    int t = Math.max(0, top);
    int size = b.size();
    if (down) {
      if (t >= size) return t;
      int i = VisibleLines.nextData(f, t, size);
      if (i >= size) return t;
      int spent = 0;
      while (i < size) {
        int cost = groupCost(b, f, i, hexOn);
        if (spent + cost > amount) return i; // this group starts the next page
        spent += cost;
        int nxt = i + 1;
        if (nxt < size && f.excluded(nxt)) nxt = f.runEnd(nxt, size) + 1;
        int nd = VisibleLines.nextData(f, nxt, size);
        if (nd >= size) return size;
        if (spent >= amount) return nd; // page full: the next data row is the top
        int gap = gapBefore(b, f, nd);
        if (gap > 0) {
          if (spent + gap > amount) return nd; // no room for the placeholder
          spent += gap;
          if (spent >= amount) return nd;
        }
        i = nd;
      }
      return size;
    }
    // up: the old top is the first row of the NEXT page; accumulate backwards.
    // t may be size when only the Bottom of Data marker is painted: the blank
    // rows below it must still consume the page, so start from the last data
    // row and walk back a full page instead of treating it as "nothing to do".
    int spent = 0;
    int newTop = Math.min(t, size);
    int j = VisibleLines.prevData(f, t - 1, size);
    while (j >= 0) {
      int cost = groupCost(b, f, j, hexOn) + gapBefore(b, f, j);
      if (spent + cost > amount) break;
      spent += cost;
      newTop = j;
      j = VisibleLines.prevData(f, j - 1, size);
    }
    return newTop;
  }

  private static int step(Buffer b, ScrollMode m, int top, int amount, boolean down) {
    // a FIXED amount is a number of DATA lines; PAGE/HALF/DATA are screen
    // capacities and must count service, hex and placeholder rows too
    return m.getKind() == ScrollMode.Kind.FIXED
        ? stepVisible(b, top, amount, down)
        : stepScreen(b, top, amount, down);
  }

  /**
   * UP scrolls until the cursor line (CSR) or by amount. Text moves, cursor
   * follows on screen. {@code page} is the capacity of a WHOLE page (not the
   * rows drawn right now): at the end of the file the {@code Bottom of Data}
   * marker takes one row, so the visible data rows are one less but the page
   * must stay whole (F7/F8 then step a page, never a single line).
   */
  public void up(Buffer b, ScrollMode m, int page) {
    if (m.getKind() == ScrollMode.Kind.CSR) {
      if (csrAtEdge(b, b.getTopLine(), page, true)) b.setTopLine(stepScreen(b, b.getTopLine(), Math.max(1, page), false));
      else b.setTopLine(clampTop(b.getCursorRow() - Math.max(1, page) + 1, b)); // cursor line last visible
    } else if (m.getKind() == ScrollMode.Kind.MAX) top(b); // to Top of Data
    else b.setTopLine(step(b, m, b.getTopLine(), verticalAmount(m, page, false, b), false));
  }
  public void down(Buffer b, ScrollMode m, int page) {
    if (m.getKind() == ScrollMode.Kind.CSR) {
      if (csrAtEdge(b, b.getTopLine(), page, false)) b.setTopLine(stepScreen(b, b.getTopLine(), Math.max(1, page), true));
      else b.setTopLine(clampTop(b.getCursorRow(), b)); // cursor line first visible
    } else if (m.getKind() == ScrollMode.Kind.MAX) bottom(b, page); // to Bottom of Data
    else b.setTopLine(step(b, m, b.getTopLine(), verticalAmount(m, page, false, b), true));
  }
  /**
   * Horizontal CSR edge test: the cursor is already on the landing edge, so
   * CSR behaves as PAGE (pure, shared by engine and controller).
   */
  public static boolean csrAtEdgeH(int cursorCol, int leftCol, int w, boolean left) {
    int vw = Math.max(1, w);
    return left ? cursorCol >= leftCol + vw - 1 : cursorCol <= leftCol;
  }
  public void top(Buffer b) { b.setTopLine(0); }
  /**
   * DOWN MAX: l'ultima pagina, con la riga del marker {@code Bottom of Data}
   * riservata sotto l'ultima riga del file (19 righe dati + marker su un
   * pannello da 20, come sul 3270). Con HIDE i placeholder non occupano righe:
   * la pagina parte dall'ultima riga VISIBILE, altrimenti un lungo run escluso
   * in fondo lascerebbe lo schermo vuoto.
   */
  public void bottom(Buffer b, int page) {
    int p = Math.max(1, page);
    int size = b.size();
    if (size <= 0) { b.setTopLine(0); return; }
    mvsedit.view.RowFlags f = mvsedit.view.RowFlags.of(b);
    boolean hexOn = b.getProfile().hexMode.isOn();
    int last = VisibleLines.prevData(f, size - 1, size);
    if (last < 0) { // every row is hidden
      b.setTopLine(Math.max(0, size - p + 1));
      return;
    }
    // without HIDE one row is reserved for the Bottom of Data marker; with
    // HIDE the trailing hidden run has no placeholder, so the whole page is
    // available for visible rows (as before)
    int budget = Math.max(1, b.getProfile().hideExcluded ? p : p - 1);
    int spent = groupCost(b, f, last, hexOn) + gapBefore(b, f, last);
    int top = last;
    int j = VisibleLines.prevData(f, last - 1, size);
    while (j >= 0) {
      int cost = groupCost(b, f, j, hexOn) + gapBefore(b, f, j);
      if (spent + cost > budget) break;
      spent += cost;
      top = j;
      j = VisibleLines.prevData(f, j - 1, size);
    }
    b.setTopLine(top);
  }
  public void left(Buffer b, ScrollMode m, int w) {
    if (m.getKind() == ScrollMode.Kind.CSR && b.isCursorOnData()) {
      String t = cursorText(b);
      int cc = cursorCell(b); // display cells: a surrogate pair is one column
      int lc = mvsedit.view.TextColumns.cellOfColumn(t, b.getLeftCol());
      if (csrAtEdgeH(cc, lc, w, true))
        b.setLeftCol(mvsedit.view.TextColumns.charColumn(t, Math.max(0, lc - Math.max(1, w))));
      // cursor column becomes the last visible column
      else b.setLeftCol(mvsedit.view.TextColumns.charColumn(t,
          Math.max(0, cc - Math.max(1, w) + 1)));
    } else if (m.getKind() == ScrollMode.Kind.MAX) firstCol(b); // from column 1
    else b.setLeftCol(b.getLeftCol() - horizontalAmount(m, w, false, b, 0));
  }
  public void right(Buffer b, ScrollMode m, int w) {
    if (m.getKind() == ScrollMode.Kind.CSR && b.isCursorOnData()) {
      String t = cursorText(b);
      int cc = cursorCell(b);
      int lc = mvsedit.view.TextColumns.cellOfColumn(t, b.getLeftCol());
      if (csrAtEdgeH(cc, lc, w, false))
        b.setLeftCol(mvsedit.view.TextColumns.charColumn(t, lc + Math.max(1, w)));
      // cursor column becomes the first visible column
      else b.setLeftCol(mvsedit.view.TextColumns.charColumn(t, Math.max(0, cc)));
    } else if (m.getKind() == ScrollMode.Kind.MAX) lastCol(b, w); // to max-length column
    else b.setLeftCol(b.getLeftCol() + horizontalAmount(m, w, false, b, 0));
    b.setLeftCol(clampLeft(b.getLeftCol(), b, w)); // never past the record width
  }

  /** Testo della riga del cursore (per lo scroll orizzontale a celle). */
  private static String cursorText(Buffer b) {
    int r = b.getCursorRow();
    return r >= 0 && r < b.size() ? b.text(r) : "";
  }

  /** Cella (code point) del cursore nella riga corrente, per lo scroll orizzontale. */
  private static int cursorCell(Buffer b) {
    return mvsedit.view.TextColumns.cellOfColumn(cursorText(b), b.getCursorCol());
  }
  /** Leftmost: show from column 1. */
  public void firstCol(Buffer b) { b.setLeftCol(0); }
  /**
   * RIGHT MAX: the rightmost position of the file record length (the LRECL),
   * i.e. the last column of the record at the right edge of the view. With the
   * record width taken from the longest line, this is also the column of
   * maximum length.
   */
  public void lastCol(Buffer b, int w) {
    b.setLeftCol(clampLeft(maxLeftCol(b, w), b, w));
  }
  /** Rightmost scroll position: the last column of the record at the right edge. */
  public static int maxLeftCol(Buffer b, int w) {
    return Math.max(0, b.getLrecl() - Math.max(1, w));
  }

  /** The scroll column brought inside {@code 0..maxLeftCol} (a narrower record
   *  must not leave the window past its end). */
  public static int clampLeft(int col, Buffer b, int w) {
    return Math.max(0, Math.min(col, maxLeftCol(b, w)));
  }
}
