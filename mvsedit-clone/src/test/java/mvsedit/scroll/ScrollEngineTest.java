package mvsedit.scroll;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.model.ScrollMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ScrollEngineTest {
  @Test public void pageHalfFixed() {
    Buffer b = new Buffer();
    for (int i = 0; i < 100; i++) b.getLines().add(new Line("L" + i));
    ScrollEngine s = new ScrollEngine();
    s.down(b, ScrollMode.parse("PAGE"), 20);
    assertEquals(20, b.getTopLine());
    s.down(b, ScrollMode.parse("HALF"), 20);
    assertEquals(30, b.getTopLine());
    s.up(b, ScrollMode.parse("5"), 20);
    assertEquals(25, b.getTopLine());
    s.bottom(b, 20);
    assertEquals(81, b.getTopLine()); // 19 righe dati + la riga del marker, come sul 3270
    s.top(b);
    assertEquals(0, b.getTopLine());
  }
  @Test public void pageUpFromOnlyTheBottomMarkerMovesAFullPage() {
    Buffer b = lines(100);
    b.setTopLine(100); // F8 reached the end: only Bottom of Data is painted
    ScrollEngine s = new ScrollEngine();
    s.up(b, ScrollMode.parse("PAGE"), 20);
    assertEquals(80, b.getTopLine()); // the spare rows below the marker count
    s.down(b, ScrollMode.parse("PAGE"), 20);
    assertEquals(100, b.getTopLine()); // and F8 returns to the marker-only page
    s.up(b, ScrollMode.parse("HALF"), 20);
    assertEquals(90, b.getTopLine()); // HALF scrolls half a page, not zero
  }
  @Test public void maxJumpsToExtremes() {
    Buffer b = new Buffer();
    b.setLrecl(72);
    for (int i = 0; i < 100; i++) b.getLines().add(new Line("L" + i));
    ScrollEngine s = new ScrollEngine();
    ScrollMode max = ScrollMode.parse("MAX");
    s.down(b, max, 20);
    assertEquals(81, b.getTopLine()); // last page: 19 data rows + Bottom of Data
    s.up(b, max, 20);
    assertEquals(0, b.getTopLine()); // from Top of Data
    s.right(b, max, 20);
    assertEquals(72 - 20, b.getLeftCol()); // RIGHT MAX: the last column of the record
    s.left(b, max, 20);
    assertEquals(0, b.getLeftCol()); // from column 1
    // a narrow record never scrolls past zero
    Buffer small = new Buffer();
    small.setLrecl(10);
    small.getLines().add(new Line("abc"));
    s.down(small, max, 20);
    assertEquals(0, small.getTopLine());
    s.right(small, max, 20);
    assertEquals(0, small.getLeftCol()); // the record is narrower than the view
  }
  @Test public void fixedAmountStepsVisibleDataRows() {
    Buffer b = lines(20);
    ScrollEngine s = new ScrollEngine();
    ScrollMode three = ScrollMode.parseStrict("3"); // the wheel amount
    s.down(b, three, 20);
    assertEquals(3, b.getTopLine());
    s.down(b, three, 20);
    assertEquals(6, b.getTopLine());
    s.up(b, three, 20);
    assertEquals(3, b.getTopLine());
    for (int i = 3; i < 6; i++) b.line(i).setExcluded(true);
    b.setTopLine(0);
    s.down(b, three, 20);
    assertEquals(6, b.getTopLine(), "hidden rows do not consume a wheel notch");
  }

  private Buffer lines(int n) {
    Buffer b = new Buffer();
    for (int i = 0; i < n; i++) b.getLines().add(new Line("L" + i));
    return b;
  }
  @Test public void csrScrollPagesWhenTheCursorIsNotOnADataCell() {
    // the cursor is on the Top of Data marker: its column is not a file column,
    // so the horizontal scroll must page instead of aligning to a stale column
    Buffer b = lines(100);
    b.setLrecl(200);
    b.setLeftCol(8);
    b.setCursorCol(20);   // stale column of the last data position
    b.setCursorOnData(false);
    ScrollEngine s = new ScrollEngine();
    ScrollMode csr = ScrollMode.parse("CSR");
    s.right(b, csr, 72);
    assertEquals(80, b.getLeftCol()); // a full page right, not the stale column
    s.left(b, csr, 72);
    assertEquals(8, b.getLeftCol()); // and a full page back
  }
  @Test public void csrAlignsToEdge() {
    // view from line 80 (topLine 79), cursor on file line 90, page 20
    Buffer b = lines(100);
    b.setTopLine(79);
    b.setCursorRow(89);
    ScrollEngine s = new ScrollEngine();
    ScrollMode csr = ScrollMode.parse("CSR");
    s.up(b, csr, 20);
    assertEquals(70, b.getTopLine()); // cursor line 90 is the last visible
    assertEquals(89, b.getCursorRow()); // cursor stays on its line
    s.down(b, csr, 20);
    assertEquals(89, b.getTopLine()); // cursor line 90 is the first visible
    assertEquals(89, b.getCursorRow());
  }
  @Test public void csrAtEdgeBehavesAsPage() {
    Buffer b = lines(100);
    ScrollEngine s = new ScrollEngine();
    ScrollMode csr = ScrollMode.parse("CSR");
    b.setTopLine(70); // cursor 89 is the last visible of the page
    b.setCursorRow(89);
    assertTrue(ScrollEngine.csrAtEdge(b, 70, 20, true));
    s.up(b, csr, 20);
    assertEquals(50, b.getTopLine()); // full page up
    b.setTopLine(89); // cursor 89 is the first visible
    b.setCursorRow(89);
    assertTrue(ScrollEngine.csrAtEdge(b, 89, 20, false));
    s.down(b, csr, 20);
    assertEquals(100, b.getTopLine()); // full page down, converges at end of data
  }
  @Test public void csrEdgePredicate() {
    Buffer b = lines(100);
    b.setCursorRow(89);
    assertTrue(ScrollEngine.csrAtEdge(b, 70, 20, true));
    b.setCursorRow(88);
    assertFalse(ScrollEngine.csrAtEdge(b, 70, 20, true));
    b.setCursorRow(70);
    assertTrue(ScrollEngine.csrAtEdge(b, 70, 20, false));
    b.setCursorRow(71);
    assertFalse(ScrollEngine.csrAtEdge(b, 70, 20, false));
  }
  @Test public void pageCountsServiceRowsAsScreenRows() {
    Buffer b = lines(100);
    b.line(15).setRulerAbove(true);
    b.line(25).setTabsAbove(true);
    b.setTopLine(10);
    new ScrollEngine().down(b, ScrollMode.parse("PAGE"), 20);
    // 18 data rows + the two service rows fill the page: the next page starts
    // on data row 29 (index 28), not on the raw 10 + 20 = 30
    assertEquals(28, b.getTopLine());
    // and going back up lands on the same page top
    new ScrollEngine().up(b, ScrollMode.parse("PAGE"), 20);
    assertEquals(10, b.getTopLine());
  }

  @Test public void pageCountsTheTwoHexRows() {
    Buffer b = lines(100);
    b.getProfile().hexMode = mvsedit.model.HexMode.VERT; // every row = 3 screen rows
    b.setTopLine(10);
    new ScrollEngine().down(b, ScrollMode.parse("PAGE"), 20);
    assertEquals(16, b.getTopLine()); // six rows (18 rows) fit, the seventh would not
  }

  @Test public void pageCountsTheCollapsedExcludedRun() {
    Buffer b = lines(100);
    for (int i = 70; i < 80; i++) b.line(i).setExcluded(true);
    b.setTopLine(60);
    new ScrollEngine().down(b, ScrollMode.parse("PAGE"), 20);
    assertEquals(89, b.getTopLine()); // 10 data + 1 placeholder + 9 data rows
  }

  @Test public void csrSkipsHiddenRows() {
    Buffer b = lines(100);
    for (int i = 70; i < 80; i++) b.line(i).setExcluded(true); // hidden run
    b.setTopLine(60);
    b.setCursorRow(60);
    ScrollEngine s = new ScrollEngine();
    ScrollMode csr = ScrollMode.parse("CSR");
    // cursor first visible -> PAGE down counts SCREEN rows: the collapsed run
    // takes its "N Line(s) not Displayed" row too
    assertTrue(ScrollEngine.csrAtEdge(b, 60, 20, false));
    s.down(b, csr, 20);
    assertEquals(60 + 20 + 10 - 1, b.getTopLine()); // 10 data + 1 placeholder + 9 data
    // with HIDE the placeholder is not painted, so it consumes no scroll row
    b.setTopLine(60);
    b.setCursorRow(60);
    b.getProfile().hideExcluded = true;
    s.down(b, csr, 20);
    assertEquals(60 + 20 + 10, b.getTopLine()); // 20 visible + 10 hidden skipped
  }
  /**
   * Scorrimento orizzontale su un record lunghissimo (un js/css minimizzato:
   * milioni di colonne su una sola riga). Le pagine sono la larghezza della
   * finestra, RIGHT MAX arriva all'ultima colonna e una LRECL ridotta non
   * lascia la finestra oltre la fine del record.
   */
  @Test public void pagesAcrossAMillionColumnRecord() {
    Buffer b = lines(3);
    b.setLrecl(5_000_000);
    ScrollEngine s = new ScrollEngine();
    ScrollMode page = ScrollMode.parse("PAGE");
    int w = 72;
    for (int i = 0; i < 3; i++) s.right(b, page, w);
    assertEquals(216, b.getLeftCol()); // tre schermate da 72 colonne
    s.lastCol(b, w);                   // RIGHT MAX: l'ultima colonna del record
    assertEquals(5_000_000 - w, b.getLeftCol());
    s.left(b, page, w);
    assertEquals(5_000_000 - 2 * w, b.getLeftCol());
    s.firstCol(b);
    assertEquals(0, b.getLeftCol());
    s.left(b, page, w);                // a colonna 1 non si va piu' a sinistra
    assertEquals(0, b.getLeftCol());
    // LRECL ridotta dal popup: la finestra rientra nel record
    s.lastCol(b, w);
    assertEquals(5_000_000 - w, b.getLeftCol());
    b.setLrecl(1_000_000);
    assertEquals(1_000_000 - w, ScrollEngine.clampLeft(b.getLeftCol(), b, w));
  }
}
