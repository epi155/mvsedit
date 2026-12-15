package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Titolo della finestra: nome del tab attivo, trattino lungo, nome dell'app e
 *  geometria 3270 della finestra. */
class WindowTitleTest {
  private static final ScreenGeometry G80 = ScreenGeometry.MODEL_80x24;

  @Test
  void titleUsesTheDatasetNameTheEmDashAndTheGeometry() {
    assertEquals("AWIXMP.cbl \u2014 ISPF/PDF Editor 80x24",
        WindowTitle.of("AWIXMP.cbl", G80));
  }

  @Test
  void missingNameFallsBackToNoname() {
    String expected = "noname \u2014 ISPF/PDF Editor 80x24";
    assertEquals(expected, WindowTitle.of(null, G80));
    assertEquals(expected, WindowTitle.of("", G80));
    assertEquals(expected, WindowTitle.of("   ", G80));
    assertEquals(expected, WindowTitle.of("UNNAMED", G80));
  }

  @Test
  void longNamesAreNotTruncatedInTheTitle() {
    String name = "a-very-long-dataset-name-with-many-characters.cbl";
    assertEquals(name + " \u2014 ISPF/PDF Editor 80x24", WindowTitle.of(name, G80));
  }

  @Test
  void theGeometryFollowsTheScreenModel() {
    assertEquals("AWIXMP.cbl \u2014 ISPF/PDF Editor 132x27",
        WindowTitle.of("AWIXMP.cbl", ScreenGeometry.MODEL_132x27));
    assertEquals("AWIXMP.cbl \u2014 ISPF/PDF Editor 100x40",
        WindowTitle.of("AWIXMP.cbl", ScreenGeometry.of(100, 40)));
  }

  @Test
  void aMissingGeometryOmitsTheSize() {
    assertEquals("AWIXMP.cbl \u2014 ISPF/PDF Editor",
        WindowTitle.of("AWIXMP.cbl", null));
  }

  @Test
  void separatorIsTheUnicodeEmDash() {
    assertEquals(' ', WindowTitle.SEPARATOR.charAt(0));
    assertEquals('\u2014', WindowTitle.SEPARATOR.charAt(1));
    assertEquals(' ', WindowTitle.SEPARATOR.charAt(2));
    assertEquals(" ", WindowTitle.SIZE_SEPARATOR);
  }
}
