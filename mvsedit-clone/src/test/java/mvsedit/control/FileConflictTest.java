package mvsedit.control;

import mvsedit.io.FileStamp;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

public class FileConflictTest {
  @Test public void aCleanBufferOffersReloadFirst() {
    List<FileConflict.Action> o = FileConflict.options(FileStamp.State.MODIFIED, false);
    assertEquals(List.of(FileConflict.Action.RELOAD, FileConflict.Action.COMPARE,
        FileConflict.Action.KEEP, FileConflict.Action.SAVE_AS,
        FileConflict.Action.CANCEL), o);
  }

  @Test public void aDirtyBufferOffersKeepFirst() {
    List<FileConflict.Action> o = FileConflict.options(FileStamp.State.MODIFIED, true);
    assertEquals(FileConflict.Action.KEEP, o.get(0));
    assertEquals(FileConflict.Action.COMPARE, o.get(1));
    assertEquals(FileConflict.Action.RELOAD, o.get(2));
    assertTrue(o.contains(FileConflict.Action.SAVE_AS));
    assertTrue(o.contains(FileConflict.Action.CANCEL));
  }

  @Test public void aViewCannotSaveSoItOnlyOffersReloadAndCompare() {
    assertEquals(List.of(FileConflict.Action.RELOAD, FileConflict.Action.COMPARE,
        FileConflict.Action.CANCEL),
        FileConflict.options(FileStamp.State.MODIFIED, false, true));
    assertEquals(List.of(FileConflict.Action.CANCEL),
        FileConflict.options(FileStamp.State.DELETED, false, true));
  }

  @Test public void aDeletedOrUnreadableFileCannotBeReloaded() {
    for (FileStamp.State s : List.of(FileStamp.State.DELETED, FileStamp.State.UNREADABLE)) {
      List<FileConflict.Action> o = FileConflict.options(s, false);
      assertFalse(o.contains(FileConflict.Action.RELOAD), s.toString());
      assertEquals(List.of(FileConflict.Action.KEEP, FileConflict.Action.SAVE_AS,
          FileConflict.Action.CANCEL), o);
    }
  }

  @Test public void noOptionsWhenNothingChanged() {
    assertTrue(FileConflict.options(FileStamp.State.UNCHANGED, true).isEmpty());
    assertTrue(FileConflict.options(null, false).isEmpty());
  }

  @Test public void theChosenIndexIsMappedAndUnknownBecomesCancel() {
    List<FileConflict.Action> o = FileConflict.options(FileStamp.State.MODIFIED, false);
    assertEquals(FileConflict.Action.RELOAD, FileConflict.action(o, 0));
    assertEquals(FileConflict.Action.COMPARE, FileConflict.action(o, 1));
    assertEquals(FileConflict.Action.CANCEL, FileConflict.action(o, 4));
    assertEquals(FileConflict.Action.CANCEL, FileConflict.action(o, -1));
    assertEquals(FileConflict.Action.CANCEL, FileConflict.action(o, 99));
    assertEquals(FileConflict.Action.CANCEL, FileConflict.action(null, 0));
  }

  @Test public void everyActionHasALabelInEnglishAndItalian() {
    for (FileConflict.Action a : FileConflict.Action.values()) {
      String en = FileConflict.label(a, Locale.ENGLISH);
      String it = FileConflict.label(a, Locale.ITALIAN);
      assertFalse(en.isEmpty(), a.toString());
      assertFalse(it.isEmpty(), a.toString());
      assertNotEquals("file.conflict." + a, en);
    }
    String[] labels = FileConflict.labels(
        FileConflict.options(FileStamp.State.MODIFIED, false), Locale.ENGLISH);
    assertEquals(5, labels.length);
    assertEquals("Reload", labels[0]);
    assertEquals("Compare", labels[1]);
    assertEquals("Ricarica", FileConflict.labels(
        FileConflict.options(FileStamp.State.MODIFIED, false), Locale.ITALIAN)[0]);
  }

  @Test public void aDirtyReloadLabelWarnsThatChangesAreDiscarded() {
    List<FileConflict.Action> o = FileConflict.options(FileStamp.State.MODIFIED, true);
    String[] en = FileConflict.labels(o, true, Locale.ENGLISH);
    assertEquals("Reload (discard changes)", en[2]);
    String[] it = FileConflict.labels(o, true, Locale.ITALIAN);
    assertEquals("Ricarica (scarta le modifiche)", it[2]);
    // un buffer pulito mantiene l'etichetta breve
    assertEquals("Reload", FileConflict.labels(
        FileConflict.options(FileStamp.State.MODIFIED, false), false, Locale.ENGLISH)[0]);
  }

  @Test public void theMessageCarriesTheFileNameAndTheState() {
    String en = FileConflict.message("notes.txt", FileStamp.State.MODIFIED, false,
        Locale.ENGLISH);
    assertTrue(en.contains("notes.txt"), en);
    assertTrue(en.contains("changed on disk"), en);

    String dirty = FileConflict.message("notes.txt", FileStamp.State.MODIFIED, true,
        Locale.ENGLISH);
    assertTrue(dirty.contains("unsaved changes"), dirty);

    String gone = FileConflict.message("notes.txt", FileStamp.State.DELETED, true,
        Locale.ENGLISH);
    assertTrue(gone.contains("deleted"), gone);

    String unreadable = FileConflict.message("notes.txt", FileStamp.State.UNREADABLE, false,
        Locale.ENGLISH);
    assertTrue(unreadable.contains("cannot be read"), unreadable);

    String it = FileConflict.message("notes.txt", FileStamp.State.MODIFIED, false,
        Locale.ITALIAN);
    assertTrue(it.contains("notes.txt"), it);
    assertTrue(it.contains("modificato su disco"), it);
    assertTrue(it.contains("l'apertura"), it); // MessageFormat apostrophe raddoppiata
  }

  @Test public void theTitleIsLocalized() {
    assertEquals("File changed on disk", FileConflict.title(Locale.ENGLISH));
    assertEquals("File cambiato su disco", FileConflict.title(Locale.ITALIAN));
  }
}
