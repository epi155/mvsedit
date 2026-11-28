package mvsedit.view;

import mvsedit.highlight.Language;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Il colore dei numeri di riga: verde in EDIT, blu in VIEW, bianco se editati. */
public class PrefixColorTest {
  @Test public void editNumbersAreGreen() {
    assertEquals(ColorTheme3270.NUM_GREEN, EditPanel.prefixColor("000001", false, Language.NONE, false));
    assertEquals(ColorTheme3270.NUM_GREEN, EditPanel.prefixColor("000001", false, Language.COBOL));
  }

  @Test public void viewNumbersAreBlue() {
    assertEquals(ColorTheme3270.NUM_BLUE, EditPanel.prefixColor("000001", false, Language.NONE, true));
    assertEquals(ColorTheme3270.NUM_BLUE, EditPanel.prefixColor("000001", false, Language.COBOL, true));
  }

  @Test public void anEditedPrefixCellIsWhiteInBothModes() {
    assertEquals(ColorTheme3270.HEADER_WHITE, EditPanel.prefixColor("C", true, Language.NONE, false));
    assertEquals(ColorTheme3270.HEADER_WHITE, EditPanel.prefixColor("C", true, Language.NONE, true));
  }

  @Test public void theOldSignatureStaysGreen() {
    assertEquals(ColorTheme3270.NUM_GREEN, EditPanel.prefixColor("000001", false, Language.NONE));
  }

  @Test public void pendingRowsAreYellowUntilConsolidated() {
    assertEquals(ColorTheme3270.STATUS_YELLOW, EditPanel.dataColor(true, false, "hello"));
    assertEquals(ColorTheme3270.STATUS_YELLOW, EditPanel.dataColor(true, true, "hello"));
    assertEquals(ColorTheme3270.EXCLUDED_DIM, EditPanel.dataColor(false, true, "hello"));
    assertEquals(ColorTheme3270.DATA, EditPanel.dataColor(false, false, "hello"));
    assertEquals(ColorTheme3270.KEYWORD_RED,
        EditPanel.dataColor(false, false, "PROGRAM-ID. X."));
  }
}
