package mvsedit.edit;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Copy/cut of a stream selection: partial first and last rows, no padding. */
public class FlowBlockTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void copyTakesTheFirstAndLastRowPartially() {
    Buffer b = buf("abcdef", "ghij", "klmnop");
    FlowMark m = FlowMark.cells(0, 2, 2, 3);
    assertEquals(Arrays.asList("cdef", "ghij", "klmn"), FlowBlock.copy(b, m));
  }

  @Test public void copyIsTheSameBackwards() {
    Buffer b = buf("abcdef", "ghij", "klmnop");
    assertEquals(Arrays.asList("cdef", "ghij", "klmn"),
        FlowBlock.copy(b, FlowMark.cells(2, 3, 0, 2)));
  }

  @Test public void copyNeverPadsShortRows() {
    Buffer b = buf("ab", "", "cdef");
    assertEquals(Arrays.asList("b", "", "cd"), FlowBlock.copy(b, FlowMark.cells(0, 1, 2, 1)));
  }

  @Test public void cutBlanksTheCellsAndKeepsTheRows() {
    Buffer b = buf("abcdef", "ghij", "klmnop");
    FlowBlock.cut(b, FlowMark.cells(0, 2, 2, 3));
    assertEquals(3, b.size());
    assertEquals("ab    ", b.line(0).getText());
    assertEquals("    ", b.line(1).getText());
    assertEquals("    op", b.line(2).getText());
  }

  @Test public void cutNeverSplitsASurrogatePair() {
    Buffer b = buf("a\uD83D\uDE00b");
    FlowBlock.cut(b, FlowMark.cells(0, 1, 0, 1));
    assertEquals("a  b", b.line(0).getText());
  }

  @Test public void selectionBytesCountsOneNewlinePerRow() {
    Buffer b = buf("abc", "de");
    FlowMark m = FlowMark.cells(0, 0, 1, 1);
    assertEquals(3 + 1 + 2 + 1, FlowBlock.selectionBytes(b, m));
  }

  @Test public void selectAllTrimsTheTrailingSpaces() {
    Buffer b = buf("a   ", "bc  ");
    FlowMark m = FlowBlock.selectAll(b);
    assertNotNull(m);
    assertEquals(Arrays.asList("a", "bc"), FlowBlock.copy(b, m));
    assertNull(FlowBlock.selectAll(new Buffer()));
  }

  @Test public void selectAllRefusesMoreThanEightMegabytes() {
    Buffer b = buf("x".repeat((int) RectBlock.MAX_SELECTION_BYTES + 1));
    assertNull(FlowBlock.selectAll(b));
  }

  @Test public void deleteSameRowRemovesTheRange() {
    Buffer b = buf("abcdef");
    DeleteResult r = FlowBlock.delete(b, FlowMark.cells(0, 1, 0, 4));
    assertTrue(r.ok);
    assertEquals("af", b.line(0).getText());
    assertEquals(0, r.row);
    assertEquals(1, r.col);
    b = buf("abcdef");
    FlowBlock.delete(b, FlowMark.cells(0, 4, 0, 1)); // backwards
    assertEquals("af", b.line(0).getText());
  }

  @Test public void deleteAcrossRowsJoinsTheLines() {
    Buffer b = buf("abcdef", "ghij", "klmnop");
    DeleteResult r = FlowBlock.delete(b, FlowMark.cells(0, 2, 2, 3));
    assertTrue(r.ok);
    assertEquals(1, b.size());
    assertEquals("abop", b.line(0).getText());
    assertEquals(0, r.row);
    assertEquals(2, r.col);
  }

  @Test public void anEndAtTheNextRowStartCopiesTheLineBreak() {
    Buffer b = buf("abc", "ghi");
    // boundaries (0,1)..(1,0): the selected cells are "bc" plus the line break,
    // no cell of the second row
    assertEquals(Arrays.asList("bc", ""), FlowBlock.copy(b, FlowMark.of(0, 1, 1, 0)));
  }

  @Test public void deleteOfAnEndAtTheNextRowStartKeepsTheNextRow() {
    Buffer b = buf("abc", "ghi");
    DeleteResult r = FlowBlock.delete(b, FlowMark.of(0, 1, 1, 0));
    assertTrue(r.ok);
    assertEquals(1, b.size());
    assertEquals("aghi", b.line(0).getText(), "the second row survives, joined to the first");
  }

  @Test public void deleteRemovesTheEmptyRowsInTheMiddle() {
    Buffer b = buf("abc", "", "def");
    FlowBlock.delete(b, FlowMark.cells(0, 1, 2, 1));
    assertEquals(1, b.size());
    assertEquals("af", b.line(0).getText());
  }

  @Test public void deleteParkTheCaretWhenTheEndIsPastTheText() {
    Buffer b = buf("abc", "de");
    FlowBlock.delete(b, FlowMark.cells(0, 1, 1, 99));
    assertEquals(1, b.size());
    assertEquals("a", b.line(0).getText());
  }

  @Test public void deleteOfAWholeTextSelectionLeavesOneEmptyRow() {
    Buffer b = buf("a   ", "bc  ");
    FlowMark m = FlowBlock.selectAll(b);
    assertNotNull(m);
    DeleteResult r = FlowBlock.delete(b, m);
    assertTrue(r.ok);
    assertEquals(1, b.size());
    assertEquals("", b.line(0).getText());
    assertTrue(b.isDirty());
  }

  @Test public void deleteNeverSplitsASurrogatePair() {
    Buffer b = buf("a\uD83D\uDE00b");
    FlowBlock.delete(b, FlowMark.cells(0, 1, 0, 1));
    assertEquals("ab", b.line(0).getText());
  }

  @Test public void aFixedMergeOverLreclIsRefusedWithoutChanges() {
    Buffer b = buf("ABCDE", "FGHIJ");
    b.setFixedLrecl(5);
    DeleteResult r = FlowBlock.delete(b, FlowMark.cells(0, 4, 1, 0));
    assertFalse(r.ok);
    assertTrue(r.message.contains("FIXED record"), r.message);
    assertEquals(2, b.size());
    assertEquals("ABCDE", b.line(0).getText());
    assertEquals("FGHIJ", b.line(1).getText());
    assertFalse(b.isDirty());
  }

  @Test public void aFixedMergeThatFitsIsAllowed() {
    Buffer b = buf("ABC", "DEF");
    b.setFixedLrecl(8);
    DeleteResult r = FlowBlock.delete(b, FlowMark.cells(0, 1, 1, 1));
    assertTrue(r.ok, r.message);
    assertEquals(1, b.size());
    assertEquals("AF", b.line(0).getText());
  }

  @Test public void deleteIsUndoable() {
    Buffer b = buf("abc", "def");
    b.snapshot(); // baseline
    FlowBlock.delete(b, FlowMark.cells(0, 1, 1, 1));
    assertEquals(1, b.size());
    assertTrue(b.undo());
    assertEquals(2, b.size());
    assertEquals("abc", b.line(0).getText());
    assertEquals("def", b.line(1).getText());
  }

  @Test public void selectionBlockDispatchesOnTheKind() {
    Buffer b = buf("abc", "def");
    Selection block = RectBlock.selectAll(b);
    Selection text = SelectionBlock.selectAll(b, true);
    assertTrue(block instanceof RectMark);
    assertTrue(text instanceof FlowMark);
    assertEquals(Arrays.asList("abc", "def"), SelectionBlock.copy(b, block, false));
    assertEquals(Arrays.asList("abc", "def"), SelectionBlock.copy(b, text, false));
    Buffer br = buf("abc");
    Buffer bt = buf("abc");
    assertTrue(SelectionBlock.delete(br, RectMark.cells(0, 1, 0, 1)).ok);
    assertTrue(SelectionBlock.delete(bt, FlowMark.cells(0, 1, 0, 1)).ok);
    assertEquals("ac", br.line(0).getText());
    assertEquals("ac", bt.line(0).getText());
  }

  @Test public void fixedRecordsKeepTheWholeRectangleInTextModeToo() {
    Buffer b = buf("AB", "CDEFG");
    b.setFixedLrecl(5);
    Selection m = SelectionBlock.selectAll(b, true);
    assertTrue(m.isBlock(), "fixed padding is real data");
    assertEquals(Arrays.asList("AB   ", "CDEFG"), SelectionBlock.copy(b, m, false));
  }
}
