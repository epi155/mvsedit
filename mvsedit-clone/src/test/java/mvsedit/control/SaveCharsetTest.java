package mvsedit.control;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Charset File per tab: il salvataggio testo usa il charset del tab attivo
 * (mai la preferenza globale) e un nome rotto non blocca il salvataggio.
 */
public class SaveCharsetTest {
  @Test public void aValidNameIsUsedAsIs() {
    assertEquals(StandardCharsets.ISO_8859_1, EditController.saveCharset("ISO-8859-1"));
    assertEquals(StandardCharsets.UTF_8, EditController.saveCharset("UTF-8"));
    assertEquals(java.nio.charset.Charset.forName("windows-1252"),
        EditController.saveCharset("windows-1252"));
  }

  @Test public void missingOrEmptyFallsBackToUtf8() {
    assertEquals(StandardCharsets.UTF_8, EditController.saveCharset(null));
    assertEquals(StandardCharsets.UTF_8, EditController.saveCharset(""));
  }

  @Test public void anUnknownOrIllegalNameFallsBackToUtf8() {
    assertEquals(StandardCharsets.UTF_8, EditController.saveCharset("no-such-charset"));
    assertEquals(StandardCharsets.UTF_8, EditController.saveCharset("\u0000"));
  }

  @Test public void charsetForNameKeepsTheExplicitFallback() {
    assertEquals(StandardCharsets.ISO_8859_1,
        EditController.charsetForName("bogus", StandardCharsets.ISO_8859_1));
    assertEquals(StandardCharsets.UTF_8,
        EditController.charsetForName("UTF-8", StandardCharsets.ISO_8859_1));
  }
}
