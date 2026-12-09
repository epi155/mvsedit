package mvsedit.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class UndoRedoTest {
  private static Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }
  private static List<String> texts(Buffer b) {
    List<String> t = new ArrayList<>();
    for (Line l : b.getLines()) t.add(l.getText());
    return t;
  }
  private static void edit(Buffer b, String s) { // a snapshot-guarded change
    b.snapshot();
    b.getLines().add(new Line(s));
    b.touch();
  }

  @Test public void undoRestoresPrevState() {
    Buffer b = buf("a");
    edit(b, "b");
    assertEquals(List.of("a", "b"), texts(b));
    assertTrue(b.undo());
    assertEquals(List.of("a"), texts(b));
  }

  @Test public void redoReappliesUndone() {
    Buffer b = buf("a");
    edit(b, "b");
    b.undo();
    assertTrue(b.redo());
    assertEquals(List.of("a", "b"), texts(b));
  }

  @Test public void newEditInvalidatesRedo() {
    Buffer b = buf("a");
    edit(b, "b");
    b.undo();
    edit(b, "c");                 // the new snapshot clears the redo branch
    assertFalse(b.redo());
    assertEquals(List.of("a", "c"), texts(b));
  }

  @Test public void emptyStacks() {
    Buffer b = buf("a");
    assertFalse(b.undo());
    assertFalse(b.redo());
  }

  @Test public void fullRoundTrip() {
    Buffer b = buf("a");
    edit(b, "b");
    edit(b, "c");
    assertTrue(b.undo());         // a,b
    assertTrue(b.undo());         // a
    assertEquals(List.of("a"), texts(b));
    assertTrue(b.redo());         // a,b
    assertTrue(b.redo());         // a,b,c
    assertEquals(List.of("a", "b", "c"), texts(b));
    assertFalse(b.redo());
  }

  @Test public void clearUndoDropsBothStacks() {
    Buffer b = buf("a");
    edit(b, "b");
    b.undo();
    b.clearUndo();
    assertFalse(b.undo());
    assertFalse(b.redo());
  }

  // ---- delta log: only the changed rows are kept ----

  @Test public void textEditIsUndoneAndRedone() {
    Buffer b = buf("a", "b");
    b.snapshot();
    b.setText(0, "a2");
    b.setText(1, "b2");
    assertTrue(b.undo());
    assertEquals(List.of("a", "b"), texts(b));
    assertTrue(b.redo());
    assertEquals(List.of("a2", "b2"), texts(b));
  }

  @Test public void typingOnOneRowCoalescesIntoOneStep() {
    Buffer b = buf("x");
    b.snapshot();
    b.setText(0, "xy");
    b.setText(0, "xyz");
    b.setText(0, "xyzw");
    assertTrue(b.undo());
    assertEquals(List.of("x"), texts(b)); // one step, one pre-image
    assertFalse(b.undo());
  }

  @Test public void undoKeepsOnlyTheEditedRowsNotTheWholeBuffer() {
    Buffer b = new Buffer();
    for (int i = 0; i < 20000; i++) b.getLines().add(new Line("row " + i));
    assertEquals(0, b.undoBytes()); // what is loaded is the baseline
    b.snapshot();
    b.setText(19999, "changed");
    b.snapshot();
    assertTrue(b.undoBytes() < 1000, "undo bytes: " + b.undoBytes());
    assertTrue(b.undo());
    assertEquals("row 19999", b.text(19999));
  }

  @Test public void removedRowsComeBackWithTheirFlags() {
    Buffer b = buf("a", "b", "c");
    b.line(1).setLabel("HERE");
    b.line(1).setExcluded(true);
    b.snapshot();
    b.getLines().remove(1);
    b.snapshot();
    assertTrue(b.undo());
    assertEquals(3, b.size());
    assertEquals("b", b.text(1));
    assertEquals("HERE", b.line(1).getLabel());
    assertTrue(b.isExcluded(1));
  }

  @Test public void budgetDropsTheOldestSteps() {
    Buffer b = buf("0");
    b.setUndoBudget(400);
    for (int i = 1; i <= 20; i++) {
      b.snapshot();
      b.setText(0, "value " + i);
    }
    b.snapshot();
    int steps = 0;
    while (b.undo()) steps++;
    assertTrue(steps >= 1, "at least the most recent step survives");
    assertTrue(steps < 20, "the budget must drop the oldest steps, kept " + steps);
  }

  @Test public void aSnapshotWithoutChangesIsNotAnUndoStep() {
    Buffer b = buf("a");
    b.snapshot();
    b.setText(0, "b");
    b.snapshot(); // a command that changed nothing
    assertTrue(b.undo());
    assertEquals(List.of("a"), texts(b));
    assertFalse(b.undo(), "the no-op step is not in the history");
  }

  @Test public void firstEditAfterUndoIsRecorded() {
    Buffer b = buf("a");
    b.snapshot();
    b.setText(0, "b");
    assertTrue(b.undo());
    b.snapshotOncePerStroke(); // as the keyboard path does (frame is closed)
    b.setText(0, "c");
    assertTrue(b.undo());
    assertEquals(List.of("a"), texts(b));
  }

  @Test public void bulkDeleteIsOneUndoStep() {
    Buffer b = buf("a", "b", "c", "d", "e");
    b.snapshot();
    assertTrue(b.removeRows(1, 3));
    assertEquals(List.of("a", "e"), texts(b));
    assertTrue(b.undo());
    assertEquals(List.of("a", "b", "c", "d", "e"), texts(b));
  }

  @Test public void aDeleteTooLargeForUndoDropsTheHistory() {
    int n = Buffer.MAX_UNDO_DELETE_ROWS + 10;
    Buffer b = new Buffer();
    for (int i = 0; i < n; i++) b.getLines().add(new Line("row " + i));
    b.snapshot();
    b.setText(0, "changed"); // a step that would otherwise be undoable
    b.snapshot();
    assertFalse(b.removeRows(0, Buffer.MAX_UNDO_DELETE_ROWS + 5), "history must be dropped");
    assertEquals(5, b.size());
    assertTrue(b.isDirty());
    assertFalse(b.undo(), "the huge delete is not undoable");
    assertEquals(5, b.size(), "undo left the content alone");
  }

  @Test public void anOpenStepOverTheUndoBudgetIsDropped() {
    Buffer b = buf("a", "b");
    b.setUndoBudget(2000);
    b.snapshot();
    b.setText(0, "x".repeat(600)); // 48 + 2 + 1200 bytes
    assertFalse(b.undoDropped());
    b.setText(1, "y".repeat(600)); // the second pre-image exceeds the budget
    assertTrue(b.undoDropped());
    assertFalse(b.undo(), "the oversized step is not undoable");
    assertEquals("x".repeat(600), b.text(0));
    assertEquals("y".repeat(600), b.text(1));
    assertTrue(b.isDirty());
  }

  @Test public void aDeleteOverTheUndoBudgetDropsTheHistory() {
    Buffer b = new Buffer();
    for (int i = 0; i < 10; i++) b.getLines().add(new Line("r".repeat(200)));
    b.setUndoBudget(1000);
    b.snapshot();
    b.setText(0, "changed"); // a step that would otherwise be undoable
    b.snapshot();
    // 5 pre-images of 200 chars are over the budget even if below the row cap
    assertFalse(b.removeRows(1, 5), "history must be dropped");
    assertTrue(b.undoDropped());
    assertEquals(5, b.size());
    assertFalse(b.undo(), "the huge delete is not undoable");
    assertEquals(5, b.size(), "undo left the content alone");
    assertTrue(b.isDirty());
  }

  @Test public void underBudgetBulkDeleteIsStillUndoable() {
    Buffer b = new Buffer();
    for (int i = 0; i < 10; i++) b.getLines().add(new Line("r".repeat(200)));
    b.setUndoBudget(2000);
    b.snapshot();
    assertTrue(b.removeRows(1, 3)); // 3 * 448 bytes fit
    assertFalse(b.undoDropped());
    assertTrue(b.undo());
    assertEquals(10, b.size());
    assertEquals("r".repeat(200), b.text(1));
  }
}
