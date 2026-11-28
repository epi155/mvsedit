package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Titolo della finestra: nome del tab attivo, trattino lungo, nome dell'app. */
class WindowTitleTest {
  @Test
  void titleUsesTheDatasetNameAndTheEmDash() {
    assertEquals("AWIXMP.cbl \u2014 ISPF/PDF Editor",
        WindowTitle.of("AWIXMP.cbl"));
  }

  @Test
  void missingNameFallsBackToNoname() {
    String expected = "noname \u2014 ISPF/PDF Editor";
    assertEquals(expected, WindowTitle.of(null));
    assertEquals(expected, WindowTitle.of(""));
    assertEquals(expected, WindowTitle.of("   "));
    assertEquals(expected, WindowTitle.of("UNNAMED"));
  }

  @Test
  void longNamesAreNotTruncatedInTheTitle() {
    String name = "a-very-long-dataset-name-with-many-characters.cbl";
    assertEquals(name + " \u2014 ISPF/PDF Editor", WindowTitle.of(name));
  }

  @Test
  void separatorIsTheUnicodeEmDash() {
    assertEquals(' ', WindowTitle.SEPARATOR.charAt(0));
    assertEquals('\u2014', WindowTitle.SEPARATOR.charAt(1));
    assertEquals(' ', WindowTitle.SEPARATOR.charAt(2));
  }
}
