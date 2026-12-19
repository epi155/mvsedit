package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The SORT primary command: the data is put in the requested order, the
 * comparison uses the given fields (or the whole bounded area) and only the
 * data inside the boundaries is moved.
 */
public class SortCommandTest {

  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    b.scanLrecl();
    return b;
  }

  private PrimaryEngine.Outcome sort(Buffer b, String cmd) {
    return new PrimaryEngine().exec(b, cmd, 20, 72);
  }

  private String text(Buffer b, int i) { return b.line(i).getText(); }

  @Test public void sortsAscendingByDefault() {
    Buffer b = buf("c", "a", "b");
    assertTrue(sort(b, "SORT").ok);
    assertEquals("a", text(b, 0));
    assertEquals("b", text(b, 1));
    assertEquals("c", text(b, 2));
  }

  @Test public void sortsDescendingWithD() {
    Buffer b = buf("a", "c", "b");
    assertTrue(sort(b, "SORT D").ok);
    assertEquals("c", text(b, 0));
    assertEquals("b", text(b, 1));
    assertEquals("a", text(b, 2));
  }

  @Test public void theOrderCanPrecedeTheColumns() {
    Buffer b = buf("a", "c", "b");
    assertTrue(sort(b, "SORT D 1").ok);
    assertEquals("c", text(b, 0));
  }

  @Test public void aSingleColumnIsTheKeyUpToTheRightBound() {
    Buffer b = buf("AAAA003", "AAAA001", "AAAA002");
    assertTrue(sort(b, "SORT 5").ok);
    assertEquals("AAAA001", text(b, 0));
    assertEquals("AAAA002", text(b, 1));
    assertEquals("AAAA003", text(b, 2));
  }

  @Test public void aColumnRangeIsTheKey() {
    Buffer b = buf("xxBB", "xxAA", "xxCC");
    assertTrue(sort(b, "SORT 3 4").ok);
    assertEquals("xxAA", text(b, 0));
    assertEquals("xxBB", text(b, 1));
    assertEquals("xxCC", text(b, 2));
  }

  @Test public void twoFieldsAreComparedInOrder() {
    Buffer b = buf("K1                  M2", "K1                  M1");
    assertTrue(sort(b, "SORT A 1 2 D 20 20").ok);
    assertEquals("K1                  M2", text(b, 0)); // second field, descending
    assertEquals("K1                  M1", text(b, 1));
  }

  @Test public void theFirstFieldDecidesWhenItDiffers() {
    Buffer b = buf("K2                  M1", "K1                  M2");
    assertTrue(sort(b, "SORT A 1 2 D 20 20").ok);
    assertEquals("K1                  M2", text(b, 0));
    assertEquals("K2                  M1", text(b, 1));
  }

  @Test public void xSortsOnlyTheExcludedLines() {
    Buffer b = buf("c", "a", "b");
    b.line(0).setExcluded(true);
    b.line(2).setExcluded(true);
    assertTrue(sort(b, "SORT X").ok);
    assertEquals("b", text(b, 0));
    assertEquals("a", text(b, 1));
    assertEquals("c", text(b, 2));
    assertTrue(b.line(0).isExcluded());
    assertFalse(b.line(1).isExcluded());
    assertTrue(b.line(2).isExcluded());
  }

  @Test public void nxSortsOnlyTheLinesThatAreNotExcluded() {
    Buffer b = buf("c", "a", "b");
    b.line(0).setExcluded(true);
    assertTrue(sort(b, "SORT NX").ok);
    assertEquals("c", text(b, 0)); // the excluded line stays where it is
    assertEquals("a", text(b, 1));
    assertEquals("b", text(b, 2));
  }

  @Test public void withoutAnOperandEveryLineIsSorted() {
    Buffer b = buf("c", "a", "b");
    b.line(0).setExcluded(true);
    assertTrue(sort(b, "SORT").ok);
    assertEquals("a", text(b, 0));
    assertEquals("b", text(b, 1));
    assertEquals("c", text(b, 2));
    assertTrue(b.line(2).isExcluded()); // the flag travelled with the data
  }

  @Test public void aLabelRangeLimitsTheSort() {
    Buffer b = buf("d", "c", "b", "a");
    b.line(1).setLabel("A");
    b.line(3).setLabel("B");
    assertTrue(sort(b, "SORT .A .B").ok);
    assertEquals("d", text(b, 0)); // outside the range: untouched
    assertEquals("a", text(b, 1));
    assertEquals("b", text(b, 2));
    assertEquals("c", text(b, 3));
  }

  @Test public void zfirstAndZlastAloneMeanTheWholeFile() {
    Buffer b = buf("c", "a", "b");
    assertTrue(sort(b, "SORT .ZFIRST").ok);
    assertEquals("a", text(b, 0));
    Buffer c = buf("c", "a", "b");
    assertTrue(sort(c, "SORT .ZLAST").ok);
    assertEquals("a", text(c, 0));
  }

  @Test public void aLabelThatDoesNotExistIsAnError() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT .NOPE .B");
    assertFalse(o.ok);
    assertTrue(o.message.contains(".NOPE"), o.message);
  }

  @Test public void overlappingFieldsAreAnError() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT 1 10 5 20");
    assertFalse(o.ok);
    assertTrue(o.message.contains("overlap"), o.message);
  }

  @Test public void aFieldOutsideTheBoundariesIsAnError() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT 1 500");
    assertFalse(o.ok);
    assertTrue(o.message.contains("boundaries"), o.message);
  }

  @Test public void aTrailingOrderIsAnError() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT 1 2 A");
    assertFalse(o.ok);
    assertTrue(o.message.contains("Invalid SORT operand"), o.message);
  }

  @Test public void aMissingOrderIsAscendingPerField() {
    Buffer b = buf("K1B1", "K1B2", "K2A1");
    assertTrue(sort(b, "SORT 1 2 A 3 4").ok);
    assertEquals("K1B1", text(b, 0));
    assertEquals("K1B2", text(b, 1));
    assertEquals("K2A1", text(b, 2));
  }

  @Test public void aFieldOutsideTheBoundariesIsAnErrorInACompositeSort() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT A 1 2 D 3 81");
    assertFalse(o.ok);
    assertTrue(o.message.contains("boundaries"), o.message);
  }

  @Test public void overlappingFieldsAreAnErrorInACompositeSort() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT A 1 2 D 2 3");
    assertFalse(o.ok);
    assertTrue(o.message.contains("overlap"), o.message);
  }

  @Test public void compositeFieldsKeepTheirOwnDirection() {
    Buffer b = buf("K1B2", "K1B1", "K2A9", "K1B3");
    assertTrue(sort(b, "SORT A 1 2 D 3 4").ok);
    assertEquals("K1B3", text(b, 0));
    assertEquals("K1B2", text(b, 1));
    assertEquals("K1B1", text(b, 2));
    assertEquals("K2A9", text(b, 3));
  }

  /** The exact report: labels and the high/low keys, ascending then descending. */
  @Test public void compositeSortWithLabelsAndMixedDirections() {
    Buffer b = buf(row("B", "1"), row("A", "1"), row("A", "2"), row("B", "2"));
    b.line(0).setLabel("A");
    b.line(3).setLabel("B");
    assertTrue(sort(b, "SORT .A .B A 65 70 D 30 50").ok);
    assertEquals("A2", cell(b, 0));
    assertEquals("A1", cell(b, 1));
    assertEquals("B2", cell(b, 2));
    assertEquals("B1", cell(b, 3));
  }

  /** A 70-column row with the key in 65-70 and the low key in 30-50. */
  private static String row(String high, String low) {
    char[] c = new char[70];
    java.util.Arrays.fill(c, ' ');
    low.getChars(0, low.length(), c, 29);
    high.getChars(0, high.length(), c, 64);
    return new String(c);
  }

  private static String cell(Buffer b, int i) {
    String t = b.line(i).getText();
    return t.substring(64, 70).trim() + t.substring(29, 50).trim();
  }

  @Test public void theFlagsTravelWithTheData() {
    Buffer b = buf("b", "a");
    b.line(0).setLabel("AAA");
    b.line(0).setChangeFlag("==CHG>");
    assertTrue(sort(b, "SORT").ok);
    assertEquals("a", text(b, 0));
    assertNull(b.line(0).getLabel());
    assertNull(b.line(0).getChangeFlag());
    assertEquals("AAA", b.line(1).getLabel());
    assertEquals("==CHG>", b.line(1).getChangeFlag());
  }

  @Test public void onlyTheDataInsideTheBoundariesMoves() {
    Buffer b = buf("2bbb9", "1aaa9");
    assertTrue(new PrimaryEngine().exec(b, "BOUNDS 2 4", 20, 72).ok);
    assertTrue(sort(b, "SORT").ok);
    // the bounded part is reordered, the head and the tail stay in their column
    assertEquals("2aaa9", text(b, 0));
    assertEquals("1bbb9", text(b, 1));
  }

  @Test public void withoutBoundsTheWholeRecordMoves() {
    Buffer b = buf("2bbb9", "1aaa9");
    assertTrue(sort(b, "SORT").ok);
    assertEquals("1aaa9", text(b, 0));
    assertEquals("2bbb9", text(b, 1));
  }

  @Test public void theSortIsStable() {
    Buffer b = buf("b1", "a1", "b2", "a2");
    assertTrue(sort(b, "SORT").ok);
    assertEquals("a1", text(b, 0));
    assertEquals("a2", text(b, 1));
    assertEquals("b1", text(b, 2));
    assertEquals("b2", text(b, 3));
  }

  @Test public void theSortUsesTheCharsetHex() {
    Buffer b = buf("0", "A");
    assertTrue(sort(b, "SORT").ok);
    assertEquals("0", text(b, 0)); // ISO-8859-1: '0' (0x30) before 'A' (0x41)
    Buffer c = buf("0", "A");
    PrimaryEngine e = new PrimaryEngine();
    e.setCharset(java.nio.charset.Charset.forName("IBM037"));
    assertTrue(e.exec(c, "SORT", 20, 72).ok);
    assertEquals("A", text(c, 0)); // EBCDIC: 'A' (0xC1) before '0' (0xF0)
  }

  @Test public void hexOnDoesNotChangeTheCollation() {
    Buffer b = buf("0", "A");
    b.getProfile().hexMode = mvsedit.model.HexMode.VERT;
    assertTrue(sort(b, "SORT").ok);
    assertEquals("0", text(b, 0)); // still Charset Hex (ISO-8859-1), not HEX ON
    assertEquals("A", text(b, 1));
  }

  @Test public void anUnmappableCharacterSortsAfterEveryByte() {
    Buffer b = buf("€", "ÿ"); // 'ÿ' is 0xFF in ISO-8859-1; '€' has no byte
    assertTrue(sort(b, "SORT").ok);
    assertEquals("ÿ", text(b, 0));
    assertEquals("€", text(b, 1));
  }

  @Test public void theSortCanBeUndone() {
    Buffer b = buf("c", "a", "b");
    assertTrue(sort(b, "SORT").ok);
    assertTrue(b.isDirty());
    assertTrue(b.undo());
    assertEquals("c", text(b, 0));
    assertEquals("a", text(b, 1));
    assertEquals("b", text(b, 2));
  }

  @Test public void anOversizedSortFallsBackToTheExternalMerge(@TempDir Path dir) {
    String[] rows = new String[20_000];
    for (int i = 0; i < rows.length; i++) {
      rows[i] = String.format("%05d", (i * 7919) % rows.length) + " ".repeat(75);
    }
    Buffer b = buf(rows);
    PrimaryEngine e = new PrimaryEngine();
    e.heap = () -> 1_000_000L; // budget minimo: 16 MiB, la stima e' piu' alta
    e.sortSwapDir = () -> dir.resolve("swap");
    PrimaryEngine.Outcome o = e.exec(b, "SORT", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - too large for UNDO", o.message);
    assertEquals("00000" + " ".repeat(75), text(b, 0));
    assertEquals("19999" + " ".repeat(75), text(b, rows.length - 1));
    assertTrue(b.isDirty());
  }

  @Test public void anEmptyBufferIsSafe() {
    Buffer b = new Buffer();
    PrimaryEngine.Outcome o = sort(b, "SORT");
    assertTrue(o.ok);
    assertEquals("Sorted", o.message);
    assertEquals(0, b.size());
  }

  // ---- UNIQUE / duplicate options -------------------------------------------

  @Test public void uniqueKeepsOneRecordPerDistinctKey() {
    Buffer b = buf("b", "a", "b", "a", "c");
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE");
    assertTrue(o.ok, o.message);
    assertEquals(3, b.size());
    assertEquals("a", text(b, 0));
    assertEquals("b", text(b, 1));
    assertEquals("c", text(b, 2));
    assertEquals("Sorted - 2 duplicates removed", o.message);
  }

  @Test public void uniqueLastKeepsTheLastRecordOfEachKey() {
    Buffer b = buf("a2", "a1", "b2", "b1");
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE LAST 1 1");
    assertTrue(o.ok, o.message);
    assertEquals(2, b.size());
    assertEquals("a1", text(b, 0)); // stable sort: the last "a" is a1
    assertEquals("b1", text(b, 1));
    assertEquals("Sorted - 2 duplicates removed", o.message);
  }

  @Test public void uniqueFirstKeepsTheFirstRecordOfEachKey() {
    Buffer b = buf("a2", "a1", "b2", "b1");
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE FIRST 1 1");
    assertTrue(o.ok, o.message);
    assertEquals("a2", text(b, 0));
    assertEquals("b2", text(b, 1));
  }

  @Test public void firstDupKeepsTheFirstOfTheDuplicatedKeys() {
    Buffer b = buf("c", "b", "b", "a", "a");
    PrimaryEngine.Outcome o = sort(b, "SORT FIRSTDUP");
    assertTrue(o.ok, o.message);
    assertEquals(2, b.size());
    assertEquals("a", text(b, 0));
    assertEquals("b", text(b, 1));
    assertEquals("Sorted - 3 rows removed (FIRSTDUP)", o.message);
  }

  @Test public void lastDupKeepsTheLastOfTheDuplicatedKeys() {
    Buffer b = buf("a2", "a1", "b2", "b1", "c1");
    PrimaryEngine.Outcome o = sort(b, "SORT LASTDUP 1 1");
    assertTrue(o.ok, o.message);
    assertEquals(2, b.size());
    assertEquals("a1", text(b, 0));
    assertEquals("b1", text(b, 1));
    assertEquals("Sorted - 3 rows removed (LASTDUP)", o.message);
  }

  @Test public void allDupsKeepsTheWholeDuplicatedBlocks() {
    Buffer b = buf("c", "b", "b", "b", "a", "a");
    PrimaryEngine.Outcome o = sort(b, "SORT ALLDUPS");
    assertTrue(o.ok, o.message);
    assertEquals(5, b.size());
    assertEquals("a", text(b, 0));
    assertEquals("b", text(b, 4));
    assertEquals("Sorted - 1 row removed (ALLDUPS)", o.message);
  }

  @Test public void firstDupWithNoDuplicateLeavesTheBufferAlone() {
    Buffer b = buf("a", "b", "c");
    PrimaryEngine.Outcome o = sort(b, "SORT FIRSTDUP");
    assertFalse(o.ok);
    assertEquals(SortSpec.noDuplicates("FIRSTDUP"), o.message);
    assertEquals(3, b.size());
    assertEquals("a", text(b, 0));
    assertEquals("b", text(b, 1));
    assertEquals("c", text(b, 2));
    assertFalse(b.isDirty());
  }

  @Test public void allDupsWithNoDuplicateLeavesTheBufferAlone() {
    Buffer b = buf("a", "b", "c");
    PrimaryEngine.Outcome o = sort(b, "SORT ALLDUPS");
    assertFalse(o.ok);
    assertEquals(SortSpec.noDuplicates("ALLDUPS"), o.message);
    assertEquals(3, b.size());
  }

  @Test public void uniqueOnAnEmptyBufferReportsNothingRemoved() {
    Buffer b = new Buffer();
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 0 duplicates removed", o.message);
    assertEquals(0, b.size());
  }

  @Test public void theFilterNeedsTheWholeRecordInTheBounds() {
    Buffer b = buf("2aaa9", "1bbb9");
    assertTrue(new PrimaryEngine().exec(b, "BOUNDS 2 4", 20, 72).ok);
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE");
    assertFalse(o.ok);
    assertEquals(SortSpec.boundsRefusal("UNIQUE"), o.message);
    assertEquals("2aaa9", text(b, 0));
  }

  @Test public void aRowLongerThanTheRightBoundIsRefused() {
    Buffer b = buf("a");                 // LRECL 1, i BOUNDS predefiniti arrivano a 80
    b.getLines().add(new Line("x".repeat(81))); // non viene riscansionato
    PrimaryEngine.Outcome o = sort(b, "SORT FIRSTDUP");
    assertFalse(o.ok);
    assertEquals(SortSpec.boundsRefusal("FIRSTDUP"), o.message);
  }

  @Test public void aFilterCannotBeCombinedWithExclusion() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE X");
    assertFalse(o.ok);
    assertEquals("SORT UNIQUE cannot be combined with X or NX", o.message);
    assertEquals("a", text(b, 0));
  }

  @Test public void aMultiFieldKeyDrivesTheFilter() {
    Buffer b = buf("A1", "A1", "A2", "B1");
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE 1 1 2 2");
    assertTrue(o.ok, o.message);
    assertEquals(3, b.size());
    assertEquals("A1", text(b, 0));
    assertEquals("A2", text(b, 1));
    assertEquals("B1", text(b, 2));
    assertEquals("Sorted - 1 duplicate removed", o.message);
  }

  @Test public void aFilteredSortIsOneUndoStep() {
    Buffer b = buf("b", "a", "b", "a", "c");
    assertTrue(sort(b, "SORT UNIQUE").ok);
    assertEquals(3, b.size());
    assertTrue(b.undo());
    assertEquals(5, b.size());
    assertEquals("b", text(b, 0));
    assertEquals("a", text(b, 3));
  }

  @Test public void theFilterKeepsTheFlagsOfTheKeptRows() {
    Buffer b = buf("b", "a", "b");
    b.line(0).setLabel("BB");
    b.line(1).setLabel("AA");
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE");
    assertTrue(o.ok, o.message);
    assertEquals(2, b.size());
    assertEquals("a", text(b, 0));
    assertEquals("AA", b.line(0).getLabel());
    assertEquals("b", text(b, 1));
    assertEquals("BB", b.line(1).getLabel());
  }

  @Test public void aDuplicateCountUsesTheRightSingular() {
    Buffer b = buf("a", "a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 1 duplicate removed", o.message);
  }

  // ---- NODUPS ---------------------------------------------------------------

  @Test public void nodupsRemovesEveryDuplicatedGroup() {
    Buffer b = buf("c", "b", "b", "b", "a", "a");
    PrimaryEngine.Outcome o = sort(b, "SORT NODUPS");
    assertTrue(o.ok, o.message);
    assertEquals(1, b.size());
    assertEquals("c", text(b, 0));
    assertEquals("Sorted - 5 rows removed (NODUPS)", o.message);
  }

  @Test public void nodupsWithAllKeysDuplicatedLeavesTheBufferAlone() {
    Buffer b = buf("b", "a", "b", "a");
    PrimaryEngine.Outcome o = sort(b, "SORT NODUPS");
    assertFalse(o.ok);
    assertEquals(SortSpec.allDuplicates("NODUPS"), o.message);
    assertEquals(4, b.size());
    assertEquals("b", text(b, 0)); // nessun ordinamento applicato
    assertEquals("a", text(b, 1));
    assertEquals("b", text(b, 2));
    assertEquals("a", text(b, 3));
    assertFalse(b.isDirty());
  }

  @Test public void nodupsKeepsTheFlagsOfTheKeptRows() {
    Buffer b = buf("b", "b", "a");
    b.line(2).setLabel("AA");
    PrimaryEngine.Outcome o = sort(b, "SORT NODUPS");
    assertTrue(o.ok, o.message);
    assertEquals(1, b.size());
    assertEquals("a", text(b, 0));
    assertEquals("AA", b.line(0).getLabel());
  }

  @Test public void nodupsUsesTheWholeMultiFieldKey() {
    Buffer b = buf("A1", "A1", "A2", "B1");
    PrimaryEngine.Outcome o = sort(b, "SORT NODUPS 1 1 2 2");
    assertTrue(o.ok, o.message);
    assertEquals(2, b.size());
    assertEquals("A2", text(b, 0));
    assertEquals("B1", text(b, 1));
    assertEquals("Sorted - 2 rows removed (NODUPS)", o.message);
  }

  @Test public void nodupsKeepsASingleRow() {
    Buffer b = buf("x");
    PrimaryEngine.Outcome o = sort(b, "SORT NODUPS");
    assertTrue(o.ok, o.message);
    assertEquals(1, b.size());
    assertEquals("Sorted - 0 rows removed (NODUPS)", o.message);
  }

  @Test public void aNodupsSortIsOneUndoStep() {
    Buffer b = buf("a", "a", "b", "c");
    assertTrue(sort(b, "SORT NODUPS").ok);
    assertEquals(2, b.size());
    assertEquals("b", text(b, 0));
    assertEquals("c", text(b, 1));
    assertTrue(b.undo());
    assertEquals(4, b.size());
    assertEquals("a", text(b, 0));
    assertEquals("a", text(b, 1));
  }

  @Test public void nodupsNeedsTheWholeRecordInTheBounds() {
    Buffer b = buf("2aaa9", "1bbb9");
    assertTrue(new PrimaryEngine().exec(b, "BOUNDS 2 4", 20, 72).ok);
    PrimaryEngine.Outcome o = sort(b, "SORT NODUPS");
    assertFalse(o.ok);
    assertEquals(SortSpec.boundsRefusal("NODUPS"), o.message);
  }

  @Test public void nodupsCannotBeCombinedWithExclusion() {
    Buffer b = buf("a", "a");
    PrimaryEngine.Outcome o = sort(b, "SORT NODUPS X");
    assertFalse(o.ok);
    assertEquals("SORT NODUPS cannot be combined with X or NX", o.message);
    assertEquals("a", text(b, 0));
  }

  @Test public void dupsIsNoLongerAValidOperand() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT DUPS");
    assertFalse(o.ok);
    assertTrue(o.message.contains("Invalid SORT operand 'DUPS'"), o.message);
    assertEquals("a", text(b, 0));
  }

  @Test public void nodupsTakesNoPolicy() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT NODUPS FIRST");
    assertFalse(o.ok);
    assertTrue(o.message.contains("can only be used with UNIQUE"), o.message);
  }

  // ---- INREC / OUTREC (riduzione DFSORT) -----------------------------------

  @Test public void inrecReordersGroupsAndAddsOriginalSeq() {
    Buffer b = buf("CCCC3333", "AAAA1111", "BBBB2222");
    PrimaryEngine.Outcome o = sort(b, "SORT INREC(1, 4, 5, 4, SEQNUM, 3) 1 4");
    assertTrue(o.ok, o.message);
    assertEquals(3, b.size());
    assertEquals("AAAA1111002", text(b, 0));
    assertEquals("BBBB2222003", text(b, 1));
    assertEquals("CCCC3333001", text(b, 2));
    assertEquals(11, b.getLrecl());
    assertTrue(b.undo());
    assertEquals("CCCC3333", text(b, 0));
    assertEquals("AAAA1111", text(b, 1));
    assertEquals("BBBB2222", text(b, 2));
    assertFalse(b.undo());
  }

  @Test public void outrecRunsAfterSortAndNumbersFinalOrder() {
    Buffer b = buf("CCC", "AAA", "BBB");
    PrimaryEngine.Outcome o = sort(b, "SORT OUTREC(SEQNUM,3,1,3)");
    assertTrue(o.ok, o.message);
    assertEquals("001AAA", text(b, 0));
    assertEquals("002BBB", text(b, 1));
    assertEquals("003CCC", text(b, 2));
    assertEquals(6, b.getLrecl());
    assertTrue(b.undo());
    assertEquals("CCC", text(b, 0));
    assertEquals("AAA", text(b, 1));
    assertEquals("BBB", text(b, 2));
  }

  @Test public void inrecAndOutrecHaveIndependentSequences() {
    Buffer b = buf("c-1", "a-3", "b-2");
    PrimaryEngine.Outcome o = sort(b,
        "SORT INREC(1,1,SEQNUM,2) 1 1 OUTREC(SEQNUM,2,1,3)");
    assertTrue(o.ok, o.message);
    // INREC: c01,a02,b03; sort per col1: a02,b03,c01; OUTREC numera 1..3
    assertEquals("01a02", text(b, 0));
    assertEquals("02b03", text(b, 1));
    assertEquals("03c01", text(b, 2));
    assertEquals(5, b.getLrecl());
  }

  @Test public void inrecAndOutrecTransformAllRowsWithExclusion() {
    Buffer b = buf("c", "b", "a");
    b.line(0).setExcluded(true);
    b.line(2).setExcluded(true);
    PrimaryEngine.Outcome o = sort(b,
        "SORT X INREC(1,1,SEQNUM,2) OUTREC(SEQNUM,2,1,3)");
    assertTrue(o.ok, o.message);
    // INREC: c01,b02,a03; X ordina solo c01 e a03 -> a03,b02,c01;
    // OUTREC numera tutte le righe rimaste nell'ordine finale.
    assertEquals("01a03", text(b, 0));
    assertEquals("02b02", text(b, 1));
    assertEquals("03c01", text(b, 2));
    assertEquals(5, b.getLrecl());
  }

  @Test public void outrecAlonePreservesPartialBoundsComposition() {
    Buffer b = buf("1c9", "2a8", "3b7");
    assertTrue(new PrimaryEngine().exec(b, "BOUNDS 2 2", 20, 72).ok);
    PrimaryEngine.Outcome o = sort(b, "SORT OUTREC(SEQNUM,2,1,3)");
    assertTrue(o.ok, o.message);
    // BOUNDS 2-2 ordina i caratteri centrali: 1a9,2b8,3c7; dopo OUTREC.
    assertEquals("011a9", text(b, 0));
    assertEquals("022b8", text(b, 1));
    assertEquals("033c7", text(b, 2));
    assertEquals(5, b.getLrecl());
  }

  @Test public void outrecWithFilterNumbersTheKeptRows() {
    Buffer b = buf("b1", "a2", "b3", "a4");
    PrimaryEngine.Outcome o = sort(b, "SORT UNIQUE 1 1 OUTREC(SEQNUM,2,1,2)");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 2 duplicates removed", o.message);
    assertEquals(2, b.size());
    assertEquals("01a2", text(b, 0));
    assertEquals("02b1", text(b, 1));
    assertEquals(4, b.getLrecl());
    assertTrue(b.undo());
    assertEquals(4, b.size());
    assertEquals("b1", text(b, 0));
  }

  @Test public void inrecRequiresWholeRecordBounds() {
    Buffer b = buf("abcd", "efgh");
    assertTrue(new PrimaryEngine().exec(b, "BOUNDS 2 3", 20, 72).ok);
    PrimaryEngine.Outcome o = sort(b, "SORT INREC(1,2)");
    assertFalse(o.ok);
    assertEquals(RecordTransform.boundsRefusal("INREC"), o.message);
    assertEquals("abcd", text(b, 0));
    assertEquals("efgh", text(b, 1));
    assertEquals(4, b.getLrecl());
  }

  @Test public void sourceColumnsMustFitTheSourceRecord() {
    Buffer b = buf("abcd", "efgh");
    PrimaryEngine.Outcome o = sort(b, "SORT INREC(10,5)");
    assertFalse(o.ok);
    assertTrue(o.message.contains("exceeds record length 4"), o.message);
    assertEquals("abcd", text(b, 0));
    o = sort(b, "SORT OUTREC(5,1)");
    assertFalse(o.ok);
    assertTrue(o.message.contains("exceeds record length 4"), o.message);
    // OUTREC vede il record prodotto da INREC (larghezza 2).
    o = sort(b, "SORT INREC(1,2) OUTREC(4,1)");
    assertFalse(o.ok);
    assertTrue(o.message.contains("exceeds record length 2"), o.message);
    assertEquals("abcd", text(b, 0));
    assertEquals(4, b.getLrecl());
  }

  @Test public void sequenceOverflowRefusesBeforeAnyChange() {
    String[] rows = new String[10];
    for (int i = 0; i < rows.length; i++) rows[i] = "r" + i;
    Buffer b = buf(rows);
    PrimaryEngine.Outcome o = sort(b, "SORT INREC(SEQNUM,1,1,2)");
    assertFalse(o.ok);
    assertTrue(o.message.contains("SEQNUM 1 allows at most 9 rows"), o.message);
    assertEquals("r0", text(b, 0));
    assertEquals("r9", text(b, 9));
    assertEquals(2, b.getLrecl());
    assertFalse(b.isDirty());

    // OUTREC senza filtro: controllo su N prima di toccare il buffer.
    o = sort(b, "SORT OUTREC(SEQNUM,1)");
    assertFalse(o.ok);
    assertTrue(o.message.contains("SEQNUM 1 allows at most 9 rows"), o.message);
    assertEquals("r0", text(b, 0));

    // Con filtro si controlla il numero realmente tenuto: ALLDUPS su 10 righe
    // con chiave uguale ne tiene 10 -> overflow prima di modificare.
    String[] same = new String[10];
    for (int i = 0; i < same.length; i++) same[i] = "k" + i;
    Buffer c = buf(same);
    o = sort(c, "SORT ALLDUPS 1 1 OUTREC(SEQNUM,1)");
    assertFalse(o.ok);
    assertTrue(o.message.contains("SEQNUM 1 allows at most 9 rows"), o.message);
    assertEquals(10, c.size());
    assertEquals("k0", text(c, 0));
    assertFalse(c.isDirty());
  }

  @Test public void aOneRowTransformStillApplies() {
    Buffer b = buf("a");
    PrimaryEngine.Outcome o = sort(b, "SORT INREC(1,1,SEQNUM,2)");
    assertTrue(o.ok, o.message);
    assertEquals("a01", text(b, 0));
    assertEquals(3, b.getLrecl());
  }

  @Test public void aTransformAppliesEvenWhenNoRowParticipates() {
    Buffer b = buf("b", "a");
    PrimaryEngine.Outcome o = sort(b, "SORT X INREC(1,1,SEQNUM,2)");
    assertTrue(o.ok, o.message);
    // Nessuna riga esclusa: nessun riordino, ma INREC tocca tutto il range.
    assertEquals("b01", text(b, 0));
    assertEquals("a02", text(b, 1));
  }

  // ---- INCLUDE / OMIT (riduzione DFSORT) -----------------------------------

  @Test public void includeKeepsMatchingRowsSortedAndReportsCount() {
    Buffer b = buf("B1", "A2", "C2", "A1");
    PrimaryEngine.Outcome o = sort(b, "SORT INCLUDE(1,1,EQ,'A')");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 2 rows removed (INCLUDE)", o.message);
    assertEquals(2, b.size());
    assertEquals("A1", text(b, 0));
    assertEquals("A2", text(b, 1));
    assertTrue(b.undo());
    assertEquals(4, b.size());
    assertEquals("B1", text(b, 0));
    assertEquals("A2", text(b, 1));
    assertEquals("C2", text(b, 2));
    assertEquals("A1", text(b, 3));
    assertFalse(b.isDirty());
  }

  @Test public void omitDropsMatchingRowsSortedAndUsesTheSingular() {
    Buffer b = buf("B", "A", "C");
    PrimaryEngine.Outcome o = sort(b, "SORT OMIT(1,1,EQ,'B')");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 1 row removed (OMIT)", o.message);
    assertEquals(2, b.size());
    assertEquals("A", text(b, 0));
    assertEquals("C", text(b, 1));
  }

  @Test public void conditionKeepsAllRowsAndStillSorts() {
    Buffer b = buf("c", "a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT INCLUDE(1,1,NE,'Z')");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 0 rows removed (INCLUDE)", o.message);
    assertEquals(3, b.size());
    assertEquals("a", text(b, 0));
    assertEquals("b", text(b, 1));
    assertEquals("c", text(b, 2));
  }

  @Test public void conditionAppliesOnlyToTheLabelRange() {
    Buffer b = buf("z", "b", "d", "a", "x");
    b.line(1).setLabel("A");
    b.line(3).setLabel("B");
    PrimaryEngine.Outcome o = sort(b, "SORT .A .B INCLUDE(1,1,NE,'b')");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 1 row removed (INCLUDE)", o.message);
    assertEquals(4, b.size());
    assertEquals("z", text(b, 0));
    assertEquals("a", text(b, 1));
    assertEquals("d", text(b, 2));
    assertEquals("x", text(b, 3));
  }

  @Test public void conditionRequiresTheWholeRecordInTheBounds() {
    Buffer b = buf("abcd", "efgh");
    assertTrue(new PrimaryEngine().exec(b, "BOUNDS 2 3", 20, 72).ok);
    PrimaryEngine.Outcome o = sort(b, "SORT INCLUDE(1,1,EQ,'a')");
    assertFalse(o.ok);
    assertEquals(SortSpec.boundsRefusal("INCLUDE"), o.message);
    assertEquals(2, b.size());
    assertEquals("abcd", text(b, 0));
    assertEquals("efgh", text(b, 1));
    assertFalse(b.isDirty());
  }

  @Test public void conditionCannotBeCombinedWithXorNx() {
    Buffer b = buf("b", "a");
    PrimaryEngine.Outcome o = sort(b, "SORT X INCLUDE(1,1,EQ,'a')");
    assertFalse(o.ok);
    assertEquals(SortSpec.xnxRefusal("INCLUDE"), o.message);
    o = sort(b, "SORT OMIT(1,1,EQ,'a') NX");
    assertFalse(o.ok);
    assertEquals(SortSpec.xnxRefusal("OMIT"), o.message);
    assertEquals("b", text(b, 0));
    assertEquals("a", text(b, 1));
    assertFalse(b.isDirty());
  }

  @Test public void conditionSourceColumnsMustFitTheRecord() {
    Buffer b = buf("abcd", "efgh");
    PrimaryEngine.Outcome o = sort(b, "SORT INCLUDE(4,2,EQ,'  ')");
    assertFalse(o.ok);
    assertTrue(o.message.contains("exceeds record length 4"), o.message);
    o = sort(b, "SORT OMIT(10,1,EQ,' ')");
    assertFalse(o.ok);
    assertTrue(o.message.contains("exceeds record length 4"), o.message);
    assertEquals("abcd", text(b, 0));
    assertEquals(4, b.getLrecl());
    assertFalse(b.isDirty());
  }

  @Test public void conditionSyntaxErrorsChangeNothing() {
    Buffer b = buf("abcd", "efgh");
    PrimaryEngine.Outcome o = sort(b, "SORT INCLUDE(1,1,EQ,'AB')");
    assertFalse(o.ok);
    assertTrue(o.message.contains("literal length"), o.message);
    o = sort(b, "SORT INCLUDE(1,1,EQ,'a') OMIT(1,1,EQ,'b')");
    assertFalse(o.ok);
    assertTrue(o.message.contains("Specify only one"), o.message);
    o = sort(b, "SORT INCLUDE(1,1,EQ,'a') CH");
    assertFalse(o.ok);
    assertTrue(o.message.contains("Invalid SORT operand"), o.message);
    assertEquals("abcd", text(b, 0));
    assertEquals("efgh", text(b, 1));
    assertFalse(b.isDirty());
  }

  @Test public void allRowsOmittedByConditionRemoveTheRange() {
    Buffer b = buf("c", "a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT INCLUDE(1,1,EQ,'Z')");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 3 rows removed (INCLUDE)", o.message);
    assertEquals(0, b.size());
    assertTrue(b.undo());
    assertEquals(3, b.size());
    assertEquals("c", text(b, 0));
    assertEquals("a", text(b, 1));
    assertEquals("b", text(b, 2));

    // Con un filtro duplicati la rimozione totale non diventa un errore
    // "nessuna riga tenuta": il filtro non ha nulla da valutare.
    Buffer c = buf("x", "y");
    o = sort(c, "SORT NODUPS INCLUDE(1,1,EQ,'Z') 1 1");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 2 rows removed (INCLUDE)", o.message);
    assertEquals(0, c.size());
  }

  @Test public void aDuplicateFilterThatKeepsNoRowLeavesTheConditionUnapplied() {
    Buffer b = buf("z", "a1", "a2");
    PrimaryEngine.Outcome o = sort(b, "SORT NODUPS INCLUDE(1,1,EQ,'a') 1 1");
    assertFalse(o.ok);
    assertEquals(SortSpec.allDuplicates("NODUPS"), o.message);
    assertEquals(3, b.size());
    assertEquals("z", text(b, 0));
    assertEquals("a1", text(b, 1));
    assertEquals("a2", text(b, 2));
    assertFalse(b.isDirty());
    assertFalse(b.undo());
  }

  @Test public void conditionRunsBeforeInrecAndOutrecNumbersTheFinalOrder() {
    Buffer b = buf("a-9", "x", "a-1");
    PrimaryEngine.Outcome o = sort(b,
        "SORT INCLUDE(1,1,EQ,'a') INREC(1,3,SEQNUM,2) 1 5 OUTREC(SEQNUM,2,1,5)");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 1 row removed (INCLUDE)", o.message);
    assertEquals(2, b.size());
    // INREC numera le righe tenute nell'ordine originale: a-9 -> 01, a-1 -> 02;
    // dopo l'ordinamento per colonne 1-5 OUTREC numera 1..2 nell'ordine finale.
    assertEquals("01a-102", text(b, 0));
    assertEquals("02a-901", text(b, 1));
    assertEquals(7, b.getLrecl());
    assertTrue(b.undo());
    assertEquals(3, b.size());
    assertEquals("a-9", text(b, 0));
    assertEquals("x", text(b, 1));
    assertEquals("a-1", text(b, 2));
  }

  @Test public void sequenceOverflowCountsTheConditionKeptRows() {
    // 10 righe, 9 tenute: INREC con SEQNUM di 1 cifra entra (max 9).
    String[] rows = new String[10];
    for (int i = 0; i < 9; i++) rows[i] = "a" + i;
    rows[9] = "b";
    Buffer b = buf(rows);
    PrimaryEngine.Outcome o = sort(b,
        "SORT INCLUDE(1,1,EQ,'a') INREC(SEQNUM,1,1,2)");
    assertTrue(o.ok, o.message);
    assertEquals(9, b.size());
    assertEquals("1a0", text(b, 0));
    assertEquals("9a8", text(b, 8));
    assertEquals(3, b.getLrecl());

    // 10 righe tenute: INREC SEQNUM di 1 cifra rifiuta prima di modificare.
    String[] same = new String[10];
    for (int i = 0; i < same.length; i++) same[i] = "a" + i;
    Buffer c = buf(same);
    o = sort(c, "SORT INCLUDE(1,1,EQ,'a') INREC(SEQNUM,1,1,2)");
    assertFalse(o.ok);
    assertTrue(o.message.contains("SEQNUM 1 allows at most 9 rows"), o.message);
    assertEquals(10, c.size());
    assertEquals("a0", text(c, 0));
    assertFalse(c.isDirty());

    // OUTREC controlla le righe tenute: 5 entrano in una cifra.
    Buffer d = buf("a1", "x", "a2", "y", "a3", "a4", "a5");
    o = sort(d, "SORT INCLUDE(1,1,EQ,'a') OUTREC(SEQNUM,1,1,2)");
    assertTrue(o.ok, o.message);
    assertEquals(5, d.size());
    assertEquals("1a1", text(d, 0));
    assertEquals("5a5", text(d, 4));
  }

  @Test public void conditionAndDuplicateFilterCombineTheirCounts() {
    Buffer b = buf("a1", "a2", "b1", "b2", "c1", "z");
    PrimaryEngine.Outcome o = sort(b, "SORT INCLUDE(1,1,NE,'z') UNIQUE 1 1");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 1 row removed (INCLUDE) - 2 duplicates removed", o.message);
    assertEquals(3, b.size());
    assertEquals("a1", text(b, 0));
    assertEquals("b1", text(b, 1));
    assertEquals("c1", text(b, 2));
  }

  @Test public void flagsTravelWithKeptRowsAndOmittedRowsAreGone() {
    Buffer b = buf("b", "c", "a");
    b.line(0).setLabel("DROP");
    b.line(1).setExcluded(true);
    b.line(2).setLabel("KEEP");
    PrimaryEngine.Outcome o = sort(b, "SORT OMIT(1,1,EQ,'b')");
    assertTrue(o.ok, o.message);
    assertEquals(2, b.size());
    assertEquals("a", text(b, 0));
    assertEquals("KEEP", b.line(0).getLabel());
    assertFalse(b.line(0).isExcluded());
    assertEquals("c", text(b, 1));
    assertNull(b.line(1).getLabel());
    assertTrue(b.line(1).isExcluded());
  }

  @Test public void conditionUsesTheCharsetHex() {
    Buffer b = buf("0", "A");
    PrimaryEngine e = new PrimaryEngine();
    e.setCharset(java.nio.charset.Charset.forName("IBM037"));
    PrimaryEngine.Outcome o = e.exec(b, "SORT INCLUDE(1,1,LT,'0')", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 1 row removed (INCLUDE)", o.message);
    assertEquals(1, b.size());
    assertEquals("A", text(b, 0));
  }

  @Test public void fixedRecordsKeepTheirLrecl() {
    Buffer b = new Buffer();
    b.setFixedLrecl(5);
    for (String r : new String[] {"B0001", "A0002", "B0003", "A0004"}) b.getLines().add(new Line(r));
    PrimaryEngine.Outcome o = sort(b, "SORT INCLUDE(1,1,EQ,'A')");
    assertTrue(o.ok, o.message);
    assertEquals("Sorted - 2 rows removed (INCLUDE)", o.message);
    assertTrue(b.isFixedLrecl());
    assertEquals(5, b.getLrecl());
    assertEquals(2, b.size());
    assertEquals("A0002", text(b, 0));
    assertEquals("A0004", text(b, 1));
  }

  @Test public void interruptingTheConditionScanChangesNothing() {
    String[] rows = new String[2500];
    for (int i = 0; i < rows.length; i++) rows[i] = String.format("A%04d", i);
    Buffer b = buf(rows);
    PrimaryEngine e = new PrimaryEngine();
    e.setPump(() -> true);
    PrimaryEngine.Outcome o = e.exec(b, "SORT INCLUDE(1,1,EQ,'A')", 20, 72);
    assertFalse(o.ok);
    assertEquals("Sort interrupted", o.message);
    assertEquals(2500, b.size());
    assertEquals("A0000", text(b, 0));
    assertEquals("A2499", text(b, 2499));
    assertFalse(b.isDirty());
    assertFalse(b.undo());
  }
}
