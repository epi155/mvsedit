package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The menu bar: the empty "Menu" and "Utilities" entries are gone. */
public class MenuBarTest {
  private List<String> names() {
    return Arrays.asList(EditFrame.menuBarNames());
  }

  @Test public void theEmptyMenuEntryIsGone() {
    assertFalse(names().contains("Menu"), "the empty Menu entry was removed");
  }

  @Test public void theEmptyUtilitiesEntryIsGoneToo() {
    // una voce senza comandi allargava la barra: su 40 colonne era la barra,
    // non la griglia, a decidere la larghezza della finestra
    assertFalse(names().contains("Utilities"));
  }

  @Test public void theBarHasExactlyTheFiveEntries() {
    assertEquals(Arrays.asList("File", "Edit", "Settings", "Language", "Help"),
        names());
  }

  @Test public void theUsualEntriesAreThere() {
    List<String> n = names();
    for (String s : new String[] { "File", "Edit", "Settings", "Language", "Help" })
      assertTrue(n.contains(s), s);
  }

  /** Screen e Fonts non sono piu' nella barra: vivono dentro Settings. */
  @Test public void screenAndFontsAreNoLongerInTheBar() {
    assertFalse(names().contains("Screen"));
    assertFalse(names().contains("Fonts"));
  }

  /** The Help menu keeps F1 for the keys and adds the command references and About. */
  @Test public void theHelpMenuHasKeysTheCommandReferencesAndAbout() {
    assertArrayEquals(new String[] { "Keys (F1)", "Line commands", "Primary commands",
        "Primary extensions", "About" }, EditFrame.helpItemNames());
  }

  @Test public void theSettingsEntriesKeepTheirOrder() {
    assertArrayEquals(new String[] { "Keyboard", "Screen", "Fonts", "Antialias",
        "Selection", "Charset Hex", "Charset File" }, EditFrame.settingsItemNames());
  }

  @Test public void altSOpensSettingsAndItsEntriesHaveLetters() {
    assertEquals('S', EditFrame.menuBarMnemonic("Settings"));
    char[] m = EditFrame.settingsItemMnemonics();
    String[] n = EditFrame.settingsItemNames();
    assertEquals(n.length, m.length, "one mnemonic slot per entry");
    assertArrayEquals(new char[] { 'K', 'S', 'O', 'A', 'L', 'H', 'F' }, m);
    java.util.Set<Character> seen = new java.util.HashSet<>();
    for (char c : m) assertTrue(seen.add(c), "duplicate mnemonic '" + c + "'");
  }

  /** Il menu Screen: i quattro modelli 3270, piu' la misura CxR forzata se non
   *  e' uno di quelli (cosi' la spunta dice sempre cosa e' a schermo). */
  @Test public void theScreenMenuShowsTheForcedGeometry() {
    assertEquals(Arrays.asList("80x24", "80x32", "80x43", "132x27"),
        labels(EditFrame.screenItems(ScreenGeometry.MODEL_80x24)));
    assertEquals(Arrays.asList("80x24", "80x32", "80x43", "132x27", "100x40"),
        labels(EditFrame.screenItems(ScreenGeometry.of(100, 40))));
    assertEquals(Arrays.asList("80x24", "80x32", "80x43", "132x27", "40x12"),
        labels(EditFrame.screenItems(ScreenGeometry.of(40, 12))));
    // una misura uguale a un modello non si duplica
    assertEquals(4, EditFrame.screenItems(ScreenGeometry.of(132, 27)).size());
  }

  private static java.util.List<String> labels(java.util.List<ScreenGeometry> gs) {
    java.util.List<String> out = new java.util.ArrayList<>();
    for (ScreenGeometry g : gs) out.add(g.label());
    return out;
  }
}
