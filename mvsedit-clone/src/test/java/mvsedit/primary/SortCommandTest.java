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
}
