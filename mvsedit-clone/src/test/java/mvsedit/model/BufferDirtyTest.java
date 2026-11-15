package mvsedit.model;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class BufferDirtyTest {
  @Test public void firesOncePerCleanToDirtyTransition() {
    Buffer b = new Buffer();
    int[] n = {0};
    b.setOnBecameDirty(() -> n[0]++);
    b.touch();
    b.touch();
    b.setDirty(true);
    assertEquals(1, n[0]);
    b.setDirty(false);          // saving re-arms the notification
    b.touch();
    assertEquals(2, n[0]);
  }

  @Test public void undoRedoNotifyOnFirstDirty() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("a"));
    b.snapshot();
    b.getLines().add(new Line("b"));
    int[] n = {0};
    b.setOnBecameDirty(() -> n[0]++);
    assertTrue(b.undo());       // clean -> dirty
    assertEquals(1, n[0]);
    assertTrue(b.redo());       // already dirty: no second notice
    assertEquals(1, n[0]);
  }
}
