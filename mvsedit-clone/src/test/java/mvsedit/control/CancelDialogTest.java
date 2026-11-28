package mvsedit.control;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The CANCEL (Ctrl+W) confirmation popup: short title, two-line message. */
public class CancelDialogTest {
  @Test public void theTitleIsShort() {
    assertEquals("Cancel", EditController.cancelDialogTitle(Locale.ENGLISH));
    assertEquals("Annulla", EditController.cancelDialogTitle(Locale.ITALIAN));
  }

  @Test public void theMessageIsOnTwoLines() {
    String m = EditController.cancelDialogMessage(Locale.ENGLISH);
    String[] lines = m.split("\n");
    assertEquals(2, lines.length, "the message must be on two lines: " + m);
    assertEquals("The file has been modified.", lines[0]);
    assertEquals("Do you want to exit and lose the changes?", lines[1]);
  }

  @Test public void theMessageIsTranslated() {
    String m = EditController.cancelDialogMessage(Locale.ITALIAN);
    String[] lines = m.split("\n");
    assertEquals(2, lines.length, "the message must be on two lines: " + m);
    assertEquals("Il file è stato modificato.", lines[0]);
    assertEquals("Confermi l'uscita con perdita delle modifiche?", lines[1]);
  }

  @Test public void theMessageIsNotEllipsized() {
    // the old popup put the long text in the title: it was cut. The message is
    // now short enough for the body of the dialog, in both languages.
    assertTrue(EditController.cancelDialogTitle(Locale.ENGLISH).length() <= 12);
    assertTrue(EditController.cancelDialogTitle(Locale.ITALIAN).length() <= 12);
    for (Locale locale : new Locale[] { Locale.ENGLISH, Locale.ITALIAN })
      for (String line : EditController.cancelDialogMessage(locale).split("\n"))
        assertTrue(line.length() <= 60, "too long: " + line);
  }

  @Test public void theRefusalIsReportedInTheStatusLine() {
    // the CANCEL command and Ctrl+W share the popup; a refusal keeps the editor
    // open and says so (status bar: always English)
    assertEquals("Cancel cancelled", EditController.CANCEL_DECLINED_MESSAGE);
  }
}
