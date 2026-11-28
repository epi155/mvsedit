package mvsedit.control;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

public class ExitPolicyTest {
  @Test public void cleanEndsWithoutAsking() {
    assertFalse(EditController.endNeedsConfirm(false));
  }
  @Test public void modifiedFileAsksToSaveBeforeEnding() {
    assertTrue(EditController.endNeedsConfirm(true));
  }

  // ---- F3 / END: the save-before-exit popup -------------------------------

  @Test public void theEndPopupAsksToSaveOnTwoLines() {
    assertEquals("End", EditController.endDialogTitle(Locale.ENGLISH));
    String m = EditController.endDialogMessage(Locale.ENGLISH);
    String[] lines = m.split("\n");
    assertEquals(2, lines.length, "the message must be on two lines: " + m);
    assertEquals("The file has been modified.", lines[0]);
    assertEquals("Do you want to save it before exiting?", lines[1]);
  }

  @Test public void theEndPopupIsTranslated() {
    assertEquals("Fine", EditController.endDialogTitle(Locale.ITALIAN));
    String m = EditController.endDialogMessage(Locale.ITALIAN);
    String[] lines = m.split("\n");
    assertEquals(2, lines.length, "the message must be on two lines: " + m);
    assertEquals("Il file è stato modificato.", lines[0]);
    assertEquals("Salvo il file prima di uscire?", lines[1]);
  }

  @Test public void theEndPopupIsNotEllipsized() {
    for (Locale locale : new Locale[] { Locale.ENGLISH, Locale.ITALIAN }) {
      assertTrue(EditController.endDialogTitle(locale).length() <= 12);
      for (String line : EditController.endDialogMessage(locale).split("\n"))
        assertTrue(line.length() <= 60, "too long: " + line);
    }
  }

  @Test public void cancelConfirmsOnlyWhenDirty() {
    assertTrue(EditController.cancelNeedsConfirm(true));
    assertFalse(EditController.cancelNeedsConfirm(false));
  }
  @Test public void quitAsksOnlyWhenDirty() {
    assertTrue(EditController.quitNeedsSave(true));
    assertFalse(EditController.quitNeedsSave(false), "a clean file closes without asking");
  }

  // ---- Ctrl+Q: the three-answer popup -------------------------------------

  @Test public void theQuitPopupOffersSaveDiscardAndCancel() {
    assertEquals("Quit", EditController.quitDialogTitle(Locale.ENGLISH));
    assertEquals("Save", EditController.quitSave(Locale.ENGLISH));
    assertEquals("Discard", EditController.quitDiscard(Locale.ENGLISH));
    assertEquals("Cancel", EditController.quitCancel(Locale.ENGLISH));
    // the Italian bundle translates the same three answers
    assertEquals("Esci", EditController.quitDialogTitle(Locale.ITALIAN));
    assertEquals("Salva", EditController.quitSave(Locale.ITALIAN));
    assertEquals("Scarta", EditController.quitDiscard(Locale.ITALIAN));
    assertEquals("Annulla", EditController.quitCancel(Locale.ITALIAN));
  }

  @Test public void theQuitPopupNamesTheFileOnTwoLines() {
    String msg = EditController.quitMessage("btpall1.cbl", Locale.ENGLISH);
    assertEquals("The file btpall1.cbl has been modified.\n"
        + "Do you want to save or discard it?", msg);
    assertEquals(2, msg.split("\n").length, "the message is on two lines");
  }

  @Test public void theQuitPopupIsTranslated() {
    assertEquals("Il file btpall1.cbl è stato modificato.\n"
        + "Vuoi salvarlo o scartarlo?",
        EditController.quitMessage("btpall1.cbl", Locale.ITALIAN));
  }

  @Test public void theQuitPopupFallsBackToTheUnnamedFile() {
    assertTrue(EditController.quitMessage(null, Locale.ENGLISH).contains("noname.txt"));
    assertTrue(EditController.quitMessage("  ", Locale.ENGLISH).contains("noname.txt"));
  }

  @Test public void salvaSavesAndExits() {
    assertEquals(EditController.QuitChoice.SAVE, EditController.quitChoice(0));
  }

  @Test public void scartaExitsWithoutSaving() {
    assertEquals(EditController.QuitChoice.DISCARD, EditController.quitChoice(1));
  }

  @Test public void annullaStaysInTheEditor() {
    assertEquals(EditController.QuitChoice.CANCEL, EditController.quitChoice(2));
  }

  @Test public void aClosedPopupBehavesLikeAnnulla() {
    assertEquals(EditController.QuitChoice.CANCEL, EditController.quitChoice(-1),
        "Esc / the X button must not lose the changes");
  }
}
