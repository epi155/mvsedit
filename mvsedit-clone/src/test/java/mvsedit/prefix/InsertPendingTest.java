package mvsedit.prefix;

import mvsedit.edit.RectBlock;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.model.TabStops;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** ISPF insert sequences: single-I continuation and I[n] batch finalization. */
public class InsertPendingTest {
  private Buffer buffer(String... texts) {
    Buffer b = new Buffer();
    for (String t : texts) b.getLines().add(new Line(t));
    return b;
  }

  private void addPending(Buffer b, int at, String text) {
    Line l = new Line(text);
    l.setPendingInsert(true);
    b.getLines().add(at, l);
  }

  private void addMulti(Buffer b, int at, String text) {
    Line l = new Line(text);
    l.setPendingInsert(true);
    l.setPendingMulti(true);
    b.getLines().add(at, l);
  }

  @Test public void firstNonBlankColumn() {
    assertEquals(-1, InsertPending.firstNonBlank("   "));
    assertEquals(-1, InsertPending.firstNonBlank(""));
    assertEquals(-1, InsertPending.firstNonBlank(null));
    assertEquals(0, InsertPending.firstNonBlank("hello"));
    assertEquals(3, InsertPending.firstNonBlank("   hello"));
    assertEquals(1, InsertPending.firstNonBlank(" x   "));
  }

  @Test public void onlyAnEmptyOrUntouchedMaskedLineIsUntouched() {
    assertTrue(InsertPending.untouched("", ""));
    assertTrue(InsertPending.untouched(null, ""));
    assertFalse(InsertPending.untouched(" ", ""), "a typed space is content");
    assertTrue(InsertPending.untouched("MASK", "MASK"));
    assertTrue(InsertPending.untouched("MASK   ", "MASK"));
    assertFalse(InsertPending.untouched(" ", "MASK"), "a typed space over the mask counts");
  }

  @Test public void aTypedSpaceConsolidatesThePendingLine() {
    Buffer b = buffer("A");
    addPending(b, 1, " ");
    InsertPending.Result r = InsertPending.commit(b, 1);
    assertNotNull(r);
    assertTrue(r.continued, "a typed space is content: the sequence continues");
    assertEquals(3, b.size());
    assertEquals(" ", b.line(1).getText());
    assertFalse(b.line(1).isPendingInsert());
    assertTrue(b.line(2).isPendingInsert());
  }

  @Test public void spaceRowsAreKeptInAnInsertBatch() {
    Buffer b = buffer("A");
    addMulti(b, 1, " ");   // typed space: kept
    addMulti(b, 2, "");    // nothing typed: removed
    InsertPending.MultiResult m = InsertPending.finalizeMulti(b, 1, 1);
    assertNotNull(m);
    assertEquals(1, m.kept);
    assertEquals(1, m.removed);
    assertEquals(2, b.size());
    assertEquals(" ", b.line(1).getText());
    assertFalse(b.line(1).isPendingInsert());
  }

  @Test public void commitWithTextOpensTheNextPendingLineAtTheTextColumn() {
    Buffer b = buffer("A");
    addPending(b, 1, "   hello");
    InsertPending.Result r = InsertPending.commit(b, 1);
    assertNotNull(r);
    assertTrue(r.continued);
    assertEquals(1, r.committedRow);
    assertEquals(2, r.row);
    assertEquals(3, r.col);
    assertFalse(b.line(1).isPendingInsert());       // number visible now
    assertTrue(b.line(2).isPendingInsert());        // fresh pending line below
    assertEquals(3, b.size());
    assertEquals(2, b.getCursorRow());
    assertEquals(3, b.getCursorCol());
    assertTrue(b.isDirty());
  }

