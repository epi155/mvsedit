package mvsedit.control;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/** Il popup View/Edit/Annulla dei file troppo grandi: testi localizzati. */
public class OpenPromptTest {

  @Test public void cancelIsLocalized() {
    assertEquals("Cancel", mvsedit.i18n.Messages.get("open.disk.cancel", Locale.ENGLISH));
    assertEquals("Annulla", mvsedit.i18n.Messages.get("open.disk.cancel", Locale.ITALIAN));
  }

  @Test public void viewAndEditStayEnglishInEveryLocale() {
    assertEquals("View", mvsedit.i18n.Messages.get("open.disk.view", Locale.ENGLISH));
    assertEquals("View", mvsedit.i18n.Messages.get("open.disk.view", Locale.ITALIAN));
    assertEquals("Edit", mvsedit.i18n.Messages.get("open.disk.edit", Locale.ENGLISH));
    assertEquals("Edit", mvsedit.i18n.Messages.get("open.disk.edit", Locale.ITALIAN));
  }

  @Test public void titleAndMessageAreTranslated() {
    assertFalse(mvsedit.i18n.Messages.get("open.disk.title", Locale.ITALIAN)
        .equals(mvsedit.i18n.Messages.get("open.disk.title", Locale.ENGLISH)));
    assertNotEquals(
        mvsedit.i18n.Messages.get("open.disk.message", Locale.ENGLISH),
        mvsedit.i18n.Messages.get("open.disk.message", Locale.ITALIAN));
  }

  @Test public void theCancelKeyExists() {
    // la chiave deve stare in entrambi i bundle (MessagesTest controlla gia'
    // l'insieme delle chiavi; qui si verifica che il testo non sia vuoto)
    assertFalse(mvsedit.i18n.Messages.get("open.disk.cancel", Locale.ENGLISH).isEmpty());
    assertFalse(mvsedit.i18n.Messages.get("open.disk.cancel", Locale.ITALIAN).isEmpty());
  }
}
