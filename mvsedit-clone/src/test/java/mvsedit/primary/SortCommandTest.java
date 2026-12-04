package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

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
    assertTrue(sort(b, "SORT 1 2 A 20 20 D").ok);
    assertEquals("K1                  M2", text(b, 0)); // second field, descending
    assertEquals("K1                  M1", text(b, 1));
  }

  @Test public void theFirstFieldDecidesWhenItDiffers() {
    Buffer b = buf("K2                  M1", "K1                  M2");
    assertTrue(sort(b, "SORT 1 2 A 20 20 D").ok);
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

  @Test public void aMixedOrderIsAnError() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = sort(b, "SORT 1 2 A 3 4");
    assertFalse(o.ok);
    assertTrue(o.message.contains("A or D"), o.message);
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

  @Test public void anOversizedSortIsRefusedInsteadOfOOM() {
    String[] rows = new String[20_000];
    java.util.Arrays.fill(rows, "X".repeat(80));
    Buffer b = buf(rows);
    PrimaryEngine e = new PrimaryEngine();
    e.heap = () -> 1_000_000L; // budget minimo: 16 MiB, la stima e' piu' alta
    PrimaryEngine.Outcome o = e.exec(b, "SORT", 20, 72);
    assertFalse(o.ok);
    assertTrue(o.message.contains("too large"), o.message);
    assertEquals("X".repeat(80), text(b, 0)); // nulla e' stato toccato
  }

  @Test public void anEmptyBufferIsSafe() {
    Buffer b = new Buffer();
    PrimaryEngine.Outcome o = sort(b, "SORT");
    assertTrue(o.ok);
    assertEquals("Sorted", o.message);
    assertEquals(0, b.size());
  }
}
