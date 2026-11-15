package mvsedit.control;

import mvsedit.view.CmdRow;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static mvsedit.control.ScreenCursor.Area.*;

/** 3270 cursor rules: arrows/TAB move the cursor, never the text. */
public class ScreenCursorTest {
  // 100-line file at top: top marker shown, bottom hidden (80-col screen)
  private ScreenCursor.View top() {
    return new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, false, 80, 80, 0,
        new boolean[100], 0, 21);
  }
  // last page: bottom marker shown, 2 spare rows below it
  private ScreenCursor.View end() {
    return new ScreenCursor.View(90, 22, 72, 100, 0, 73, false, true, 80, 80, 2,
        new boolean[100], 90, 99);
  }
  // F8 pressed until only Bottom of Data is left: no data row is painted and
  // topLine is one past the last row (100), with the spare rows below it.
  private ScreenCursor.View tailOnly() {
    return new ScreenCursor.View(100, 22, 72, 100, 0, 73, false, true, 80, 80, 19,
        new boolean[100], 100, 100);
  }

  @Test public void theDataColumnIsRelativeToTheVisibleWindow() {
    // the text is scrolled right (leftCol 8): the cursor works in SCREEN columns
    ScreenCursor.View v = new ScreenCursor.View(0, 22, 72, 100, 8, 72, true, false, 80, 80, 0,
        new boolean[100], 0, 21);
    ScreenCursor c = ScreenCursor.atData(0, 0); // the first VISIBLE cell
    assertEquals(8, c.getCol()); // not 8 + leftCol
    c.right(v);
    assertEquals(9, c.getCol());
    // the last visible cell is the last screen column of the 80-column screen
    assertEquals(79, v.maxScreenCol());
  }

  @Test public void downCycleThroughChrome() {
    ScreenCursor.View v = top();
    ScreenCursor c = ScreenCursor.atData(21, 0); // last visible data row
    c.down(v);
    assertEquals(TITLE, c.getArea()); // wrap across the screen, same column
    assertEquals(8, c.getCol());
    c.down(v);
    assertEquals(COMMAND, c.getArea()); // then command row, column kept
    assertEquals(8, c.getCol());
    c.down(v);
    assertEquals(TOPMARK, c.getArea()); // then top marker
    c.down(v);
    assertEquals(DATA, c.getArea());
    assertEquals(0, c.getRow());
  }

  @Test public void upCycleReverse() {
    ScreenCursor.View v = top();
    ScreenCursor c = ScreenCursor.atData(0, 7);
    c.up(v);
    assertEquals(TOPMARK, c.getArea());
    assertEquals(15, c.getCol()); // same screen column kept
    c.up(v);
    assertEquals(COMMAND, c.getArea());
    assertEquals(15, c.getCol());
    c.up(v);
    assertEquals(TITLE, c.getArea());
    c.up(v);
    assertEquals(DATA, c.getArea()); // wrap to last visible data row
    assertEquals(21, c.getRow());
  }

  @Test public void fullWidthRowsKeepColumn() {
    ScreenCursor.View v = top();
    ScreenCursor c = ScreenCursor.atData(21, 63); // screen col 71
    c.down(v);
    assertEquals(TITLE, c.getArea());
    assertEquals(71, c.getCol()); // no clamping on full-width rows
    c.down(v);
    assertEquals(COMMAND, c.getArea());
    assertEquals(71, c.getCol());
  }

  @Test public void bottomMarkerReachedGoingDown() {
    ScreenCursor.View v = end();
    ScreenCursor c = ScreenCursor.atData(99, 0);
    c.down(v);
    assertEquals(BOTMARK, c.getArea()); // last file row steps onto the bottom marker
    assertEquals(8, c.getCol()); // same screen column kept
    c.down(v);
    assertEquals(BELOW, c.getArea()); // then the spare blank rows below it
    assertEquals(1, c.getRow());
    c.down(v);
    assertEquals(BELOW, c.getArea());
    assertEquals(2, c.getRow());
    c.down(v);
    assertEquals(TITLE, c.getArea()); // past the last spare row: wrap to row 1
    c.up(v);
    assertEquals(BOTMARK, c.getArea()); // marker stays UP-reachable from the top
    c.up(v);
    assertEquals(DATA, c.getArea());
    assertEquals(99, c.getRow());
  }

  @Test public void belowMarkerUpAndLocked() {
    ScreenCursor.View v = end();
    ScreenCursor c = ScreenCursor.atBelow(2, 10);
    c.up(v);
    assertEquals(BELOW, c.getArea());
    assertEquals(1, c.getRow());
    c.up(v);
    assertEquals(BOTMARK, c.getArea());
    assertEquals(10, c.getCol());
    assertTrue(ScreenCursor.atBelow(1, 0).isProtected()); // typing below locks
    // no spare rows: bottom marker exits straight to row 1
    ScreenCursor.View tight = new ScreenCursor.View(90, 22, 72, 100, 0, 73, false, true, 80, 80, 0,
        new boolean[100], 90, 99);
    ScreenCursor d = ScreenCursor.atBotMarker(5);
    d.down(tight);
    assertEquals(TITLE, d.getArea());
  }

  @Test public void arrowsSkipHiddenRows() {
    boolean[] ex = new boolean[100];
    ex[5] = ex[6] = ex[7] = true; // hidden run
    ScreenCursor.View v = new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, false, 80, 80, 0,
        ex, 0, 21);
    ScreenCursor c = ScreenCursor.atData(4, 10);
    c.down(v);
    assertEquals(DATA, c.getArea());
    assertEquals(8, c.getRow()); // jumps the hidden run
    c.up(v);
    assertEquals(DATA, c.getArea());
    assertEquals(4, c.getRow());
    ScreenCursor t = ScreenCursor.atData(8, 10);
    t.tab(v); // text -> next visible prefix
    assertEquals(DATA, t.getArea());
    assertEquals(9, t.getRow());
    assertEquals(1, t.getCol()); // the first prefix cell (col 2)
  }

  @Test public void noScrollFromArrows() {
    ScreenCursor.View v = top();
    ScreenCursor c = ScreenCursor.atData(0, 0);
    c.up(v); // to marker, not scrolling
    assertEquals(TOPMARK, c.getArea());
    // viewport untouched (model carries no viewport mutation by construction:
    // topLine/pageCap are final view inputs)
    assertEquals(0, v.topLine);
  }

  @Test public void rightWrapsSameRow() {
    ScreenCursor.View v = top();
    int max = v.maxScreenCol();
    ScreenCursor c = ScreenCursor.atData(5, max - 7); // last visible data cell
    c.right(v);
    assertEquals(DATA, c.getArea());
    assertEquals(5, c.getRow()); // same line...
    assertEquals(1, c.getCol()); // ...extreme left (prefix/command zone)
    c.left(v);
    assertEquals(max, c.getCol()); // back to extreme right, same line
    assertEquals(5, c.getRow());
  }

  @Test public void commandRowFullTraversal() {
    ScreenCursor.View v = top();
    ScreenCursor c = ScreenCursor.atCommand(78); // inside scroll span region
    c.right(v);
    assertEquals(COMMAND, c.getArea());
    assertEquals(79, c.getCol());
    c.right(v);
    assertEquals(COMMAND, c.getArea()); // wraps within the row, labels included
    assertEquals(0, c.getCol());
    c.left(v);
    assertEquals(COMMAND, c.getArea());
    assertEquals(79, c.getCol());
    // crossing a label span keeps the area
    ScreenCursor d = ScreenCursor.atCommand(12); // last label char
    d.right(v);
    assertEquals(COMMAND, d.getArea());
    assertEquals(13, d.getCol()); // first command input cell
  }

  @Test public void tabBoundedByViewport() {
    ScreenCursor.View v = top();
    ScreenCursor c = ScreenCursor.atData(21, 10); // last visible row, text part
    c.tab(v);
    assertEquals(COMMAND, c.getArea()); // wraps to command input, never scrolls
    assertEquals(CmdRow.cmdStart(), c.getCol());
    ScreenCursor d = ScreenCursor.atCommand(20);
    d.shiftTab(v);
    assertEquals(DATA, d.getArea()); // back to last visible row
    assertEquals(21, d.getRow());
    ScreenCursor e = ScreenCursor.atPrefix(0, 0);
    e.shiftTab(v);
    assertEquals(COMMAND, e.getArea()); // first visible prefix -> command input
    assertEquals(CmdRow.cmdStart(), e.getCol());
  }

  @Test public void tabChainCommandScrollMarkersData() {
    ScreenCursor.View v = top(); // top marker shown, no bottom marker
    ScreenCursor c = ScreenCursor.atCommand(CmdRow.cmdStart());
    c.tab(v);
    assertEquals(COMMAND, c.getArea());
    assertEquals(CmdRow.scrollStart(80), c.getCol()); // command -> scroll
    c.tab(v);
    assertEquals(TOPMARK, c.getArea()); // scroll -> top marker
    assertEquals(1, c.getCol());
    c.tab(v);
    assertEquals(DATA, c.getArea()); // top marker -> first prefix
    assertEquals(0, c.getRow());
    assertEquals(1, c.getCol());
    c.tab(v);
    assertEquals(DATA, c.getArea()); // prefix -> data home, same row
    assertEquals(0, c.getRow());
    assertEquals(8, c.getCol());
    c.tab(v);
    assertEquals(DATA, c.getArea()); // text -> next prefix
    assertEquals(1, c.getRow());
    assertEquals(1, c.getCol());
  }

  @Test public void tabChainBottomMarker() {
    ScreenCursor.View v = end(); // no top marker, bottom marker shown
    ScreenCursor c = ScreenCursor.atCommand(CmdRow.scrollStart(80));
    c.tab(v);
    assertEquals(DATA, c.getArea()); // scroll -> first data prefix (no top marker)
    assertEquals(90, c.getRow());
    assertEquals(1, c.getCol());
    ScreenCursor d = ScreenCursor.atData(99, 10); // last visible row, text part
    d.tab(v);
    assertEquals(BOTMARK, d.getArea()); // last row -> bottom marker
    assertEquals(1, d.getCol());
    d.tab(v);
    assertEquals(COMMAND, d.getArea()); // bottom marker -> command line
    assertEquals(CmdRow.cmdStart(), d.getCol());
  }

  @Test public void bottomMarkerOnlyTabAndArrowsStayOnVisibleStops() {
    ScreenCursor.View v = tailOnly();
    ScreenCursor c = ScreenCursor.atCommand(CmdRow.cmdStart());
    c.tab(v);
    assertEquals(COMMAND, c.getArea()); // command -> scroll
    assertEquals(CmdRow.scrollStart(80), c.getCol());
    c.tab(v);
    assertEquals(BOTMARK, c.getArea()); // scroll -> prefix of Bottom of Data
    assertEquals(1, c.getCol());
    c.tab(v);
    assertEquals(COMMAND, c.getArea()); // bottom marker -> command line

    ScreenCursor s = ScreenCursor.atCommand(10);
    s.shiftTab(v);
    assertEquals(BOTMARK, s.getArea()); // reverse chain: command -> bottom marker
    assertEquals(1, s.getCol());

    ScreenCursor d = ScreenCursor.atCommand(5);
    d.down(v);
    assertEquals(BOTMARK, d.getArea()); // arrow down: command -> bottom marker
    d.up(v);
    assertEquals(COMMAND, d.getArea()); // and back, never a data row out of view

    ScreenCursor n = ScreenCursor.atCommand(CmdRow.cmdStart());
    n.newLine(v);
    assertEquals(BOTMARK, n.getArea()); // Enter: command -> bottom marker

    ScreenCursor u = ScreenCursor.atBotMarker(1);
    u.up(v);
    assertEquals(COMMAND, u.getArea()); // no hidden data row above the marker
  }

  @Test public void twoMarkersWithNoVisibleDataSkipStraightToBottom() {
    // top=0 with every row hidden: only the two markers are painted
    ScreenCursor.View v = new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, true, 80, 80, 19,
        new boolean[100], 100, 100);
    ScreenCursor t = ScreenCursor.atTopMarker(1);
    t.tab(v);
    assertEquals(BOTMARK, t.getArea());
    assertEquals(1, t.getCol());
    ScreenCursor d = ScreenCursor.atTopMarker(1);
    d.down(v);
    assertEquals(BOTMARK, d.getArea());
    ScreenCursor n = ScreenCursor.atTopMarker(1);
    n.newLine(v);
    assertEquals(BOTMARK, n.getArea());
  }

  @Test public void protectedCells() {
    assertTrue(ScreenCursor.atTitle(3).isProtected());
    // marker prefix cells are writable command cells, gap on is protected
    // the marker command field is at cols 2-7: writable there, protected on
    assertFalse(ScreenCursor.atTopMarker(1).isProtected());
    assertFalse(ScreenCursor.atTopMarker(6).isProtected());
    assertFalse(ScreenCursor.atBotMarker(4).isProtected());
    assertTrue(ScreenCursor.atTopMarker(7).isProtected());
    assertTrue(ScreenCursor.atBotMarker(8).isProtected());
    assertTrue(ScreenCursor.atGap(2).isProtected());
    assertFalse(ScreenCursor.atPrefix(2, 0).isProtected());
    assertFalse(ScreenCursor.atData(2, 0).isProtected());
    assertFalse(ScreenCursor.atCommand(0).isProtected());
  }

  @Test public void homeGoesToCommandInput() {
    ScreenCursor c = ScreenCursor.atData(50, 40);
    c.home();
    assertEquals(COMMAND, c.getArea());
    assertEquals(CmdRow.cmdStart(), c.getCol()); // caret on input, nothing selected
  }

  private ScreenCursor.View withRuler(int... rows) {
    boolean[] rul = new boolean[100];
    for (int r : rows) rul[r] = true;
    return new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, false, 80, 80, 0,
        new boolean[100], 0, 21, rul);
  }

  @Test public void rulerIsAProtectedStop() {
    ScreenCursor.View v = withRuler(2);
    // down from row 1 lands on the ruler above row 2
    ScreenCursor c = ScreenCursor.atData(1, 10);
    c.down(v);
    assertEquals(RULER, c.getArea());
    assertEquals(2, c.getRow());
    assertEquals(18, c.getCol()); // screen column kept (data col 10 -> screen 18)
    c.down(v); // down again: its own data row
    assertEquals(DATA, c.getArea());
    assertEquals(2, c.getRow());
    c.up(v); // and back up onto the ruler
    assertEquals(RULER, c.getArea());
    assertEquals(2, c.getRow());
    c.up(v); // up from the ruler: previous data row
    assertEquals(DATA, c.getArea());
    assertEquals(1, c.getRow());
    // fully protected + right wraps within the row
    assertTrue(ScreenCursor.atRuler(2, 0).isProtected());
    ScreenCursor r = ScreenCursor.atRuler(2, v.maxScreenCol());
    r.right(v);
    assertEquals(RULER, r.getArea());
    assertEquals(1, r.getCol()); // the first prefix cell (col 2)
    // TAB skips the protected ruler, landing on its line's prefix
    ScreenCursor t = ScreenCursor.atRuler(2, 3);
    t.tab(v);
    assertEquals(DATA, t.getArea());
    assertEquals(2, t.getRow());
    assertEquals(1, t.getCol());
  }

  @Test public void firstRowRulerIsReachedFromTopMarker() {
    ScreenCursor.View v = withRuler(0);
    ScreenCursor c = ScreenCursor.atTopMarker(5);
    c.down(v);
    assertEquals(RULER, c.getArea());
    assertEquals(0, c.getRow());
    c.up(v); // no previous row: back to the top marker
    assertEquals(TOPMARK, c.getArea());
  }

  private ScreenCursor.View withBnds(int... rows) {
    boolean[] bnds = new boolean[100];
    for (int r : rows) bnds[r] = true;
    return new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, false, 80, 80, 0,
        new boolean[100], 0, 21, null, null, bnds);
  }

  @Test public void theBoundaryRowIsACursorStop() {
    ScreenCursor.View v = withBnds(2);
    // up from the data row lands on the =BNDS> row above it
    ScreenCursor c = ScreenCursor.atData(2, 10);
    c.up(v);
    assertEquals(BNDS, c.getArea());
    assertEquals(2, c.getRow());
    assertEquals(18, c.getCol()); // screen column kept
    c.down(v); // down again: its own data row
    assertEquals(DATA, c.getArea());
    assertEquals(2, c.getRow());
    c.up(v);
    assertEquals(BNDS, c.getArea());
    c.up(v); // up from the boundary row: previous data row
    assertEquals(DATA, c.getArea());
    assertEquals(1, c.getRow());
  }

  @Test public void theBoundaryRowIsNotProtected() {
    ScreenCursor.View v = withBnds(2);
    assertFalse(ScreenCursor.atBnds(2, 10).isProtected()); // the markers are typed here
    // TAB goes to its line's prefix, like the ruler
    ScreenCursor t = ScreenCursor.atBnds(2, 3);
    t.tab(v);
    assertEquals(DATA, t.getArea());
    assertEquals(2, t.getRow());
    assertEquals(1, t.getCol());
    // NEWLINE (HOST Enter) goes to its own line
    ScreenCursor n = ScreenCursor.atBnds(2, 3);
    n.newLine(v);
    assertEquals(DATA, n.getArea());
    assertEquals(2, n.getRow());
    assertEquals(1, n.getCol());
  }

  @Test public void aRulerAndABoundaryRowStackAboveTheSameLine() {
    boolean[] rul = new boolean[100];
    boolean[] bnds = new boolean[100];
    rul[2] = true;
    bnds[2] = true;
    ScreenCursor.View v = new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, false, 80, 80, 0,
        new boolean[100], 0, 21, rul, null, bnds);
    // up from the data row: the boundary row is the closest one
    ScreenCursor c = ScreenCursor.atData(2, 10);
    c.up(v);
    assertEquals(BNDS, c.getArea());
    c.up(v); // then the ruler
    assertEquals(RULER, c.getArea());
    c.up(v); // then the previous data row
    assertEquals(DATA, c.getArea());
    assertEquals(1, c.getRow());
  }

  // 100-line file, rows 5-7 excluded, placeholder for the run painted in the window
  private ScreenCursor.View withPlace() {
    boolean[] ex = new boolean[100];
    ex[5] = ex[6] = ex[7] = true;
    return new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, false, 80, 80, 0,
        ex, 0, 21, null, new int[]{5});
  }

  @Test public void arrowsStopOnThePlaceholder() {
    ScreenCursor.View v = withPlace();
    ScreenCursor c = ScreenCursor.atData(4, 10);
    c.down(v);
    assertEquals(PLACE, c.getArea()); // the message row is the next stop...
    assertEquals(5, c.getRow());      // ...at the run's first hidden row
    assertEquals(18, c.getCol());     // screen column kept (data 10 -> screen 18)
    c.down(v); // the whole collapsed block is crossed in one step
    assertEquals(DATA, c.getArea());
    assertEquals(8, c.getRow());
    ScreenCursor u = ScreenCursor.atData(8, 10);
    u.up(v);
    assertEquals(PLACE, u.getArea());
    assertEquals(5, u.getRow());
    u.up(v);
    assertEquals(DATA, u.getArea());
    assertEquals(4, u.getRow());
    // line-command cells (cols 2-7) writable, the message cells protect the keyboard
    assertFalse(ScreenCursor.atPlace(5, 6).isProtected());
    assertTrue(ScreenCursor.atPlace(5, 7).isProtected());
    assertTrue(ScreenCursor.atPlace(5, 10).isProtected());
    assertTrue(ScreenCursor.atPlace(5, 0).isPlace());
  }

  @Test public void tabChainThroughThePlaceholder() {
    ScreenCursor.View v = withPlace();
    ScreenCursor c = ScreenCursor.atData(4, 10); // text -> placeholder below
    c.tab(v);
    assertEquals(PLACE, c.getArea());
    assertEquals(5, c.getRow());
    assertEquals(1, c.getCol()); // lands on the line-command field
    c.tab(v); // message row -> next visible prefix
    assertEquals(DATA, c.getArea());
    assertEquals(8, c.getRow());
    assertEquals(1, c.getCol());
    ScreenCursor s = ScreenCursor.atPrefix(8, 0); // shift+tab from the row below the run
    s.shiftTab(v);
    assertEquals(PLACE, s.getArea());
    assertEquals(5, s.getRow());
    assertEquals(5, s.getCol()); // the last line-command cell (col 6)
    s.shiftTab(v); // then the visible row above the run, at its data home
    assertEquals(DATA, s.getArea());
    assertEquals(4, s.getRow());
    assertEquals(8, s.getCol());
  }

  @Test public void topMarkerSeesLeadingPlaceholder() {
    boolean[] ex = new boolean[100];
    ex[0] = ex[1] = true; // excluded from line 1: the window opens on the run
    ScreenCursor.View v = new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, false, 80, 80, 0,
        ex, 2, 21, null, new int[]{0});
    ScreenCursor c = ScreenCursor.atTopMarker(3);
    c.down(v);
    assertEquals(PLACE, c.getArea());
    assertEquals(0, c.getRow());
    c.up(v); // nothing above the leading run except the marker
    assertEquals(TOPMARK, c.getArea());
    ScreenCursor t = ScreenCursor.atTopMarker(1);
    t.tab(v); // TAB from the marker stops on the message row too
    assertEquals(PLACE, t.getArea());
    assertEquals(1, t.getCol());
    ScreenCursor p = ScreenCursor.atPlace(0, 0);
    p.down(v); // through the run to the first visible line
    assertEquals(DATA, p.getArea());
    assertEquals(2, p.getRow());
    p.up(v); // back onto the placeholder (its run ends right above row 2)
    assertEquals(PLACE, p.getArea());
    assertEquals(0, p.getRow());
  }

  // ---- empty file: Top and Bottom markers only ----

  private ScreenCursor.View empty() {
    return new ScreenCursor.View(0, 22, 72, 0, 0, 73, true, true, 80, 80, 0,
        new boolean[0], 0, 0);
  }

  @Test public void emptyFileArrowsGoBetweenTheTwoMarkers() {
    ScreenCursor.View v = empty();
    ScreenCursor c = ScreenCursor.atTopMarker(0);
    c.down(v);
    assertEquals(BOTMARK, c.getArea());
    c.up(v);
    assertEquals(TOPMARK, c.getArea());
    ScreenCursor u = ScreenCursor.atTopMarker(0);
    u.up(v); // top marker -> command row
    assertEquals(COMMAND, u.getArea());
  }

  @Test public void theMarkerCaretNeverSitsOnTheTapp() {
    // col 0 is the technical blank: protected and not addressable
    assertEquals(mvsedit.view.ScreenGrid.PREFIX_X0, ScreenCursor.atTopMarker(0).getCol());
    assertEquals(mvsedit.view.ScreenGrid.PREFIX_X0, ScreenCursor.atBotMarker(0).getCol());
    assertEquals(3, ScreenCursor.atTopMarker(3).getCol()); // the prefix cells are untouched
  }

  @Test public void emptyFileTabChainSkipsStraightToBottom() {
    ScreenCursor.View v = empty();
    ScreenCursor t = ScreenCursor.atTopMarker(1);
    t.tab(v);
    assertEquals(BOTMARK, t.getArea());
    assertEquals(1, t.getCol());
    t.tab(v);
    assertEquals(COMMAND, t.getArea());
    ScreenCursor s = ScreenCursor.atCommand(10);
    s.shiftTab(v);
    assertEquals(BOTMARK, s.getArea());
    assertEquals(1, s.getCol()); // the first prefix cell (col 2)
  }

  // ---- HEX RW: the two nibble rows are cursor stops ----

  private ScreenCursor.View hex(int size, boolean showBottom, mvsedit.model.HexMode mode,
      mvsedit.model.HexEdit edit) {
    return new ScreenCursor.View(0, 22, 72, size, 0, 72, true, showBottom, 80, 80, 0,
        mvsedit.view.RowFlags.NONE, 0, size - 1, null, mode, edit);
  }

  @Test public void downWalksCharHighLowThenTheNextRecord() {
    ScreenCursor.View v = hex(3, false, mvsedit.model.HexMode.VERT, mvsedit.model.HexEdit.RW);
    ScreenCursor c = ScreenCursor.atData(0, 3);
    c.down(v);
    assertEquals(HEX, c.getArea());
    assertEquals(0, c.getRow());
    assertEquals(1, c.getPart());   // high nibbles
    assertEquals(11, c.getCol());   // same column as the character
    c.down(v);
    assertEquals(HEX, c.getArea());
    assertEquals(2, c.getPart());   // low nibbles
    c.down(v);
    assertEquals(DATA, c.getArea());
    assertEquals(1, c.getRow());    // the next record
    assertEquals(11, c.getCol());
  }

  @Test public void upWalksLowHighThenTheCharacterAbove() {
    ScreenCursor.View v = hex(3, false, mvsedit.model.HexMode.VERT, mvsedit.model.HexEdit.RW);
    ScreenCursor c = ScreenCursor.atData(1, 3);
    c.up(v);
    assertEquals(HEX, c.getArea());
    assertEquals(0, c.getRow());    // the record above
    assertEquals(2, c.getPart());   // its low-nibble row is right above this line
    c.up(v);
    assertEquals(HEX, c.getArea());
    assertEquals(1, c.getPart());
    c.up(v);
    assertEquals(DATA, c.getArea());
    assertEquals(0, c.getRow());
    assertEquals(11, c.getCol());
    // the first record has nothing above but the top marker
    c.up(v);
    assertEquals(TOPMARK, c.getArea());
  }

  @Test public void theLastLowNibbleRowLeadsToTheBottomMarker() {
    ScreenCursor.View v = hex(3, true, mvsedit.model.HexMode.VERT, mvsedit.model.HexEdit.RW);
    ScreenCursor c = ScreenCursor.atHex(2, 2, 3);
    c.down(v);
    assertEquals(BOTMARK, c.getArea());
    assertEquals(11, c.getCol());
  }

  @Test public void readOnlyRowsAreNotCursorStops() {
    ScreenCursor.View v = hex(3, false, mvsedit.model.HexMode.VERT, mvsedit.model.HexEdit.RO);
    ScreenCursor c = ScreenCursor.atData(0, 3);
    c.down(v);
    assertEquals(DATA, c.getArea());
    assertEquals(1, c.getRow()); // straight to the next record
    c.up(v);
    assertEquals(DATA, c.getArea());
    assertEquals(0, c.getRow());
  }

  @Test public void hexDataRowsAreNeverCursorStops() {
    // the DATA rows are one continuous string, not aligned with the characters
    ScreenCursor.View v = hex(3, false, mvsedit.model.HexMode.DATA, mvsedit.model.HexEdit.RW);
    ScreenCursor c = ScreenCursor.atData(0, 3);
    c.down(v);
    assertEquals(DATA, c.getArea());
    assertEquals(1, c.getRow());
  }

  @Test public void theNibbleRowsHaveNoPrefixArea() {
    ScreenCursor.View v = hex(3, false, mvsedit.model.HexMode.VERT, mvsedit.model.HexEdit.RW);
    ScreenCursor c = ScreenCursor.atHex(0, 1, 0);
    assertEquals(8, c.getCol()); // the first text column
    c.left(v);
    assertEquals(v.maxScreenCol(), c.getCol()); // wraps inside the text
    c.right(v);
    assertEquals(8, c.getCol());
    // and the character row above is reached with the up arrow
    c.up(v);
    assertEquals(DATA, c.getArea());
  }

  @Test public void tabSkipsTheNibbleRows() {
    ScreenCursor.View v = hex(3, false, mvsedit.model.HexMode.VERT, mvsedit.model.HexEdit.RW);
    ScreenCursor c = ScreenCursor.atHex(0, 1, 3);
    c.tab(v);
    assertEquals(DATA, c.getArea());
    assertEquals(1, c.getRow());          // the prefix of the next record
    assertEquals(1, c.getCol());
    ScreenCursor s = ScreenCursor.atHex(1, 2, 3);
    s.shiftTab(v);
    assertEquals(DATA, s.getArea());
    assertEquals(1, s.getRow());          // the prefix of its own record
    assertEquals(1, s.getCol());
  }

  @Test public void newLineFromANibbleRowGoesToTheNextPrefix() {
    ScreenCursor.View v = hex(3, false, mvsedit.model.HexMode.VERT, mvsedit.model.HexEdit.RW);
    ScreenCursor c = ScreenCursor.atHex(0, 2, 3);
    c.newLine(v);
    assertEquals(DATA, c.getArea());
    assertEquals(1, c.getRow());
    assertEquals(1, c.getCol());
  }
}
