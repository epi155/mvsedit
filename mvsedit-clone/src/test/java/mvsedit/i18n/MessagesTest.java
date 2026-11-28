package mvsedit.i18n;

import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.ResourceBundle;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The popup bundles: English base, Italian translation, same keys. */
public class MessagesTest {
  @Test public void bothBundlesHaveTheSameKeys() {
    ResourceBundle en = Messages.bundle(Locale.ENGLISH);
    ResourceBundle it = Messages.bundle(Locale.ITALIAN);
    assertEquals(new TreeSet<>(en.keySet()), new TreeSet<>(it.keySet()));
  }

  @Test public void englishIsTheBaseBundle() {
    assertEquals("Cancel", Messages.get("dialog.cancel.title", Locale.ENGLISH));
    assertEquals("Save", Messages.get("dialog.quit.save", Locale.ENGLISH));
    assertEquals("Discard", Messages.get("dialog.quit.discard", Locale.ENGLISH));
    assertEquals("OK", Messages.get("dialog.button.ok", Locale.ENGLISH));
    assertEquals("Maximum characters per line", Messages.get("lrecl.prompt", Locale.ENGLISH));
  }

  @Test public void italianIsTheTranslation() {
    assertEquals("Annulla", Messages.get("dialog.cancel.title", Locale.ITALIAN));
    assertEquals("Salva", Messages.get("dialog.quit.save", Locale.ITALIAN));
    assertEquals("Scarta", Messages.get("dialog.quit.discard", Locale.ITALIAN));
    assertEquals("Annulla", Messages.get("dialog.button.cancel", Locale.ITALIAN));
    assertEquals("Caratteri massimi per riga", Messages.get("lrecl.prompt", Locale.ITALIAN));
  }

  @Test public void aRegionalItalianLocaleUsesTheItalianBundle() {
    assertEquals("Esci", Messages.get("dialog.quit.title", Locale.ITALY));
    assertEquals("Aggiungi", Messages.get("charset.select.add", Locale.ITALY));
  }

  @Test public void parametersAreFormatted() {
    assertEquals("The file btpall1.cbl has been modified.\n"
            + "Do you want to save or discard it?",
        Messages.format("dialog.quit.message", Locale.ENGLISH, "btpall1.cbl"));
    assertEquals("Il file btpall1.cbl è stato modificato.\n"
            + "Vuoi salvarlo o scartarlo?",
        Messages.format("dialog.quit.message", Locale.ITALIAN, "btpall1.cbl"));
  }

  @Test public void aMissingKeyFallsBackToTheKey() {
    assertEquals("missing.key", Messages.get("missing.key", Locale.ENGLISH));
  }
}
