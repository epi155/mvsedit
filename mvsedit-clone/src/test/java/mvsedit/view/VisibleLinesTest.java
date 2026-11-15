package mvsedit.view;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class VisibleLinesTest {
  // 10 lines, 2-4 and 7 excluded
  private boolean[] excl() {
    boolean[] e = new boolean[10];
    e[2] = e[3] = e[4] = true;
    e[7] = true;
    return e;
  }

  @Test public void theLazyFlagsGiveTheSameWindow() {
    // the flags read on demand (RowFlags) must give exactly the same window as
    // the whole-buffer snapshots
    java.util.Random rnd = new java.util.Random(42);
    for (int trial = 0; trial < 200; trial++) {
      int n = 1 + rnd.nextInt(30);
      mvsedit.model.Buffer b = new mvsedit.model.Buffer();
      for (int i = 0; i < n; i++) b.getLines().add(new mvsedit.model.Line("r" + i));
      boolean[] ex = new boolean[n], rul = new boolean[n], hex = new boolean[n], bnds = new boolean[n];
      for (int i = 0; i < n; i++) {
        ex[i] = rnd.nextInt(6) == 0;
        rul[i] = rnd.nextInt(7) == 0;
        hex[i] = rnd.nextInt(9) == 0;
        bnds[i] = rnd.nextInt(9) == 0;
        b.line(i).setExcluded(ex[i]);
        b.line(i).setRulerAbove(rul[i]);
        b.line(i).setHex(hex[i]);
        b.line(i).setBndsAbove(bnds[i]);
      }
      int top = rnd.nextInt(n + 2);
      int rows = 3 + rnd.nextInt(20);
      VisibleLines.Win a = VisibleLines.window(top, rows, n, ex, rul, hex, bnds);
      VisibleLines.Win b2 = VisibleLines.window(top, rows, n, RowFlags.of(b));
      assertEquals(a.showTop, b2.showTop, "showTop");
      assertEquals(a.showBottom, b2.showBottom, "showBottom");
      assertEquals(a.items.size(), b2.items.size(), "items");
      for (int i = 0; i < a.items.size(); i++) {
        VisibleLines.Item x = a.items.get(i), y = b2.items.get(i);
        assertEquals(x.gap, y.gap, "gap " + i);
        assertEquals(x.ruler, y.ruler, "ruler " + i);
        assertEquals(x.bnds, y.bnds, "bnds " + i);
        assertEquals(x.row, y.row, "row " + i);
        assertEquals(x.count, y.count, "count " + i);
        assertEquals(x.part, y.part, "part " + i);
      }
    }
  }

  @Test public void skips() {
    boolean[] e = excl();
    assertEquals(0, VisibleLines.nextData(e, 0, 10));
    assertEquals(5, VisibleLines.nextData(e, 2, 10));
    assertEquals(10, VisibleLines.nextData(e, 10, 10));
    assertEquals(1, VisibleLines.prevData(e, 2, 10));
    assertEquals(0, VisibleLines.prevData(e, 0, 10));
    boolean[] all = {true, true};
    assertEquals(2, VisibleLines.nextData(all, 0, 2));
    assertEquals(-1, VisibleLines.prevData(all, 1, 2));
  }

  @Test public void windowCollapsesRuns() {
    VisibleLines.Win w = VisibleLines.window(0, 30, 10, excl());
    StringBuilder sb = new StringBuilder();
    for (VisibleLines.Item it : w.items) sb.append(it.gap ? "G" + it.count : "D" + it.row).append(',');
    assertEquals("D0,D1,G3,D5,D6,G1,D8,D9,", sb.toString());
    assertTrue(w.showTop);
  }

  @Test public void windowFromHiddenTop() {
    VisibleLines.Win w = VisibleLines.window(3, 30, 10, excl()); // topLine inside a run
    assertTrue(w.items.get(0).gap);
    assertEquals(2, w.items.get(0).count); // remainder 3-4 collapses
    assertEquals(5, w.items.get(1).row);
  }

  @Test public void gapCarriesFirstHiddenRow() {
    VisibleLines.Win w = VisibleLines.window(0, 30, 10, excl());
    // D0,D1,G,D5,D6,G,D8,D9: the placeholders know which rows they collapsed
    assertEquals(2, w.items.get(2).row);
    assertEquals(3, w.items.get(2).count);
    assertArrayEquals(new int[]{2, 4}, w.items.get(2).gapRange());
    assertEquals(7, w.items.get(5).row);
    assertArrayEquals(new int[]{7, 7}, w.items.get(5).gapRange());
    // a data/ruler item has no gap range
    assertNull(w.items.get(0).gapRange());
    // leading placeholder keeps topLine as its start (the run may reach further up)
    VisibleLines.Win lead = VisibleLines.window(3, 30, 10, excl());
    assertEquals(3, lead.items.get(0).row);
    assertArrayEquals(new int[]{3, 4}, lead.items.get(0).gapRange());
  }

  @Test public void runStartAndRunEnd() {
    boolean[] e = excl();
    assertEquals(2, VisibleLines.runStart(e, 3, 10));
    assertEquals(4, VisibleLines.runEnd(e, 3, 10));
    assertEquals(7, VisibleLines.runStart(e, 7, 10));
    assertEquals(7, VisibleLines.runEnd(e, 7, 10));
    assertEquals(-1, VisibleLines.runStart(e, 1, 10)); // visible rows have no run
    assertEquals(-1, VisibleLines.runEnd(e, 5, 10));
    assertEquals(-1, VisibleLines.runStart(e, 99, 10)); // out of range
    assertEquals(-1, VisibleLines.runEnd(e, -1, 10));
    // a run that reaches the top of the file starts at 0
    boolean[] top = {true, true, false};
    assertEquals(0, VisibleLines.runStart(top, 1, 3));
    assertEquals(1, VisibleLines.runEnd(top, 0, 3));
  }

  @Test public void placeholderText() {
    assertEquals("- - - ", VisibleLines.placeholderPrefix());
    String t = VisibleLines.placeholderText(3, 40);
    assertEquals(40, t.length());
    assertTrue(t.contains("3 Line(s) not Displayed"), t);
    assertTrue(t.startsWith("-"), t);
    String t1 = VisibleLines.placeholderText(1, 60);
    assertEquals(60, t1.length());
    assertTrue(t1.contains("1 Line(s) not Displayed"), t1);
  }

  @Test public void placeholderNumberIsNeverGluedToADash() {
    // il riempimento alterna "- " per tutta la riga: la frase deve cadere su una
    // cella con lo spazio davanti, mai sul "-" (sembrerebbe un numero negativo)
    int checked = 0;
    for (int w = 20; w <= 90; w++) {
      for (int n = 1; n <= 12; n++) {
        String t = VisibleLines.placeholderText(n, w);
        int at = t.indexOf(n + " Line(s)");
        if (at <= 0) continue; // frase troncata o a inizio riga: la cella 6 e' vuota
        assertEquals(' ', t.charAt(at - 1), "w=" + w + " n=" + n + ": [" + t + "]");
        checked++;
      }
    }
    assertTrue(checked > 400, "copertura: " + checked);
  }

  @Test public void placeholderKeepsItsCenterWhenShifted() {
    // lo scarto di una cella resta centratura: niente testo fuori dal campo
    for (int w : new int[]{30, 40, 55, 72, 80}) {
      String t = VisibleLines.placeholderText(7, w);
      assertEquals(w, t.length());
      assertTrue(t.contains("7 Line(s) not Displayed"), t);
      int at = t.indexOf("7 Line(s)");
      assertTrue(at >= 0 && at + "7 Line(s) not Displayed".length() <= w, t);
      // davanti alla frase il riempimento resta un trattino unito (non doppio spazio)
      if (at >= 2) assertEquals('-', t.charAt(at - 2), t);
    }
  }

  @Test public void rulersWeaveBeforeTheirLine() {
    boolean[] rul = new boolean[10];
    rul[0] = rul[5] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 10, new boolean[10], rul);
    StringBuilder sb = new StringBuilder();
    for (VisibleLines.Item it : w.items)
      sb.append(it.gap ? "G" + it.count : it.ruler ? "R" + it.row : "D" + it.row).append(',');
    assertEquals("R0,D0,D1,D2,D3,D4,R5,D5,D6,D7,D8,D9,", sb.toString());
  }

  @Test public void rulersPersistAcrossScroll() {
    boolean[] rul = new boolean[10];
    rul[5] = true;
    // scrolled past the ruler's line: the ruler is not in view
    VisibleLines.Win down = VisibleLines.window(6, 20, 10, new boolean[10], rul);
    for (VisibleLines.Item it : down.items) assertFalse(it.ruler);
    // scrolled back: it reappears immediately before its own data row
    VisibleLines.Win up = VisibleLines.window(4, 20, 10, new boolean[10], rul);
    int ri = -1, di = -1;
    for (int k = 0; k < up.items.size(); k++) {
      VisibleLines.Item it = up.items.get(k);
      if (it.ruler && it.row == 5) ri = k;
      if (!it.gap && !it.ruler && it.row == 5) di = k;
    }
    assertTrue(ri >= 0 && di >= 0, "ruler+line both present when scrolled back");
    assertEquals(ri + 1, di);
  }

  @Test public void rulerAndLineNeedRoomTogether() {
    boolean[] rul = new boolean[10];
    rul[0] = true;
    // rows=3 with top marker -> capacity 2: ruler + line 0 fit exactly
    VisibleLines.Win w = VisibleLines.window(0, 3, 10, new boolean[10], rul);
    assertEquals(2, w.items.size());
    assertTrue(w.items.get(0).ruler);
    assertEquals(0, w.items.get(1).row);
    // rows=2 with top marker -> capacity 1: neither is drawn (never a lone ruler)
    VisibleLines.Win tight = VisibleLines.window(0, 2, 10, new boolean[10], rul);
    assertTrue(tight.items.isEmpty());
  }

  @Test public void aHexRecordTakesThreeRows() {
    boolean[] hex = new boolean[3];
    hex[1] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 3, new boolean[3], null, hex);
    // top marker row is a flag, then: D0, D1, hex1-hi, hex1-lo, D2
    // (the block is closed by a thin graphic rule, not by a text row)
    assertEquals(5, w.items.size());
    assertEquals(0, w.items.get(0).row); assertEquals(0, w.items.get(0).part);
    assertEquals(1, w.items.get(1).row); assertEquals(0, w.items.get(1).part);
    assertEquals(1, w.items.get(2).row); assertEquals(1, w.items.get(2).part);
    assertEquals(1, w.items.get(3).row); assertEquals(2, w.items.get(3).part);
    assertEquals(2, w.items.get(4).row); assertEquals(0, w.items.get(4).part);
    assertTrue(w.items.get(2).isHexPart());
    assertFalse(w.items.get(1).isHexPart());
  }

  @Test public void aHexRecordIsNeverCutInHalf() {
    boolean[] hex = new boolean[3];
    hex[1] = true;
    // capacity 2 (rows=3 with the top marker): D0 fits, D1 needs 3 rows -> stop
    VisibleLines.Win w = VisibleLines.window(0, 3, 3, new boolean[3], null, hex);
    assertEquals(1, w.items.size());
    assertEquals(0, w.items.get(0).row);
    // capacity 4: D0 + the whole D1 group fit (1 + 3)
    VisibleLines.Win ok = VisibleLines.window(0, 5, 3, new boolean[3], null, hex);
    assertEquals(4, ok.items.size());
    assertEquals(1, ok.items.get(3).row);
    assertEquals(2, ok.items.get(3).part);
  }

  @Test public void theHexModeShowsEveryRecordInHexadecimal() {
    // HEX ON: every data row shows its record and its two hexadecimal rows
    mvsedit.model.Buffer b = new mvsedit.model.Buffer();
    for (int i = 0; i < 3; i++) b.getLines().add(new mvsedit.model.Line("r" + i));
    VisibleLines.Win w = VisibleLines.window(0, 30, 3, RowFlags.of(b), mvsedit.model.HexMode.VERT);
    // D0, hi, lo, D1, hi, lo, D2, hi, lo
    assertEquals(9, w.items.size());
    assertTrue(w.items.get(1).isHexPart());
    assertTrue(w.items.get(2).isHexPart());
    assertTrue(w.items.get(4).isHexPart());
    // without the mode only the HX/HXX rows are in hexadecimal
    VisibleLines.Win off = VisibleLines.window(0, 30, 3, RowFlags.of(b), mvsedit.model.HexMode.OFF);
    assertEquals(3, off.items.size());
    assertFalse(off.items.get(1).isHexPart());
  }

  @Test public void theMarkersAreNotShownInHexadecimal() {
    // =COLS> ruler, =BNDS> row and the excluded-lines placeholder keep their own
    // shape: the hexadecimal mode applies to the data rows only
    mvsedit.model.Buffer b = new mvsedit.model.Buffer();
    for (int i = 0; i < 3; i++) b.getLines().add(new mvsedit.model.Line("r" + i));
    b.line(0).setRulerAbove(true);
    b.line(1).setBndsAbove(true);
    b.line(2).setExcluded(true);
    VisibleLines.Win w = VisibleLines.window(0, 30, 3, RowFlags.of(b), mvsedit.model.HexMode.VERT);
    for (VisibleLines.Item it : w.items) {
      assertFalse(it.ruler && it.isHexPart(), "the ruler is never hexadecimal");
      assertFalse(it.bnds && it.isHexPart(), "the boundary row is never hexadecimal");
      assertFalse(it.gap && it.isHexPart(), "the placeholder is never hexadecimal");
    }
  }

  @Test public void rowCostAndFlags() {
    boolean[] hex = new boolean[4];
    hex[2] = true;
    assertEquals(1, VisibleLines.rowCost(hex, 0));
    assertEquals(3, VisibleLines.rowCost(hex, 2));
    assertEquals(1, VisibleLines.rowCost((boolean[]) null, 2));
    assertEquals(1, VisibleLines.rowCost(hex, 9)); // out of range
    java.util.List<mvsedit.model.Line> lines = java.util.Arrays.asList(
        new mvsedit.model.Line("a"), new mvsedit.model.Line("b"));
    lines.get(1).setHex(true);
    assertArrayEquals(new boolean[] {false, true}, VisibleLines.hexFlags(lines));
  }

  @Test public void theBoundaryLineWeavesBeforeItsLine() {
    boolean[] bnds = new boolean[10];
    bnds[5] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 10, new boolean[10], null, null, bnds);
    StringBuilder sb = new StringBuilder();
    for (VisibleLines.Item it : w.items)
      sb.append(it.gap ? "G" + it.count : it.ruler ? "R" + it.row : it.bnds ? "B" + it.row : "D" + it.row).append(',');
    assertEquals("D0,D1,D2,D3,D4,B5,D5,D6,D7,D8,D9,", sb.toString());
  }

  @Test public void theBoundaryLineNeedsRoomWithItsLine() {
    boolean[] bnds = new boolean[10];
    bnds[0] = true;
    // capacity 2 (rows=3 with the top marker): the boundary row + line 0 fit
    VisibleLines.Win w = VisibleLines.window(0, 3, 10, new boolean[10], null, null, bnds);
    assertEquals(2, w.items.size());
    assertTrue(w.items.get(0).bnds);
    assertEquals(0, w.items.get(1).row);
    // capacity 1: neither is drawn (never a lone boundary row)
    VisibleLines.Win tight = VisibleLines.window(0, 2, 10, new boolean[10], null, null, bnds);
    assertTrue(tight.items.isEmpty());
  }

  @Test public void aRulerAndABoundaryLineCanShareALine() {
    boolean[] rul = new boolean[4];
    boolean[] bnds = new boolean[4];
    rul[1] = true;
    bnds[1] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 4, new boolean[4], rul, null, bnds);
    StringBuilder sb = new StringBuilder();
    for (VisibleLines.Item it : w.items) sb.append(it.ruler ? "R" : it.bnds ? "B" : "D").append(it.row).append(',');
    assertEquals("D0,R1,B1,D1,D2,D3,", sb.toString());
  }

  @Test public void bndsFlagsSnapshot() {
    java.util.List<mvsedit.model.Line> lines = java.util.Arrays.asList(
        new mvsedit.model.Line("a"), new mvsedit.model.Line("b"));
    lines.get(1).setBndsAbove(true);
    assertArrayEquals(new boolean[] {false, true}, VisibleLines.bndsFlags(lines));
  }

  @Test public void theCaretRowIsTheDataRowNotTheBoundaryRow() {
    // the virtual =BNDS> row sits above the data row and carries its index:
    // the caret must be drawn on the DATA row, not on the virtual one
    boolean[] bnds = new boolean[4];
    bnds[1] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 4, new boolean[4], null, null, bnds);
    assertEquals(0, VisibleLines.dataRowIndex(w, 0));
    assertEquals(2, VisibleLines.dataRowIndex(w, 1)); // not 1 (the =BNDS> row)
    assertEquals(-1, VisibleLines.dataRowIndex(w, 9));
  }

  @Test public void theCaretRowIsTheDataRowNotTheRuler() {
    boolean[] rul = new boolean[4];
    rul[1] = true;
    VisibleLines.Win w = VisibleLines.window(0, 30, 4, new boolean[4], rul);
    assertEquals(2, VisibleLines.dataRowIndex(w, 1)); // not 1 (the =COLS> row)
  }

  @Test public void revealTopLeavesAVisibleRowAlone() {
    boolean[] ex = new boolean[20];
    ex[3] = true;
    // target 5 is already painted: no scroll at all
    assertEquals(0, VisibleLines.revealTop(0, 5, 10, 20,
        RowFlags.of(ex, null, null, null), mvsedit.model.HexMode.OFF, false));
    // a row above the window still becomes the first line
    assertEquals(4, VisibleLines.revealTop(10, 4, 10, 20, RowFlags.NONE,
        mvsedit.model.HexMode.OFF, false));
  }

  @Test public void revealTopScrollsOneVisibleRowNotTheOldTargetMinusTwo() {
    // capacity 6 (rows=7 with the top marker): top 0 paints rows 0..5, so row 6
    // is the first one below the screen. One row up, never target-2 (=4).
    assertEquals(1, VisibleLines.revealTop(0, 6, 7, 20, RowFlags.NONE,
        mvsedit.model.HexMode.OFF, false));
  }

  @Test public void revealTopSkipsTheHiddenLines() {
    boolean[] ex = new boolean[20];
    ex[1] = ex[2] = true;
    // top 0 shows D0, the 2-line placeholder, D3..D6: row 7 is off screen.
    // The next visible row is 3, not 1: the hidden run costs no scroll.
    assertEquals(3, VisibleLines.revealTop(0, 7, 7, 20,
        RowFlags.of(ex, null, null, null), mvsedit.model.HexMode.OFF, false));
  }

  @Test public void revealTopCountsTheServiceRows() {
    // una riga di servizio per record (=COLS>, =BNDS>, =TABS>, =MASK>, hex):
    // occupa spazio, quindi una riga che sembrerebbe visibile puo' non esserlo.
    for (String kind : new String[] {"ruler", "bnds", "tabs", "mask", "hex"}) {
      boolean[] rul = new boolean[20], hex = new boolean[20];
      boolean[] bnds = new boolean[20], tabs = new boolean[20], mask = new boolean[20];
      boolean[] on = new boolean[20];
      java.util.Arrays.fill(on, true);
      switch (kind) {
        case "ruler": rul = on; break;
        case "bnds": bnds = on; break;
        case "tabs": tabs = on; break;
        case "mask": mask = on; break;
        default: hex = on; break;
      }
      RowFlags flags = RowFlags.of(null, rul, hex, bnds, tabs, mask);
      // hex costs 3 rows per record, the other service rows 2
      int want = kind.equals("hex") ? 2 : 1;
      assertEquals(want, VisibleLines.revealTop(0, 3, 7, 20, flags,
          mvsedit.model.HexMode.OFF, false), kind);
    }
  }
}
