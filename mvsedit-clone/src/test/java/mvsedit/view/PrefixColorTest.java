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

  @Test public void lockedNumbersAreOrange() {
    assertEquals(new java.awt.Color(0xF2, 0x85, 0x00), ColorTheme3270.NUM_LOCKED);
    assertEquals(ColorTheme3270.NUM_LOCKED,
        EditPanel.prefixColor("000001", false, Language.NONE, false, true));
    assertEquals(ColorTheme3270.NUM_LOCKED,
        EditPanel.prefixColor("000001", false, Language.COBOL, false, true));
    // VIEW resta blu anche se il flag lock fosse impostato per errore
    assertEquals(ColorTheme3270.NUM_BLUE,
        EditPanel.prefixColor("000001", false, Language.NONE, true, true));
    // una cella di prefisso editata resta bianca
    assertEquals(ColorTheme3270.HEADER_WHITE,
        EditPanel.prefixColor("C", true, Language.NONE, false, true));
    // la firma a 4 argomenti non conosce il lock: resta verde
    assertEquals(ColorTheme3270.NUM_GREEN,
        EditPanel.prefixColor("000001", false, Language.NONE, false));
  }

  @Test public void hexNibbleColorReflectsModeViewAndLock() {
    assertEquals(ColorTheme3270.NUM_BLUE, EditPanel.hexColor(false, false, false), "HEX RO");
    assertEquals(ColorTheme3270.NUM_BLUE, EditPanel.hexColor(false, false, true), "HEX RO in LOCK");
    assertEquals(ColorTheme3270.NUM_BLUE, EditPanel.hexColor(false, true, false), "HEX RO in VIEW");
    assertEquals(ColorTheme3270.NUM_GREEN, EditPanel.hexColor(true, false, false), "HEX RW");
    assertEquals(ColorTheme3270.NUM_LOCKED, EditPanel.hexColor(true, false, true), "HEX RW in LOCK");
    assertEquals(ColorTheme3270.NUM_BLUE, EditPanel.hexColor(true, true, false), "VIEW");
    assertEquals(ColorTheme3270.NUM_BLUE, EditPanel.hexColor(true, true, true), "VIEW vince su LOCK");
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