  @Test public void blankLineEndsTheSequenceAndRemovesTheLine() {
    Buffer b = buffer("A");
    addPending(b, 1, "");
    InsertPending.Result r = InsertPending.commit(b, 1);
    assertNotNull(r);
    assertFalse(r.continued);
    assertEquals(0, r.row, "the removed row leaves the caret on the line above");
    assertEquals(1, r.committedRow);
    assertEquals(0, r.col);
    assertEquals(1, b.size(), "an empty pending line is not inserted");
    assertEquals("A", b.line(0).getText());
    assertEquals(0, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
    assertFalse(b.isDirty());                        // only the transient flag changed
  }

  @Test public void aBlankContinuationIsRemovedAfterTypingOnTheFirstLine() {
    Buffer b = buffer("A");
    addPending(b, 1, "  text");
    InsertPending.Result r = InsertPending.commit(b, 1);
    assertTrue(r.continued);                          // a fresh pending line was opened
    assertEquals(3, b.size());
    InsertPending.Result end = InsertPending.commit(b, 2);
    assertNotNull(end);
    assertFalse(end.continued);
    assertEquals(2, b.size(), "the blank continuation disappears");
    assertEquals("  text", b.line(1).getText().stripTrailing());
    assertFalse(b.line(1).isPendingInsert());
    assertEquals(1, b.getCursorRow());
  }

  @Test public void onlyThePendingLineIsAffected() {
    Buffer b = buffer("A", "B");
    assertNull(InsertPending.commit(b, 0));
    assertNull(InsertPending.commit(b, -1));
    assertNull(InsertPending.commit(b, 9));
    assertNull(InsertPending.commit(null, 0));
    assertFalse(b.line(0).isPendingInsert());
  }

  @Test public void theNextPendingLineIsEmpty() {
    Buffer b = new Buffer();
    Line p = new Line("");
    p.setPendingInsert(true);
    p.setText("x");
    b.getLines().add(p);
    InsertPending.Result r = InsertPending.commit(b, 0);
    assertNotNull(r);
    assertTrue(r.continued);
    assertEquals("", b.line(1).getText());
    assertEquals(1, r.row);
    assertEquals(0, r.col);
  }

  @Test public void softwareTabsDriveThePendingCaretWithoutWrapping() {
    Buffer b = buffer("A");
    b.getProfile().tabs.set(10, '-');
    b.getProfile().tabs.set(20, '_');
    // caret columns are 0-based (tab columns are 1-based)
    assertEquals(9, InsertPending.firstTabColumn(b.getProfile().tabs, ""));
    assertEquals(9, InsertPending.nextTabColumn(b.getProfile().tabs, "", 0));
    assertEquals(19, InsertPending.nextTabColumn(b.getProfile().tabs, "", 9));
    assertEquals(-1, InsertPending.nextTabColumn(b.getProfile().tabs, "", 19),
        "past the last tab the insert sequence ends (no wrap)");
    assertEquals(-1, InsertPending.firstTabColumn(new TabStops(), ""));
  }

  @Test public void aTabbedContinuationStartsOnTheFirstTab() {
    Buffer b = buffer("A");
    b.getProfile().tabs.set(10, '-');
    addPending(b, 1, "typed");
    InsertPending.Result r = InsertPending.commit(b, 1);
    assertNotNull(r);
    assertTrue(r.continued);
    assertEquals(9, r.col, "the new pending line opens on its first tab");
    assertEquals(9, b.getCursorCol());
    assertEquals("", b.line(2).getText());
  }

  @Test public void tabsWinOverTheMaskForThePendingCaret() {
    Buffer b = maskedBuffer("  :____", "A");
    b.getProfile().tabs.set(10, '-');
    Line p = new Line("  :____");
    p.setPendingInsert(true);
    b.getLines().add(1, p);
    assertEquals(9, InsertPending.initialCaret(b, p));
  }

  @Test public void aSinglePendingLineIsFoundWhereverTheCaretIs() {
    Buffer b = buffer("A", "B");
    assertEquals(-1, InsertPending.singlePendingRow(b));
    addPending(b, 1, "");
    assertEquals(1, InsertPending.singlePendingRow(b));
    addMulti(b, 2, "x");
    assertEquals(1, InsertPending.singlePendingRow(b),
        "I[n] batches are not returned as the single pending line");
  }

  @Test public void theCaretKeepsItsLineWhenAPendingLineIsHandledAway() {
    // removal above the caret: the line below shifts up
    assertEquals(3, InsertPending.awayCaretRow(4, 3, false));
    // committed with a new pending line below: the line below shifts down
    assertEquals(5, InsertPending.awayCaretRow(4, 3, true));
    // caret above the pending line: unchanged either way
    assertEquals(1, InsertPending.awayCaretRow(1, 3, false));
    assertEquals(1, InsertPending.awayCaretRow(1, 3, true));
    // defensive: never negative
    assertEquals(0, InsertPending.awayCaretRow(0, 3, false));
  }

  @Test public void pendingLinesDoNotConsumeAPrefixNumber() {
    Buffer b = buffer("A", "B", "C");
    b.line(1).setPendingInsert(true);
    assertEquals(1, InsertPending.displayNumber(b, 0));
    assertEquals(2, InsertPending.displayNumber(b, 2)); // B (pending) does not count
    b.line(1).setPendingInsert(false);
    assertEquals(3, InsertPending.displayNumber(b, 2)); // committed: numbers shift back
    assertEquals(100, InsertPending.displayNumber(b, 99)); // defensive: out of range
  }

  @Test public void multiBatchKeepsFilledRowsAndRemovesEmptyOnes() {
    Buffer b = buffer("A");
    addMulti(b, 1, "");           // index 1, empty
    addMulti(b, 2, "  keep");     // index 2, kept
    addMulti(b, 3, "");           // index 3, empty
    addMulti(b, 4, "x");          // index 4, kept (caret here)
    addMulti(b, 5, "");           // index 5, empty
    assertTrue(InsertPending.hasMulti(b));

    InsertPending.MultiResult m = InsertPending.finalizeMulti(b, 4, 1);
    assertNotNull(m);
    assertEquals(2, m.kept);
    assertEquals(3, m.removed);
    assertEquals(3, b.size());
    assertEquals("A", b.line(0).getText().stripTrailing());
    assertEquals("  keep", b.line(1).getText().stripTrailing());
    assertEquals("x", b.line(2).getText().stripTrailing());
    for (Line l : b.getLines()) {
      assertFalse(l.isPendingInsert());
      assertFalse(l.isPendingMulti());
    }
    assertEquals(2, m.row); // the "x" line survives, now at index 2
    assertEquals(1, m.col); // caret column preserved
    assertEquals(2, b.getCursorRow());
    assertEquals(1, b.getCursorCol());
    assertTrue(b.isDirty());
    assertEquals("2 lines inserted, 3 deleted", m.message());
    assertFalse(InsertPending.hasMulti(b));
  }

  @Test public void allEmptyMultiRowsLeaveOnlyTheOriginalLines() {
    Buffer b = buffer("A", "B");
    addMulti(b, 1, "");
    addMulti(b, 2, "");
    addMulti(b, 3, "");
    InsertPending.MultiResult m = InsertPending.finalizeMulti(b, 1, 0);
    assertNotNull(m);
    assertEquals(0, m.kept);
    assertEquals(3, m.removed);
    assertEquals(2, b.size());
    assertEquals("A", b.line(0).getText().stripTrailing());
    assertEquals("B", b.line(1).getText().stripTrailing());
    assertEquals(1, m.row); // the line after the removed block
    assertEquals(0, m.col);
    assertEquals("3 lines deleted", m.message());
    assertTrue(b.isDirty());
  }

  @Test public void finalizingAnEmptyBufferIsHandled() {
    Buffer b = new Buffer();
    addMulti(b, 0, "");
    addMulti(b, 1, "");
    InsertPending.MultiResult m = InsertPending.finalizeMulti(b, 0, 0);
    assertNotNull(m);
    assertEquals(0, m.kept);
    assertEquals(2, m.removed);
    assertEquals(0, b.size());
    assertEquals(0, m.row);
    assertEquals(0, b.getCursorRow());
  }

  @Test public void multiFinalizeOnlyTouchesMultiPendingRows() {
    Buffer b = buffer("A", "B", "C");
    b.line(1).setPendingInsert(true); // single-I pending: must stay pending
    InsertPending.MultiResult m = InsertPending.finalizeMulti(b, 0, 0);
    assertNull(m); // nothing multi yet
    addMulti(b, 2, "  x");
    m = InsertPending.finalizeMulti(b, 2, 2);
    assertNotNull(m);
    assertEquals(1, m.kept);
    assertEquals(0, m.removed);
    assertTrue(b.line(1).isPendingInsert()); // single-I row untouched
    assertFalse(b.line(1).isPendingMulti());
    assertFalse(b.line(2).isPendingInsert());
    assertEquals("1 line inserted", m.message());
  }

  @Test public void commitRefusesAMultiPendingLine() {
    Buffer b = buffer("A");
    addMulti(b, 1, "x");
    assertNull(InsertPending.commit(b, 1));
    assertTrue(b.line(1).isPendingInsert());
    assertTrue(b.line(1).isPendingMulti());
  }

  private Buffer maskedBuffer(String mask, String... texts) {
    Buffer b = buffer(texts);
    b.setLrecl(80);
    b.getProfile().mask.setDraft(mask);
    b.getProfile().mask.commit();
    return b;
  }

  @Test public void continuationLineStartsFromTheMask() {
    Buffer b = maskedBuffer("  :____", "A");
    addPending(b, 1, "  :____ edited"); // user typed over the template
    InsertPending.Result r = InsertPending.commit(b, 1);
    assertNotNull(r);
    assertTrue(r.continued);
    assertEquals("  :____ edited", b.line(1).getText());
    assertFalse(b.line(1).isPendingInsert());
    assertEquals("  :____", b.line(2).getText(), "the next pending line is pre-filled too");
    assertTrue(b.line(2).isPendingInsert());
    assertEquals(2, r.row);
    assertEquals(3, r.col, "caret on the first non-blank of the mask, like the initial I");
    assertEquals(2, b.getCursorRow());
    assertEquals(3, b.getCursorCol());
    assertTrue(b.isDirty());
  }

  @Test public void untouchedMaskedLineIsRemovedAndEndsTheSequence() {
    Buffer b = maskedBuffer("  :____", "A");
    addPending(b, 1, "  :____");
    InsertPending.Result r = InsertPending.commit(b, 1);
    assertNotNull(r);
    assertFalse(r.continued);
    assertEquals(1, b.size(), "the untouched pending line disappears");
    assertEquals("A", b.line(0).getText());
    assertEquals(0, b.getCursorRow());
    assertFalse(b.isDirty(), "the line never became real content");
  }

  @Test public void erasedMaskedLineIsRemovedToo() {
    Buffer b = maskedBuffer("  :____", "A");
    addPending(b, 1, "");
    InsertPending.Result r = InsertPending.commit(b, 1);
    assertNotNull(r);
    assertFalse(r.continued);
    assertEquals(1, b.size());
    assertEquals(0, b.getCursorRow());
  }

  @Test public void maskedMultiBatchDropsTheUntouchedRows() {
    Buffer b = maskedBuffer("MASK", "A");
    addMulti(b, 1, "MASK");      // untouched: removed
    addMulti(b, 2, "MASK ok");   // typed over: kept
    addMulti(b, 3, "MASK");      // untouched: removed
    InsertPending.MultiResult m = InsertPending.finalizeMulti(b, 2, 4);
    assertNotNull(m);
    assertEquals(1, m.kept);
    assertEquals(2, m.removed);
    assertEquals(2, b.size());
    assertEquals("MASK ok", b.line(1).getText());
    assertTrue(b.isDirty());
  }

  @Test public void aPastedBlockIsAContiguousBareRun() {
    Buffer b = buffer("X");
    assertNull(InsertPending.bareBlock(b), "no pending rows");
    addPending(b, 1, "L1");
    addPending(b, 2, "L2");
    addPending(b, 3, "L3");
    int[] run = InsertPending.bareBlock(b);
    assertNotNull(run);
    assertEquals(1, run[0]);
    assertEquals(3, run[1]);
    // an I[n] batch is not part of the bare run
    Buffer m = buffer("X");
    addPending(m, 1, "L1");
    addPending(m, 2, "L2");
    addMulti(m, 3, "batch");
    int[] only = InsertPending.bareBlock(m);
    assertNotNull(only);
    assertEquals(1, only[0]);
    assertEquals(2, only[1]);
  }

  @Test public void markPastedTurnsTheWholeBlockPending() {
    Buffer b = buffer("A", "B", "C");
    InsertPending.markPasted(b, 0, 3);
    for (int i = 0; i < 3; i++) {
      assertTrue(b.isPendingInsert(i));
      assertFalse(b.isPendingMulti(i));
    }
    assertEquals(0, InsertPending.bareBlock(b)[0]);
    assertEquals(2, InsertPending.bareBlock(b)[1]);
    InsertPending.markPasted(b, 4, 2); // out of range rows are ignored
    assertEquals(3, b.size());
  }

  @Test public void commitBlockConsolidatesEveryRowAndOpensTheNextPending() {
    Buffer b = new Buffer();
    for (int i = 0; i < 5; i++) addPending(b, i, "L" + (i + 1));
    InsertPending.MultiResult m =
        InsertPending.commitBlock(b, 0, 4, 4, 0);
    assertNotNull(m);
    assertEquals(5, m.kept);
    assertEquals(0, m.removed);
    assertTrue(m.continued);
    assertEquals(6, b.size());
    for (int i = 0; i < 5; i++) {
      assertEquals("L" + (i + 1), b.line(i).getText());
      assertFalse(b.line(i).isPendingInsert(), "pasted row " + i + " is consolidated");
    }
    assertTrue(b.line(5).isPendingInsert(), "a new pending line follows the block");
    assertFalse(b.line(5).isPendingMulti());
    assertEquals(5, m.row);
    assertEquals(5, b.getCursorRow());
    assertTrue(b.isDirty());
    assertEquals("5 lines inserted", m.message());
    int[] rest = InsertPending.bareBlock(b);
    assertNotNull(rest);
    assertEquals(5, rest[0], "only the single continuation row is left pending");
    assertEquals(5, rest[1]);
  }

  @Test public void commitBlockKeepsBlankPastedRowsAndContinuesAfterTheBlock() {
    Buffer b = new Buffer();
    addPending(b, 0, "L1");
    addPending(b, 1, "");       // pasted blank line: kept like the other rows
    addPending(b, 2, "L3");
    addPending(b, 3, "");
    InsertPending.MultiResult m = InsertPending.commitBlock(b, 0, 3, 3, 0);
    assertNotNull(m);
    assertEquals(4, m.kept);
    assertEquals(0, m.removed);
    assertTrue(m.continued);
    assertEquals(5, b.size());
    assertEquals("L1", b.line(0).getText());
    assertEquals("", b.line(1).getText());
    assertEquals("L3", b.line(2).getText());
    assertEquals("", b.line(3).getText());
    assertTrue(b.line(4).isPendingInsert(), "continuation after the pasted block");
    assertEquals(4, m.row);
    assertEquals(4, b.getCursorRow());
  }

  @Test public void commitBlockOfAnAllBlankPasteStillOpensTheContinuation() {
    Buffer b = new Buffer();
    addPending(b, 0, "");
    addPending(b, 1, "");
    InsertPending.MultiResult m = InsertPending.commitBlock(b, 0, 1, 0, 0);
    assertNotNull(m);
    assertEquals(2, m.kept);
    assertEquals(0, m.removed);
    assertTrue(m.continued);
    assertEquals(3, b.size());
    assertTrue(b.line(2).isPendingInsert());
    assertEquals(2, b.getCursorRow());
    assertEquals("2 lines inserted", m.message());
  }

  @Test public void commitBlockKeepsAnOutsideCaretOnItsOwnLine() {
    Buffer b = buffer("above", "L1", "L2", "below");
    b.line(1).setPendingInsert(true);
    b.line(2).setPendingInsert(true);
    InsertPending.MultiResult m = InsertPending.commitBlock(b, 1, 2, 0, 2);
    assertNotNull(m);
    assertTrue(m.continued);
    assertEquals(5, b.size());
    assertEquals(0, m.row, "the caret stays on its own logical line");
    assertEquals(2, m.col);
    assertEquals("above", b.line(0).getText());
    assertEquals("L1", b.line(1).getText());
    assertEquals("L2", b.line(2).getText());
    assertTrue(b.line(3).isPendingInsert());
    assertEquals("below", b.line(4).getText());
  }

  @Test public void theEmptyFileScenarioPastesFiveLinesAndEnterContinuesAfterThem() {
    // I on Top of Data in an empty file: one bare pending row.
    Buffer b = new Buffer();
    Line p = new Line("");
    p.setPendingInsert(true);
    b.getLines().add(p);
    List<String> clip = List.of("L1", "L2", "L3", "L4", "L5");
    assertTrue(RectBlock.paste(b, 0, 0, clip));
    InsertPending.markPasted(b, 0, clip.size());
    assertEquals(5, b.size());
    for (int i = 0; i < 5; i++) {
      assertEquals("L" + (i + 1), b.line(i).getText());
      assertTrue(b.isPendingInsert(i), "pasted row " + i + " is pending");
      assertFalse(b.isPendingMulti(i), "pasted rows use the bare-I continuation");
    }
    int[] run = InsertPending.bareBlock(b);
    assertNotNull(run);
    assertEquals(0, run[0]);
    assertEquals(4, run[1]);

    InsertPending.MultiResult m = InsertPending.commitBlock(b, run[0], run[1], 4, 1);
    assertNotNull(m);
    assertTrue(m.continued);
    assertEquals(5, m.kept);
    assertEquals(6, b.size());
    for (int i = 0; i < 5; i++) {
      assertFalse(b.isPendingInsert(i), "row " + (i + 1) + " is consolidated");
      assertEquals("L" + (i + 1), b.line(i).getText());
    }
    assertTrue(b.isPendingInsert(5), "the continuation is after the fifth pasted row");
    assertEquals(5, b.getCursorRow());
  }
}
