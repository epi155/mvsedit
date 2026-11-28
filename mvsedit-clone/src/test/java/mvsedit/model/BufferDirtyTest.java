package mvsedit.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class BufferDirtyTest {
  private static Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  /** Una modifica annullabile, come la fa l'editor (snapshot + testo + touch). */
  private static void edit(Buffer b, String text) {
    b.snapshot();
    b.setText(0, text);
    b.touch();
  }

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

  @Test public void undoBackToTheOriginalClearsDirty() {
    Buffer b = buf("a");
    edit(b, "b");
    assertTrue(b.isDirty());
    edit(b, "c");               // closes the first step and opens the second
    assertTrue(b.isDirty());
    assertTrue(b.undo());       // c -> b: still not the original
    assertTrue(b.isDirty());
    assertTrue(b.undo());       // b -> a: back to the loaded content
    assertFalse(b.isDirty(), "undo to the original must clear the modified flag");
  }

  @Test public void redoAfterUndoToTheOriginalMarksDirtyAgain() {
    Buffer b = buf("a");
    edit(b, "b");
    assertTrue(b.undo());
    assertFalse(b.isDirty());
    assertTrue(b.redo());
    assertTrue(b.isDirty());
  }

  @Test public void undoToTheSavedStateClearsDirty() {
    Buffer b = buf("a");
    edit(b, "b");
    b.setDirty(false);          // SAVE
    edit(b, "c");
    assertTrue(b.isDirty());
    assertTrue(b.undo());       // c -> b, the saved version
    assertFalse(b.isDirty());
    assertTrue(b.redo());       // b -> c
    assertTrue(b.isDirty());
  }

  @Test public void undoBelowTheSavedStateIsModifiedAgain() {
    Buffer b = buf("a");
    edit(b, "b");
    b.setDirty(false);          // SAVE at "b"
    assertTrue(b.undo());       // back to "a", the saved bytes are gone
    assertTrue(b.isDirty());
    assertTrue(b.redo());       // "b" again: the saved content
    assertFalse(b.isDirty());
  }

  @Test public void aTrimmedHistoryNeverBecomesCleanAgain() {
    Buffer b = buf("start");
    // MAX_UNDO_FRAMES + 1 modifiche: la prima esce dallo stack, quindi lo stato
    // iniziale non e' piu' raggiungibile e il file resta modificato.
    for (int i = 1; i <= Buffer.MAX_UNDO_FRAMES + 1; i++) edit(b, "v" + i);
    int undone = 0;
    while (b.undo()) undone++;
    assertEquals(Buffer.MAX_UNDO_FRAMES, undone);
    assertTrue(b.isDirty(), "the original state fell out of the undo history");
  }

  @Test public void aFullHistoryStillReachesTheOriginal() {
    Buffer b = buf("start");
    for (int i = 1; i <= Buffer.MAX_UNDO_FRAMES; i++) edit(b, "v" + i);
    while (b.undo()) { /* torna all'inizio */ }
    assertFalse(b.isDirty());
  }

  @Test public void untrackedChangeSurvivesTheUndoOfLaterSteps() {
    Buffer b = buf("a");
    b.touch();                  // no snapshot: this change cannot be undone
    edit(b, "b");
    assertTrue(b.undo());       // back to the untracked content
    assertTrue(b.isDirty(), "an untracked change is never undone");
    b.setDirty(false);          // saving makes that content the clean one
    edit(b, "c");
    assertTrue(b.undo());
    assertFalse(b.isDirty());
  }

  @Test public void notificationFiresAgainAfterUndoToClean() {    Buffer b = buf("a");
    edit(b, "b");
    int[] n = {0};
    b.setOnBecameDirty(() -> n[0]++);
    assertTrue(b.undo());       // dirty -> clean (the notification is not re-armed)
    assertFalse(b.isDirty());
    assertEquals(0, n[0]);
    edit(b, "c");               // clean -> dirty again
    assertTrue(b.isDirty());
    assertEquals(1, n[0]);
  }
}
