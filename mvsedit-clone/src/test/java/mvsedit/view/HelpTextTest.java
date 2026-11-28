package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

public class HelpTextTest {
  private static final Locale EN = Locale.ENGLISH;
  private static final Locale IT = Locale.ITALIAN;

  @Test public void bodyMentionsTheMainKeys() {
    String b = HelpText.body(EN);
    assertTrue(b.contains("F1"));
    assertTrue(b.contains("F12"));
    assertTrue(b.contains("Retrieve"));
    assertTrue(b.contains("Ctrl+Z"));
    assertTrue(b.contains("Ctrl+Shift+Z"));
    assertTrue(b.contains("Ctrl+C"));
    assertTrue(b.contains("Ctrl+T"));
    assertTrue(b.contains("Ctrl+W"));
    assertTrue(b.contains("F9"));
    assertTrue(b.contains("Esc"));
  }

  /** The keyboard page explains the tab bar and the modified name. */
  @Test public void bodyExplainsTabsAndModifiedFiles() {
    String b = HelpText.body(EN);
    assertTrue(b.contains("tab"), b);
    assertTrue(b.contains("red"), b);
    assertTrue(b.contains("undo"), b);
    assertTrue(b.contains("ISPF/PDF Editor"), b);
  }

  /** The keyboard page is keys only: line and primary commands have their own. */
  @Test public void bodyHasNoLineOrPrimaryCommandReference() {
    String b = HelpText.body(EN);
    for (String s : new String[] { "TREE", "NULLS", "HEX", "LRECL", "MODEL",
        "BOUNDS", "CHANGE string", "Prefix ", "prefix HX" })
      assertFalse(b.contains(s), s);
    assertTrue(b.contains("own Help entries")); // it points to the other pages
  }

  @Test public void prefixHelpMentionsTheLineCommands() {
    String b = HelpText.prefixBody(EN);
    for (String s : new String[] { "I[n]", "D[n]", "CC..CC", "MM..MM",
        "TE[n]", "TF[n]", "TS[n]", "COLS", "BNDS", "TABS", "MASK", ".label",
        "HX / HXX" })
      assertTrue(b.contains(s), s);
    assertFalse(HelpText.prefixTitle(EN).isEmpty());
  }

  @Test public void primaryHelpMentionsTheCommandLineCommands() {
    String b = HelpText.primaryBody(EN);
    for (String s : new String[] { "FIND", "CHANGE", "RESET", "LOCATE",
        "BOUNDS", "LRECL", "MODEL", "TABS", "NULLS", "CUT", "TREE" })
      assertTrue(b.contains(s), s);
    assertFalse(HelpText.primaryTitle(EN).isEmpty());
  }

  /** The commands outside ISPF (or with a different meaning) are called out. */
  @Test public void primaryHelpFlagsTheCloneExtensions() {
    String b = HelpText.primaryBody(EN);
    assertTrue(b.contains("CLONE EXTENSIONS AND DIFFERENCES FROM ISPF"));
    assertTrue(b.contains("TREE"));
    assertTrue(b.contains("JTREE"));
    assertTrue(b.contains("LRECL"));
    assertTrue(b.contains("MODEL"));
    assertTrue(b.contains("HEX RW|RO"));
    assertTrue(b.contains("NULLS ON|OFF"));
    assertTrue(b.contains("not an ISPF command"));
    assertTrue(b.contains("ISPF keeps it in the profile"));
    assertTrue(b.contains("ISPF hex rows are always editable"));
    assertTrue(b.contains("ISPF NULLS is about nulls"));
  }

  // ---- localization (the popups follow the bundle, like the other dialogs) --

  @Test public void theTitlesAreLocalized() {
    assertEquals("ISPF/PDF Editor - keys", HelpText.title(EN));
    assertEquals("Editor ISPF/PDF - tasti", HelpText.title(IT));
    assertEquals("ISPF/PDF Editor - line commands (prefix)", HelpText.prefixTitle(EN));
    assertEquals("Editor ISPF/PDF - comandi di riga (prefisso)", HelpText.prefixTitle(IT));
    assertEquals("ISPF/PDF Editor - primary commands", HelpText.primaryTitle(EN));
    assertEquals("Editor ISPF/PDF - comandi primari", HelpText.primaryTitle(IT));
  }

  @Test public void everyPageIsTranslated() {
    String[] en = { HelpText.body(EN), HelpText.prefixBody(EN), HelpText.primaryBody(EN) };
    String[] it = { HelpText.body(IT), HelpText.prefixBody(IT), HelpText.primaryBody(IT) };
    for (int i = 0; i < en.length; i++) assertNotEquals(en[i], it[i], "pagina " + i);
    assertTrue(it[0].contains("Esc sblocca la tastiera"));
    assertTrue(it[1].contains("prefisso di sei celle"));
    assertTrue(it[2].contains("ESTENSIONI DEL CLONE E DIFFERENZE DA ISPF"));
    // the commands keep their names
    assertTrue(it[2].contains("FIND string"));
    assertTrue(it[2].contains("HEX RW|RO"));
  }

  /** The help pane is a monospace block: no line may be wider than the panel. */
  @Test public void theLinesStayInsideThePanel() {
    for (Locale locale : new Locale[] { EN, IT })
      for (String body : new String[] {
          HelpText.body(locale), HelpText.prefixBody(locale), HelpText.primaryBody(locale) })
        for (String line : body.split("\n", -1))
          assertTrue(line.length() <= 76,
              "riga troppo larga (" + line.length() + "): [" + line + "]");
  }
}
