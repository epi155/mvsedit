package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class PrefixEngineTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }
  @Test public void repeatInPlace() {
    Buffer b = buf("AAA", "BBB");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "R2");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok);
    assertEquals(4, b.size());
  }
  @Test public void aBulkRepeatOverTheUndoBudgetSaysTheHistoryWasDropped() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("x".repeat(300)));
    b.setUndoBudget(1000); // one inserted row fits, the second pre-image does not
    Map<Integer,String> m = new HashMap<>(); m.put(0, "R10");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(11, b.size()); // the repeat itself is kept
    assertTrue(r.message.endsWith("- too large for UNDO"), r.message);
    assertTrue(b.isDirty());
    assertFalse(b.undo(), "the oversized step is not undoable");
  }
  @Test public void blockCopyAfter() {
    Buffer b = buf("A", "B", "C", "D");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "CC"); m.put(1, "CC"); m.put(3, "A");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(6, b.size());
  }
  @Test public void moveBefore() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(2, "M"); m.put(0, "B");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size());
    assertTrue(b.line(0).getText().startsWith("C"));
  }
  @Test public void incompleteBlock() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "CC");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertFalse(r.ok);
    assertEquals(2, b.size());
    assertEquals("CC", r.pending.get(0)); // the mark stays until its target arrives
    assertEquals("MOVE/COPY pending", r.message);
  }
  @Test public void deleteAndInsert() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "D");
    new PrefixEngine().apply(b, m);
    assertEquals(2, b.size());
    Map<Integer,String> m2 = new HashMap<>(); m2.put(0, "I2");
    new PrefixEngine().apply(b, m2);
    assertEquals(4, b.size());
  }

  @Test public void aSingleDdWaitsForTheSecondMark() {
    Buffer b = buf("A", "B", "C", "D");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "DD");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertFalse(r.ok);
    assertEquals(4, b.size(), "nothing deleted yet");
    assertEquals("DD", r.pending.get(1));
    assertTrue(r.message.contains("Incomplete DD block"), r.message);
  }

  @Test public void twoDdMarksDeleteTheBlockInBetween() {
    Buffer b = buf("A", "B", "C", "D", "E", "F");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "DD"); m.put(4, "DD");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(2, b.size());
    assertEquals("A", b.text(0));
    assertEquals("F", b.text(1));
    assertTrue(r.message.startsWith("4 lines deleted"), r.message);
  }

  @Test public void aPendingDdPairsWithASecondOneAfterAScrollOrLocate() {
    Buffer b = buf("A", "B", "C", "D", "E", "F", "G", "H");
    // first Enter: one DD stays pending (as after a scroll/LOCATE)
    Map<Integer,String> first = new HashMap<>(); first.put(1, "DD");
    PrefixEngine.Result r1 = new PrefixEngine().apply(b, first);
    assertEquals(8, b.size());
    // second Enter: the mark is still there, the new one completes the block
    Map<Integer,String> both = new HashMap<>(r1.pending);
    both.put(6, "DD");
    PrefixEngine.Result r2 = new PrefixEngine().apply(b, both);
    assertTrue(r2.ok, r2.message);
    assertEquals(2, b.size());
    assertEquals("A", b.text(0));
    assertEquals("H", b.text(1));
  }

  @Test public void ddAndDInTheSameBatchAreMerged() {
    Buffer b = buf("A", "B", "C", "D", "E", "F");
    Map<Integer,String> m = new HashMap<>();
    m.put(1, "DD"); m.put(3, "DD"); // deletes 1..3
    m.put(4, "D2");                  // deletes 4..5, overlapping/extending
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(1, b.size());
    assertEquals("A", b.text(0));
  }

  @Test public void aBlankPrefixCellIsNotACommand() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>();
    m.put(0, "");       // a space typed in the prefix area
    m.put(1, "   ");    // the same, never trimmed by the field
    m.put(2, "D");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(2, b.size());
    assertEquals("A", b.line(0).getText());
    assertEquals("B", b.line(1).getText());
    assertTrue(r.pending.isEmpty(), "a blank cell never stays pending");
  }

  @Test public void aBatchOfOnlyBlankCellsDoesNothing() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok);
    assertEquals("", r.message);
    assertEquals(2, b.size());
    assertTrue(r.pending.isEmpty());
  }

  @Test public void singleInsertLeavesAPendingLineAndPlacesTheCaret() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "I");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size());
    assertTrue(b.line(1).isPendingInsert());
    assertFalse(b.line(0).isPendingInsert());
    assertFalse(b.line(2).isPendingInsert());
    assertEquals(1, r.cursorRow);
    assertEquals(0, r.cursorCol);
    assertEquals(1, b.getCursorRow()); // the buffer caret is already on the pending line
  }

  @Test public void aNewInsertSupersedesABlankPendingLine() {
    Buffer b = buf("A", "B");
    Line stale = new Line("");
    stale.setPendingInsert(true);
    b.getLines().add(1, stale);          // A, pending, B
    Map<Integer,String> m = new HashMap<>(); m.put(2, "I"); // I on B
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size(), "the old blank pending line disappears");
    assertEquals("A", b.line(0).getText());
    assertEquals("B", b.line(1).getText());
    assertTrue(b.line(2).isPendingInsert());
    assertEquals(2, r.cursorRow);
    assertEquals(2, b.getCursorRow());
  }

  @Test public void aNewInsertConsolidatesAPendingSpaceLine() {
    Buffer b = buf("A", "B");
    Line stale = new Line(" ");
    stale.setPendingInsert(true);
    b.getLines().add(1, stale);          // A, pending " ", B
    Map<Integer,String> m = new HashMap<>(); m.put(2, "I"); // I on B
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertFalse(b.line(1).isPendingInsert(), "a typed space becomes a normal line");
    assertEquals(" ", b.line(1).getText());
    assertEquals("B", b.line(2).getText());
    assertTrue(b.line(3).isPendingInsert());
    assertEquals(3, r.cursorRow);
  }

  @Test public void aNewInsertConsolidatesAPendingLineWithText() {
    Buffer b = buf("A", "B");
    Line stale = new Line("typed");
    stale.setPendingInsert(true);
    b.getLines().add(1, stale);          // A, pending "typed", B
    Map<Integer,String> m = new HashMap<>(); m.put(2, "I"); // I on B
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertFalse(b.line(1).isPendingInsert(), "typed row becomes a normal line");
    assertEquals("typed", b.line(1).getText());
    assertEquals("B", b.line(2).getText());
    assertTrue(b.line(3).isPendingInsert(), "the new I opens its pending row after B");
    assertEquals(3, r.cursorRow, "the caret follows the new pending row");
    assertEquals(3, b.getCursorRow());
  }

  @Test public void aNewInsertDropsAPendingLineAboveTheMarkedRow() {
    Buffer b = buf("A", "B", "C");
    Line stale = new Line("");
    stale.setPendingInsert(true);
    b.getLines().add(1, stale);          // A, pending, B, C
    Map<Integer,String> m = new HashMap<>(); m.put(3, "I"); // I on C
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertEquals("A", b.line(0).getText());
    assertEquals("B", b.line(1).getText());
    assertEquals("C", b.line(2).getText());
    assertTrue(b.line(3).isPendingInsert());
    assertEquals(3, r.cursorRow, "the caret follows the new pending row after the shift");
    assertEquals(3, b.getCursorRow());
  }

  @Test public void aNewInsertClosesAnOpenTextEntryArea() {
    Buffer b = buf("A", "B");
    Map<Integer,String> te = new HashMap<>(); te.put(0, "TE2");
    PrefixEngine.Result rt = new PrefixEngine().apply(b, te);
    assertTrue(rt.ok, rt.message);
    assertEquals(4, b.size());                 // A, entry, entry, B
    assertTrue(b.line(1).isTextEntry());
    assertTrue(b.line(2).isTextEntry());
    b.line(1).setText("hello");                // typed text: real content
    Map<Integer,String> m = new HashMap<>(); m.put(3, "I"); // I on B
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size(), "A, hello, B, new pending");
    assertEquals("A", b.line(0).getText());
    assertEquals("hello", b.line(1).getText());
    assertFalse(b.line(1).isTextEntry());
    assertFalse(b.line(1).isPendingInsert());
    assertEquals("B", b.line(2).getText());
    assertTrue(b.line(3).isPendingInsert());
    assertEquals(3, r.cursorRow, "the caret follows the remapped I mark");
  }

  @Test public void aNewTeClosesAPendingCountedInsertBatch() {
    Buffer b = buf("A", "B");
    Map<Integer,String> ins = new HashMap<>(); ins.put(0, "I3");
    assertTrue(new PrefixEngine().apply(b, ins).ok);
    assertEquals(5, b.size());                 // A, 3 pending, B
    for (int i = 1; i <= 3; i++) assertTrue(b.line(i).isPendingMulti());
    Map<Integer,String> te = new HashMap<>(); te.put(0, "TE2");
    PrefixEngine.Result r = new PrefixEngine().apply(b, te);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size(), "blank I[n] rows removed, the TE rows added");
    assertEquals("A", b.line(0).getText());
    assertTrue(b.line(1).isTextEntry());
    assertTrue(b.line(2).isTextEntry());
    for (int i = 1; i <= 2; i++)
      assertTrue(b.line(i).isPendingMulti(), "only the new TE block is pending");
    assertEquals("B", b.line(3).getText());
    assertFalse(b.line(3).isPendingInsert());
  }

  @Test public void aNewInsertClosesAPendingCountedInsertBatch() {
    Buffer b = buf("A", "B");
    Map<Integer,String> ins = new HashMap<>(); ins.put(0, "I3");
    assertTrue(new PrefixEngine().apply(b, ins).ok);
    assertEquals(5, b.size());
    Map<Integer,String> m = new HashMap<>(); m.put(4, "I"); // I on B
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size(), "the old blank batch disappears");
    assertEquals("A", b.line(0).getText());
    assertEquals("B", b.line(1).getText());
    assertTrue(b.line(2).isPendingInsert());
    assertFalse(b.line(2).isPendingMulti());
    assertEquals(2, r.cursorRow);
  }

  @Test public void aNewInsertConsolidatesTypedRowsOfAPendingBatch() {
    Buffer b = buf("A", "B");
    Map<Integer,String> ins = new HashMap<>(); ins.put(0, "I3");
    assertTrue(new PrefixEngine().apply(b, ins).ok);
    b.line(2).setText("typed");                // one row of the batch has text
    Map<Integer,String> m = new HashMap<>(); m.put(4, "I"); // I on B
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size(), "A, blank pending, typed, B, new pending -> blank removed");
    assertEquals("A", b.line(0).getText());
    assertEquals("typed", b.line(1).getText());
    assertFalse(b.line(1).isPendingInsert());
    assertEquals("B", b.line(2).getText());
    assertTrue(b.line(3).isPendingInsert());
    assertEquals(3, r.cursorRow);
  }

  @Test public void aNewTeClosesABarePendingInsert() {
    Buffer b = buf("A", "B");
    Map<Integer,String> ins = new HashMap<>(); ins.put(0, "I");
    assertTrue(new PrefixEngine().apply(b, ins).ok);
    assertEquals(3, b.size());                 // A, pending, B
    Map<Integer,String> te = new HashMap<>(); te.put(0, "TE2");
    PrefixEngine.Result r = new PrefixEngine().apply(b, te);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size(), "the bare pending line disappears");
    assertEquals("A", b.line(0).getText());
    assertTrue(b.line(1).isTextEntry());
    assertTrue(b.line(2).isTextEntry());
    assertEquals("B", b.line(3).getText());
  }

  @Test public void theTextSplitFollowsItsLineAfterClosingABlock() {
    Buffer b = buf("A", "hello");
    Map<Integer,String> ins = new HashMap<>(); ins.put(0, "I");
    assertTrue(new PrefixEngine().apply(b, ins).ok);
    assertEquals(3, b.size());                 // A, pending, hello
    Map<Integer,String> m = new HashMap<>(); m.put(2, "TS"); // TS on hello
    PrefixEngine.Result r = new PrefixEngine().apply(b, m, 2, 2); // caret at col 2
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size(), "A, he, pending, llo");
    assertEquals("A", b.line(0).getText());
    assertEquals("he", b.line(1).getText());
    assertTrue(b.line(2).isPendingInsert());
    assertEquals("llo", b.line(3).getText());
    assertEquals(1, r.cursorRow, "the split head kept its own line");
    assertEquals(2, r.cursorCol);
  }

  @Test public void countedInsertLeavesEveryLinePendingInOneBatch() {    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "I3");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok);
    assertEquals(5, b.size());
    for (int i = 1; i <= 3; i++) {
      assertTrue(b.line(i).isPendingInsert());
      assertTrue(b.line(i).isPendingMulti());
    }
    assertFalse(b.line(0).isPendingInsert());
    assertFalse(b.line(4).isPendingInsert());
    assertEquals(1, r.cursorRow); // topmost pending line
    assertEquals(1, b.getCursorRow());
    Map<Integer,String> m2 = new HashMap<>(); m2.put(0, "I1"); // explicit count 1: plain insert
    PrefixEngine.Result r2 = new PrefixEngine().apply(b, m2);
    assertEquals(-1, r2.cursorRow);
    assertFalse(b.line(1).isPendingInsert());
  }
  @Test public void shiftAndCase() {
    Buffer b = buf("  abc", "abc");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "<2"); m.put(1, "UC");
    new PrefixEngine().apply(b, m);
    assertTrue(b.line(0).getText().startsWith("abc"));
    assertEquals("ABC", b.line(1).getText().trim());
  }

  /** UC[n]/LC[n] convert the marked row and the n-1 rows below it. */
  @Test public void caseCountConvertsTheFollowingRows() {
    Buffer b = buf("abc", "def", "ghi");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "UC2");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("ABC", b.line(0).getText());
    assertEquals("DEF", b.line(1).getText());
    assertEquals("ghi", b.line(2).getText(), "only two rows are converted");

    Map<Integer,String> m2 = new HashMap<>(); m2.put(1, "LC3"); // a count past the end
    assertTrue(new PrefixEngine().apply(b, m2).ok);
    assertEquals("def", b.line(1).getText());
    assertEquals("ghi", b.line(2).getText());
  }

  /** UCC/UCUC mark a block with two marks, like CC; both spellings mix. */
  @Test public void caseBlockConvertsTheMarkedBlock() {
    Buffer b = buf("abc", "def", "ghi", "jkl");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "UCC"); m.put(2, "UCUC");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("ABC", b.line(0).getText());
    assertEquals("DEF", b.line(1).getText());
    assertEquals("GHI", b.line(2).getText());
    assertEquals("jkl", b.line(3).getText());

    Map<Integer,String> m2 = new HashMap<>(); m2.put(1, "LCC"); m2.put(3, "LCLC");
    assertTrue(new PrefixEngine().apply(b, m2).ok);
    assertEquals("def", b.line(1).getText());
    assertEquals("ghi", b.line(2).getText());
    assertEquals("jkl", b.line(3).getText());
  }

  /** A lone block mark waits (and changes nothing) like a lone CC/DD. */
  @Test public void aLoneCaseBlockMarkWaitsForItsPartner() {
    Buffer b = buf("abc", "def", "ghi");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "UCC");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertFalse(r.ok);
    assertEquals("abc", b.line(0).getText(), "nothing converted yet");
    assertEquals("UCC", r.pending.get(0));
    assertTrue(r.message.contains("Incomplete UCC block"), r.message);

    Map<Integer,String> next = new HashMap<>(r.pending);
    next.put(2, "UCUC");
    PrefixEngine.Result r2 = new PrefixEngine().apply(b, next);
    assertTrue(r2.ok, r2.message);
    assertEquals("ABC", b.line(0).getText());
    assertEquals("DEF", b.line(1).getText());
    assertEquals("GHI", b.line(2).getText());
  }

  /** The whole batch is one undo step, single or block. */
  @Test public void caseConversionIsOneUndoStep() {
    Buffer b = buf("ABC", "DEF", "GHI");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "LCC"); m.put(2, "LCLC");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("abc", b.line(0).getText());
    assertEquals("def", b.line(1).getText());
    assertEquals("ghi", b.line(2).getText());
    assertTrue(b.undo());
    assertEquals("ABC", b.line(0).getText());
    assertEquals("DEF", b.line(1).getText());
    assertEquals("GHI", b.line(2).getText());
  }

  @Test public void columnShiftUsesBoundsAndDeletesAtTheBound() {
    Buffer b = buf("ABCDEF");
    b.getProfile().leftBound = 2;
    b.getProfile().rightBound = 6;
    Map<Integer,String> m = new HashMap<>(); m.put(0, "(");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("ADEF", b.line(0).getText().trim());

    Buffer b2 = buf("ABCDEF");
    b2.getProfile().leftBound = 2;
    b2.getProfile().rightBound = 6;
    Map<Integer,String> m2 = new HashMap<>(); m2.put(0, ")");
    assertTrue(new PrefixEngine().apply(b2, m2).ok);
    assertEquals("A  BCD", b2.line(0).getText().trim());
  }
  @Test public void dataShiftFlagsIncompleteLinesWithErr() {
    Buffer b = buf("LABEL: BODY");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "<5");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("Data shifting incomplete", r.message);
    assertEquals("==ERR>", b.line(0).getChangeFlag());
    assertTrue(b.line(0).getText().startsWith("LABEL: BODY"));
  }
  @Test public void dataShiftRightMovesTheBody() {
    Buffer b = buf("  BODY");
    Map<Integer,String> m = new HashMap<>(); m.put(0, ">2");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(b.line(0).getText().startsWith("    BODY"));
    assertNull(b.line(0).getChangeFlag());
  }
  @Test public void dataShiftFollowsTheBoundsWindow() {
    // a COBOL comment line: the marker in column 7 is inside the window, so the
    // line is a comment and is never shifted
    String title = "      *            F U N Z I O N E   D E L  P R O G R A M M A    ";
    Buffer b = buf(title);
    b.getProfile().leftBound = 1;
    b.getProfile().rightBound = 80;
    Map<Integer,String> m = new HashMap<>(); m.put(0, ">10");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(title, b.line(0).getText());
    assertNull(b.line(0).getChangeFlag());
  }

  @Test public void dataShiftRightWithoutRoomFlagsTheLineAndMovesNothing() {
    // the limits 15..45 leave no room for the body (it starts in column 20)
    String title = "      *            F U N Z I O N E   D E L  P R O G R A M M A    ";
    Buffer b = buf(title);
    b.getProfile().leftBound = 15;
    b.getProfile().rightBound = 45;
    Map<Integer,String> m = new HashMap<>(); m.put(0, ">10");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("Data shifting incomplete", r.message);
    assertEquals(title, b.line(0).getText()); // nothing moved
    assertEquals("==ERR>", b.line(0).getChangeFlag());
  }

  @Test public void dataShiftLeftIsPartialAndKeepsTheInnerSpacing() {
    // the body starts in column 20, the left limit is column 15: only 5 columns
    // are available, so the shift is partial and the line is flagged
    String title = "      *            F U N Z I O N E   D E L  P R O G R A M M A    ";
    Buffer b = buf(title);
    b.getProfile().leftBound = 15;
    b.getProfile().rightBound = 45;
    Map<Integer,String> m = new HashMap<>(); m.put(0, "<10");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("Data shifting incomplete", r.message);
    String out = b.line(0).getText();
    assertEquals(14, out.indexOf('F'));  // the body reached the left limit
    assertEquals(6, out.indexOf('*'));   // the marker did not move
    assertEquals(3, out.indexOf("D E L") - out.indexOf("N E") - 3); // inner spacing kept
    assertEquals("==ERR>", b.line(0).getChangeFlag());
  }

  @Test public void shiftBlocksShareTheirAmountAndRejectConflicts() {    Buffer b = buf("  A", "  B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "((1"); m.put(1, "((");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(b.line(0).getText().startsWith(" A"));
    assertTrue(b.line(1).getText().startsWith(" B"));

    Buffer b2 = buf("  A", "  B");
    Map<Integer,String> m2 = new HashMap<>(); m2.put(0, "<<3"); m2.put(1, "<<4");
    PrefixEngine.Result r2 = new PrefixEngine().apply(b2, m2);
    assertEquals("Conflicting shift amounts", r2.message);
    assertTrue(b2.line(0).getText().startsWith("  A"));
    assertTrue(b2.line(1).getText().startsWith("  B"));
  }
  @Test public void markerInsertTop() {
    Buffer b = buf("A", "B");
    PrefixEngine.Result r = new PrefixEngine().applyMarkers(b, "I3", "");
    assertTrue(r.ok, r.message);
    assertEquals(5, b.size());
    for (int i = 0; i < 3; i++) {
      assertTrue(b.line(i).getText().isBlank());
      assertTrue(b.line(i).isPendingInsert()); // I3: the whole batch is pending
      assertTrue(b.line(i).isPendingMulti());
    }
    assertTrue(b.line(3).getText().startsWith("A"));
    assertEquals(0, b.getCursorRow());
    assertEquals(0, b.getTopLine());
    assertTrue(b.isDirty());
  }
  @Test public void markerInsertCreatesTheFirstLineOfAnEmptyFile() {
    Buffer b = new Buffer(); // no lines at all (argument-less launch)
    assertEquals(0, b.size());
    PrefixEngine.Result r = new PrefixEngine().applyMarkers(b, "I", "");
    assertTrue(r.ok, r.message);
    assertEquals(1, b.size());
    assertTrue(b.line(0).getText().isBlank());
    assertTrue(b.line(0).isPendingInsert()); // bare I stays pending
    assertFalse(b.line(0).isPendingMulti()); // single-line continuation, not a batch
    assertEquals(0, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
    assertEquals(0, b.getTopLine());
    assertTrue(b.isDirty());
  }
  @Test public void markerAfterTopAndBeforeBottom() {
    // A on Top folds to B on sentinel -1, B on Bottom folds to A on sentinel size
    java.util.Map<Integer, String> rows = new java.util.HashMap<>();
    rows.put(1, "C");
    PrefixEngine.foldMarkerTargets(rows, "a", "", 3);
    assertEquals("B", rows.get(-1));
    Buffer b = buf("A", "B", "C");
    PrefixEngine.Result r = new PrefixEngine().apply(b, rows);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertTrue(b.line(0).getText().startsWith("B")); // row 2 copied before line 1
    assertTrue(b.line(2).getText().startsWith("B")); // source still there (copy)
    java.util.Map<Integer, String> rows2 = new java.util.HashMap<>();
    rows2.put(0, "M");
    PrefixEngine.foldMarkerTargets(rows2, "", "B", 2);
    assertEquals("A", rows2.get(2));
    Buffer b2 = buf("A", "B");
    PrefixEngine.Result r2 = new PrefixEngine().apply(b2, rows2);
    assertTrue(r2.ok, r2.message);
    assertEquals(2, b2.size());
    assertTrue(b2.line(0).getText().startsWith("B")); // moved after last
    assertTrue(b2.line(1).getText().startsWith("A"));
  }
  @Test public void markerFoldTargetsAndIgnores() {
    java.util.Map<Integer, String> rows = new java.util.HashMap<>();
    rows.put(2, "C");
    PrefixEngine.foldMarkerTargets(rows, "a", "", 3); // Top-A -> B on sentinel -1
    assertEquals("B", rows.get(-1));
    PrefixEngine.foldMarkerTargets(rows, "", "B", 3); // Bottom-B -> A on sentinel size
    assertEquals("A", rows.get(3));
    java.util.Map<Integer, String> rows2 = new java.util.HashMap<>();
    PrefixEngine.foldMarkerTargets(rows2, "I3", "", 3); // inserts are not folded
    assertTrue(rows2.isEmpty());
    PrefixEngine.foldMarkerTargets(rows2, "", "", 3);
    PrefixEngine.foldMarkerTargets(rows2, "C", "X", 3); // other ops ignored here
    assertTrue(rows2.isEmpty());
  }
  @Test public void singleLineCopyBothWays() {
    // C on the only line + A on Top: duplicate before line 1 (no conflict)
    java.util.Map<Integer, String> rows = new java.util.HashMap<>();
    rows.put(0, "C");
    PrefixEngine.foldMarkerTargets(rows, "A", "", 1);
    Buffer b = buf("Hello");
    PrefixEngine.Result r = new PrefixEngine().apply(b, rows);
    assertTrue(r.ok, r.message);
    assertEquals(2, b.size());
    assertTrue(b.line(0).getText().startsWith("Hello"));
    assertTrue(b.line(1).getText().startsWith("Hello"));
    // C on the only line + B on Bottom: duplicate after line 1
    java.util.Map<Integer, String> rows2 = new java.util.HashMap<>();
    rows2.put(0, "C");
    PrefixEngine.foldMarkerTargets(rows2, "", "B", 1);
    Buffer b2 = buf("Hello");
    PrefixEngine.Result r2 = new PrefixEngine().apply(b2, rows2);
    assertTrue(r2.ok, r2.message);
    assertEquals(2, b2.size());
    assertTrue(b2.line(1).getText().startsWith("Hello"));
    // M on the only line + B on Bottom: move onto itself (no-op, still ok)
    java.util.Map<Integer, String> rows3 = new java.util.HashMap<>();
    rows3.put(0, "M");
    PrefixEngine.foldMarkerTargets(rows3, "", "B", 1);
    Buffer b3 = buf("Hello");
    PrefixEngine.Result r3 = new PrefixEngine().apply(b3, rows3);
    assertTrue(r3.ok, r3.message);
    assertEquals(1, b3.size());
    assertTrue(b3.line(0).getText().startsWith("Hello"));
  }
  @Test public void blockCopyToTopMarker() {
    java.util.Map<Integer, String> rows = new java.util.HashMap<>();
    rows.put(1, "CC"); rows.put(2, "CC");
    PrefixEngine.foldMarkerTargets(rows, "A", "", 4);
    Buffer b = buf("A", "B", "C", "D");
    PrefixEngine.Result r = new PrefixEngine().apply(b, rows);
    assertTrue(r.ok, r.message);
    assertEquals(6, b.size());
    assertTrue(b.line(0).getText().startsWith("B"));
    assertTrue(b.line(1).getText().startsWith("C"));
  }
  @Test public void rrDuplicatesBlockWithoutTarget() {
    Buffer b = buf("A", "B", "C", "D");
    java.util.Map<Integer, String> m = new java.util.HashMap<>();
    m.put(1, "RR"); m.put(2, "RR");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(6, b.size());
    assertTrue(b.line(3).getText().startsWith("B")); // block repeated right after
    assertTrue(b.line(4).getText().startsWith("C"));
    assertTrue(b.line(5).getText().startsWith("D"));
    assertTrue(b.undo());
    assertEquals(4, b.size());
  }
  @Test public void rrRepeatsTheBlockAsManyTimesAsItsCount() {
    Buffer b = buf("A", "B", "C", "D");
    java.util.Map<Integer, String> m = new java.util.HashMap<>();
    m.put(1, "RR3"); m.put(2, "RR3");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(10, b.size()); // 4 lines + 3 copies of B,C
    assertTrue(b.line(3).getText().startsWith("B"));
    assertTrue(b.line(4).getText().startsWith("C"));
    assertTrue(b.line(8).getText().startsWith("C"));
    assertTrue(b.line(9).getText().startsWith("D")); // block repeated before D
    assertTrue(b.undo());
    assertEquals(4, b.size());
  }
  @Test public void rrTakesTheCountFromEitherMark() {
    Buffer b = buf("A", "B", "C", "D");
    java.util.Map<Integer, String> m = new java.util.HashMap<>();
    m.put(1, "RR"); m.put(2, "RR2"); // count only on the last mark
    assertTrue(new PrefixEngine().apply(b, m).ok);
    assertEquals(8, b.size()); // 4 + 2 copies of B,C
  }
  @Test public void repeatCommandsNeverServeATarget() {
    // ISPF: R/RR repeat only, they are not copy sources -> the A waits
    Buffer b = buf("A", "B", "C", "D");
    java.util.Map<Integer, String> m = new java.util.HashMap<>();
    m.put(0, "RR"); m.put(1, "RR"); m.put(3, "A");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertFalse(r.ok);
    assertEquals("No source for A/B/O target", r.message);
    assertEquals(6, b.size()); // the block still repeats once, right after itself
    assertTrue(b.line(2).getText().startsWith("A"));
    assertEquals("A", r.pending.get(3)); // the target waits for a source
    // same for a single R next to a target
    Buffer b2 = buf("A", "B");
    java.util.Map<Integer, String> m2 = new java.util.HashMap<>();
    m2.put(0, "R"); m2.put(1, "A");
    PrefixEngine.Result r2 = new PrefixEngine().apply(b2, m2);
    assertFalse(r2.ok);
    assertEquals(3, b2.size()); // A repeated in place, nothing copied
    assertTrue(b2.line(1).getText().startsWith("A"));
  }
  @Test public void labelDefineAndMove() {
    Buffer b = buf("A", "B", "C");
    java.util.Map<Integer, String> m = new java.util.HashMap<>();
    m.put(1, ".here");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("HERE", b.line(1).getLabel());
    assertTrue(r.message.contains(".HERE"), r.message);
    // redefine elsewhere: first definition removed (unique)
    java.util.Map<Integer, String> m2 = new java.util.HashMap<>();
    m2.put(2, ".here");
    PrefixEngine.Result r2 = new PrefixEngine().apply(b, m2);
    assertTrue(r2.ok, r2.message);
    assertNull(b.line(1).getLabel());
    assertEquals("HERE", b.line(2).getLabel());
  }
  @Test public void labelTravelsWithMove() {
    Buffer b = buf("A", "B", "C");
    // Enter 1: bookmark row 3 (session persistence across Enters)
    java.util.Map<Integer, String> m1 = new java.util.HashMap<>();
    m1.put(2, ".top");
    assertTrue(new PrefixEngine().apply(b, m1).ok);
    // Enter 2: move the labeled line after row 2
    java.util.Map<Integer, String> m2 = new java.util.HashMap<>();
    m2.put(2, "M");
    m2.put(1, "B");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m2);
    assertTrue(r.ok, r.message);
    assertTrue(b.line(1).getText().startsWith("C")); // moved line
    assertEquals("TOP", b.line(1).getLabel()); // label travels on the Line object
  }
  @Test public void rrOrderIndependentAndSingleRejected() {
    // reverse insertion order (HashMap): same block duplicated
    Buffer b = buf("A", "B", "C");
    java.util.Map<Integer, String> m = new java.util.HashMap<>();
    m.put(2, "RR"); m.put(0, "RR");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(6, b.size());
    assertTrue(b.line(0).getText().startsWith("A"));
    assertTrue(b.line(3).getText().startsWith("A"));
    // lone RR is an incomplete block
    Buffer b2 = buf("A", "B");
    java.util.Map<Integer, String> m2 = new java.util.HashMap<>();
    m2.put(0, "RR");
    PrefixEngine.Result r2 = new PrefixEngine().apply(b2, m2);
    assertFalse(r2.ok);
    assertEquals(2, b2.size());
    assertEquals("RR", r2.pending.get(0)); // waits for the second mark
  }
  @Test public void colsInsertsRulerAboveTheLine() {
    Buffer b = buf("A", "B", "C");
    java.util.Map<Integer, String> m = new java.util.HashMap<>();
    m.put(1, "COLS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(b.line(1).isRulerAbove());
    assertFalse(b.line(0).isRulerAbove());
    assertFalse(b.line(2).isRulerAbove());
    // more rulers allowed: one per COLS line command
    java.util.Map<Integer, String> m2 = new java.util.HashMap<>();
    m2.put(2, "COLS");
    assertTrue(new PrefixEngine().apply(b, m2).ok);
    assertTrue(b.line(2).isRulerAbove());
    assertTrue(b.line(1).isRulerAbove());
  }
  @Test public void markerTextEntryOpensAnAreaAtTheTop() {
    Buffer b = buf("A", "B");
    PrefixEngine.Result r = new PrefixEngine().applyMarkers(b, "TE3", "");
    assertTrue(r.ok, r.message);
    assertEquals(5, b.size());
    for (int i = 0; i < 3; i++) {
      assertTrue(b.line(i).getText().isBlank());
      assertTrue(b.line(i).isTextEntry());
      assertTrue(b.line(i).isPendingInsert());
      assertTrue(b.line(i).isPendingMulti());
    }
    assertFalse(b.line(3).isTextEntry());
    assertEquals("A", b.line(3).getText());
    assertEquals("Text entry mode: type, Enter ends it", r.message);
    assertEquals(0, r.cursorRow);
    assertEquals(0, b.getCursorRow());
    assertEquals(0, b.getTopLine());
    assertTrue(b.isDirty());
  }

  @Test public void bareMarkerTeFillsTheVisibleRows() {
    Buffer b = buf("A");
    PrefixEngine.Result r = new PrefixEngine().applyMarkers(b, "TE", "", 4);
    assertTrue(r.ok, r.message);
    assertEquals(5, b.size()); // 4 entry rows + A
    for (int i = 0; i < 4; i++) assertTrue(b.line(i).isTextEntry());
    assertEquals("A", b.line(4).getText());
  }

  @Test public void markerTeClosesTheBlockStillOpen() {
    Buffer b = buf("A", "B");
    Map<Integer,String> te = new HashMap<>(); te.put(0, "TE2");
    assertTrue(new PrefixEngine().apply(b, te).ok);   // area under A
    b.line(1).setText("typed");
    PrefixEngine.Result r = new PrefixEngine().applyMarkers(b, "TE2", "");
    assertTrue(r.ok, r.message);
    // the old area is flowed: A, typed, B, then the new top area
    assertEquals(5, b.size());
    assertTrue(b.line(0).isTextEntry());
    assertTrue(b.line(1).isTextEntry());
    assertEquals("A", b.line(2).getText());
    assertEquals("typed", b.line(3).getText());
    assertEquals("B", b.line(4).getText());
    assertFalse(b.line(3).isTextEntry());
  }

  @Test public void markerInsertClosesTheBlockStillOpen() {
    Buffer b = buf("A", "B");
    Map<Integer,String> ins = new HashMap<>(); ins.put(0, "I3");
    assertTrue(new PrefixEngine().apply(b, ins).ok);
    PrefixEngine.Result r = new PrefixEngine().applyMarkers(b, "I", "");
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size(), "the old batch gone: one top pending, A, B");
    assertEquals(0, r.cursorRow);
    assertTrue(b.line(0).isPendingInsert());
    assertFalse(b.line(0).isPendingMulti());
    assertEquals("A", b.line(1).getText());
    assertEquals("B", b.line(2).getText());
  }

  @Test public void markerRejectsOtherOps() {
    Buffer b = buf("A");
    assertFalse(new PrefixEngine().applyMarkers(b, "C", "").ok);
    assertFalse(new PrefixEngine().applyMarkers(b, "D", "").ok);
    assertFalse(new PrefixEngine().applyMarkers(b, "I0", "").ok);
    assertFalse(new PrefixEngine().applyMarkers(b, "Ix", "").ok);
    assertFalse(new PrefixEngine().applyMarkers(b, "TE0", "").ok);
    assertFalse(new PrefixEngine().applyMarkers(b, "TEx", "").ok);
    assertFalse(new PrefixEngine().applyMarkers(b, "", "A").ok);
    assertFalse(new PrefixEngine().applyMarkers(b, "", "I").ok);
    assertFalse(new PrefixEngine().applyMarkers(b, "", "TE").ok);
    assertEquals(1, b.size()); // rejected: buffer untouched
    PrefixEngine.Result r = new PrefixEngine().applyMarkers(b, "", "");
    assertTrue(r.ok); // nothing pending: no-op
  }
  @Test public void cutSourceBlockCopy() {
    Map<Integer,String> m = new HashMap<>(); m.put(0, "CC"); m.put(1, "CC");
    PrefixEngine.CutSource s = PrefixEngine.cutSource(m);
    assertTrue(s.ok, s.message);
    assertFalse(s.move);
    assertEquals(java.util.List.of(0, 1), s.rows);
  }
  @Test public void cutSourceSingleMoveWithCount() {
    Map<Integer,String> m = new HashMap<>(); m.put(2, "M3");
    PrefixEngine.CutSource s = PrefixEngine.cutSource(m);
    assertTrue(s.ok, s.message);
    assertTrue(s.move);
    assertEquals(java.util.List.of(2, 3, 4), s.rows);
  }
  @Test public void cutSourceSingleCopy() {
    Map<Integer,String> m = new HashMap<>(); m.put(1, "C");
    PrefixEngine.CutSource s = PrefixEngine.cutSource(m);
    assertTrue(s.ok, s.message);
    assertFalse(s.move);
    assertEquals(java.util.List.of(1), s.rows);
  }
  @Test public void cutSourceRejectsMoreThanOneGroup() {
    Map<Integer,String> m = new HashMap<>(); m.put(0, "C"); m.put(2, "C");
    PrefixEngine.CutSource s = PrefixEngine.cutSource(m);
    assertFalse(s.ok);
    assertTrue(s.message.contains("one block"), s.message);
    Map<Integer,String> mixed = new HashMap<>(); mixed.put(0, "C"); mixed.put(1, "M");
    assertFalse(PrefixEngine.cutSource(mixed).ok);
    Map<Integer,String> three = new HashMap<>();
    three.put(0, "CC"); three.put(1, "CC"); three.put(2, "CC");
    assertFalse(PrefixEngine.cutSource(three).ok);
  }
  @Test public void cutSourceRejectsForeignMarks() {
    Map<Integer,String> m = new HashMap<>(); m.put(0, "CC"); m.put(1, "CC"); m.put(2, "D");
    PrefixEngine.CutSource s = PrefixEngine.cutSource(m);
    assertFalse(s.ok);
    assertTrue(s.message.contains("C/CC/M/MM"), s.message);
  }
  @Test public void cutSourceEmpty() {
    PrefixEngine.CutSource s = PrefixEngine.cutSource(new HashMap<>());
    assertFalse(s.ok);
    assertTrue(s.rows.isEmpty());
  }
  @Test public void cutSourceIgnoresBlankCells() {
    Map<Integer,String> m = new HashMap<>(); m.put(0, ""); m.put(1, "C"); m.put(2, " ");
    PrefixEngine.CutSource s = PrefixEngine.cutSource(m);
    assertTrue(s.ok, s.message);
    assertEquals(java.util.List.of(1), s.rows);
  }

  // ---- X/XX change only what is on screen ----
  @Test public void excludeOnlyNeverDirtiesTheFile() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "X");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(b.line(1).isExcluded());
    assertTrue(r.pending.isEmpty());
    assertFalse(b.isDirty()); // display-only: no * in the title, nothing to SAVE
    assertFalse(b.undo());    // not even an undo snapshot was taken
  }
  @Test public void blockExcludeAlsoDisplayOnly() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "XX"); m.put(1, "XX");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(b.line(0).isExcluded());
    assertTrue(b.line(1).isExcluded());
    assertFalse(b.isDirty());
  }
  @Test public void displayPlusDeleteDirties() {
    Buffer b = buf("A", "B", "C");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "X"); m.put(2, "D");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(2, b.size());
    assertTrue(b.isDirty());
  }

  // ---- marks that wait for a target / partner are kept ----
  @Test public void loneCStaysPendingThenCopiesOnItsTarget() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "C");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertFalse(r.ok);
    assertEquals(2, b.size());            // nothing ran yet
    assertEquals("C", r.pending.get(0));
    assertEquals("MOVE/COPY pending", r.message);
    // next Enter: the very same mark finds its target and runs
    Map<Integer,String> m2 = new HashMap<>(r.pending);
    m2.put(1, "B");
    PrefixEngine.Result r2 = new PrefixEngine().apply(b, m2);
    assertTrue(r2.ok, r2.message);
    assertTrue(r2.pending.isEmpty());
    assertEquals(3, b.size());
    assertTrue(b.line(1).getText().startsWith("A"));
  }
  @Test public void loneTargetStaysPendingWaitingForItsSource() {
    Buffer b = buf("A", "B");
    for (String op : new String[] {"A", "B", "O"}) {
      Map<Integer,String> m = new HashMap<>(); m.put(1, op);
      PrefixEngine.Result r = new PrefixEngine().apply(b, m);
      assertFalse(r.ok, op);
      assertEquals(op, r.pending.get(1), op);
      assertTrue(r.message.contains("source"), r.message);
      assertEquals(2, b.size());
    }
  }
  @Test public void loneOOStaysPendingWaitingForTheSecondMark() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(1, "OO");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertFalse(r.ok);
    assertEquals("OO", r.pending.get(1));
    assertEquals("Incomplete OO block - mark two lines", r.message);
    assertEquals(2, b.size());
  }
  @Test public void partialRunKeepsOnlyWhatStillWaits() {
    Buffer b = buf("A", "B", "C", "D");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "C"); // waits for a target
    m.put(3, "D");                                          // runs now
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertFalse(r.ok);
    assertEquals(3, b.size());                               // D executed
    assertTrue(b.isDirty());
    assertEquals(1, r.pending.size());
    assertEquals("C", r.pending.get(0));
  }
  @Test public void invalidCellHaltsAndKeepsEveryMark() {
    Buffer b = buf("A", "B");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "C"); m.put(1, "Z");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertFalse(r.ok);
    assertTrue(r.halted);
    assertEquals(2, b.size());       // nothing ran: the typo can be fixed in place
    assertEquals(2, r.pending.size());
    assertEquals("C", r.pending.get(0));
    assertEquals("Z", r.pending.get(1));
  }

  // ---- C/M + O/OO overlay: ISPF fills only the blanks, inside BOUNDS ----

  @Test public void overlayFillsOnlyTheBlankCellsAndThenMovesTheSourceAway() {
    Buffer b = buf("abcdef", "a c e ");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "M"); m.put(1, "O");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(1, b.size());                 // M: the source line leaves
    assertEquals("abcdef", b.line(0).getText());
  }

  @Test public void overlayNeverOverwritesTheReceivingText() {
    Buffer b = buf("123456", "abcdef");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "C"); m.put(1, "O");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(2, b.size());                 // C: both lines stay
    assertEquals("123456", b.line(0).getText());
    assertEquals("abcdef", b.line(1).getText());
  }

  @Test public void overlayUsesTheCurrentBoundsWindow() {
    Buffer b = buf("ABCDE", "     ");
    b.getProfile().leftBound = 3;
    b.getProfile().rightBound = 5;
    Map<Integer,String> m = new HashMap<>(); m.put(0, "C"); m.put(1, "O");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("  CDE", b.line(1).getText());
  }

  @Test public void overlayCountIsTheNumberOfReceivingLines() {
    // O3 = this line and the next two (ISPF: "the number of lines to be overlaid")
    Buffer b = buf("12", "    ", "    ", "    ", "end");
    Map<Integer,String> m = new HashMap<>(); m.put(0, "C"); m.put(1, "O3");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("12  ", b.line(1).getText());
    assertEquals("12  ", b.line(2).getText());
    assertEquals("12  ", b.line(3).getText());
    assertEquals("end", b.line(4).getText());
  }

  @Test public void overlayBlockRepeatsTheSourceOverTheWholeDestination() {
    // OO marks first/last receiving line; the 2-line source repeats on 4 lines
    Buffer b = buf("1111", "2222", "    ", "    ", "    ", "    ", "tail");
    Map<Integer,String> m = new HashMap<>();
    m.put(0, "CC"); m.put(1, "CC");
    m.put(2, "OO"); m.put(5, "OO");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(7, b.size());                 // CC: nothing removed
    assertEquals("1111", b.line(2).getText());
    assertEquals("2222", b.line(3).getText());
    assertEquals("1111", b.line(4).getText());
    assertEquals("2222", b.line(5).getText());
  }

  @Test public void overlayBlockIgnoresTheExtraSourceLines() {
    Buffer b = buf("AAAA", "BBBB", "CCCC", "    ", "    ");
    Map<Integer,String> m = new HashMap<>();
    m.put(0, "CC"); m.put(2, "CC");
    m.put(3, "OO"); m.put(4, "OO");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(5, b.size());
    assertEquals("AAAA", b.line(3).getText());
    assertEquals("BBBB", b.line(4).getText()); // CCCC is ignored: destination is shorter
  }

  @Test public void overlayBlockWorksWithASingleCMarkToo() {
    Buffer b = buf("XY", "  ", "  ", "  ");
    Map<Integer,String> m = new HashMap<>();
    m.put(0, "C"); m.put(1, "OO"); m.put(3, "OO");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertEquals("XY", b.line(1).getText());
    assertEquals("XY", b.line(2).getText());
    assertEquals("XY", b.line(3).getText());
  }

  @Test public void overlayBlockWithMoveRemovesTheSourceOnce() {
    Buffer b = buf("AAAA", "BBBB", "    ", "    ");
    Map<Integer,String> m = new HashMap<>();
    m.put(0, "MM"); m.put(1, "MM");
    m.put(2, "OO"); m.put(3, "OO");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertEquals(2, b.size());
    assertEquals("AAAA", b.line(0).getText());
    assertEquals("BBBB", b.line(1).getText());
  }

  @Test public void overlayBlockMarksAreConsumedAndBothStayPaired() {
    Buffer b = buf("AA", "  ", "  ", "  ");
    Map<Integer,String> m = new HashMap<>();
    m.put(0, "C"); m.put(1, "OO"); m.put(2, "OO");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertTrue(r.ok, r.message);
    assertTrue(r.pending.isEmpty());
  }
}
