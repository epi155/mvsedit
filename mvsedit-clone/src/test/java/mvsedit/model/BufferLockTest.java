package mvsedit.model;

import mvsedit.io.view.ViewSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * LOCK/UNLOCK: flag di sessione del buffer EDIT, distinto da VIEW. Non tocca
 * dirty ne' l'undo; l'apertura di un altro file in place lo azzera.
 */
public class BufferLockTest {
  @TempDir Path dir;

  private static Buffer edit(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void aFreshEditBufferIsEditable() {
    Buffer b = edit("A");
    assertTrue(b.isEdit());
    assertFalse(b.isView());
    assertFalse(b.isLocked());
    assertFalse(b.isReadOnly());
    assertTrue(b.isEditable());
  }

  @Test public void lockMakesAnEditReadOnlyButStillAnEdit() {
    Buffer b = edit("A");
    b.setLocked(true);
    assertTrue(b.isLocked());
    assertTrue(b.isReadOnly());
    assertFalse(b.isEditable());
    assertTrue(b.isEdit(), "locked EDIT keeps its storage/Line semantics");
    assertFalse(b.isView());
    b.setLocked(false);
    assertFalse(b.isLocked());
    assertTrue(b.isEditable());
  }

  @Test public void aViewIsReadOnlyRegardlessOfTheLockFlag() throws Exception {
    Path p = dir.resolve("v.txt");
    Files.writeString(p, "A\n", StandardCharsets.UTF_8);
    Buffer b = Buffer.view(ViewSession.startSync(p, StandardCharsets.UTF_8), "v.txt");
    assertTrue(b.isView());
    assertFalse(b.isLocked());
    assertTrue(b.isReadOnly());
    assertFalse(b.isEditable());
    b.setLocked(true); // VIEW resta VIEW: il flag non la trasforma
    assertTrue(b.isView());
    assertTrue(b.isReadOnly());
    assertFalse(b.isEditable());
  }

  @Test public void adoptCopiesTheLockFlag() {
    Buffer target = edit("old");
    target.setLocked(true);
    Buffer fresh = edit("new");
    assertFalse(fresh.isLocked());
    target.adopt(fresh);
    assertFalse(target.isLocked(), "un altro file in place riparte sbloccato");
    fresh.setLocked(true);
    target.adopt(fresh);
    assertTrue(target.isLocked());
    assertTrue(target.isReadOnly());
  }

  @Test public void lockDoesNotTouchDirtyOrUndo() {
    Buffer b = edit("A", "B");
    b.setDirty(false);
    b.snapshot();
    b.setText(0, "X");
    b.setDirty(false); // come dopo un SAVE
    b.setLocked(true);
    assertFalse(b.isDirty());
    b.setLocked(false);
    assertTrue(b.undo());
    assertEquals("A", b.text(0));
  }
}
