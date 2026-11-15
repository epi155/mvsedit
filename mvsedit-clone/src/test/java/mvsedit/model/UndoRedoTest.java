package mvsedit.model;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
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
}
