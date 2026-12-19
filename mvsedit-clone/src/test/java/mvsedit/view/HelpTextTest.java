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

  /** The SORT syntax keeps its continuation lines aligned under SORT. */
  @Test public void sortSyntaxKeepsTheParametersAligned() {
    for (Locale locale : new Locale[] { EN, IT }) {
      String b = HelpText.extensionsBody(locale);
      assertTrue(b.contains("\nSORT [INCLUDE(cond)|OMIT(cond)]¹\n"
          + "     [INREC(item,...)]¹\n"
          + "     [UNIQUE[FIRST|LAST]|FIRSTDUP|LASTDUP|ALLDUPS|NODUPS]¹\n"
          + "     [OUTREC(item,...)]¹\n"
          + "     [.ZFIRST|labela  .ZLAST|labelb] [X|NX]²\n"
          + "     [A|D] start [end] ...\n"), locale.toString());
      assertTrue(b.contains("\ncond := start,length,op,'text' [AND|OR ...]"), locale.toString());
      assertTrue(b.contains("\nitem := start,length | SEQNUM,width\n"), locale.toString());
      // A blank line separates every command entry, including SORT.
      assertTrue(b.contains("\n\nSORT [INCLUDE(cond)|OMIT(cond)]¹"), locale.toString());
    }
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
        "BOUNDS", "TABS", "CUT", "PASTE", "HILITE" })
      assertTrue(b.contains(s), s);
    assertFalse(HelpText.primaryTitle(EN).isEmpty());
  }

  /** The page of the ISPF commands points to the extensions page. */
  @Test public void primaryHelpPointsToTheExtensionsPage() {
    String b = HelpText.primaryBody(EN);
    assertTrue(b.contains("Primary extensions"), b);
    for (String s : new String[] { "EDIT", "VIEW", "COMPARE", "COPY",
        "CREATE", "REPLACE" })
      assertTrue(b.contains(s), s);
    // the extensions stay on their own page
    assertFalse(b.contains("CLONE EXTENSIONS"), b);
    assertFalse(b.contains("TREE"), b);
    assertFalse(b.contains("REDO:"), b);
  }

  /** The commands outside ISPF (or with a different meaning) are called out. */
  @Test public void extensionsHelpFlagsTheCloneExtensions() {
    String b = HelpText.extensionsBody(EN);
    assertTrue(b.contains("CLONE EXTENSIONS AND DIFFERENCES FROM ISPF"));
    for (String s : new String[] { "TREE", "JTREE", "STRUCT", "TRIM", "START",
        "REDO", "LRECL", "MODEL", "NULLS ON|OFF", "HEX RW|RO",
        "not an ISPF command" })
      assertTrue(b.contains(s), s);
    assertTrue(b.contains("ISPF keeps it in the profile"));
    assertTrue(b.contains("ISPF hex rows are always editable"));
    assertTrue(b.contains("ISPF NULLS is about nulls"));
    assertTrue(b.contains("ISPF has no redo"));
    assertFalse(HelpText.extensionsTitle(EN).isEmpty());
  }

  /** The About page: purpose, version from the jar and the credits. */
  @Test public void aboutMentionsPurposeVersionAndCredits() {
    String en = HelpText.aboutBody(EN, "1.2.3");
    assertTrue(en.contains("ISPF/PDF"), en);
    assertTrue(en.contains("PC"), en);
    assertTrue(en.contains("version 1.2.3"), en);
    assertTrue(en.contains("DeepSeek V4.1 Flash"), en);
    assertTrue(en.contains("opencode"), en);
    assertTrue(en.contains("Sources and complete documentation:"), en);
    assertTrue(en.contains("https://github.com/epi155/mvsedit"), en);
    String it = HelpText.aboutBody(IT, "1.2.3");
    assertTrue(it.contains("versione 1.2.3"), it);
    assertTrue(it.contains("DeepSeek V4.1 Flash"), it);
    assertTrue(it.contains("opencode"), it);
    assertTrue(it.contains("I sorgenti e la documentazione completa:"), it);
    assertTrue(it.contains("https://github.com/epi155/mvsedit"), it);
    // MessageFormat: the italian apostrophes must survive the doubling.
    assertTrue(it.contains("dell'editor"), it);
    assertTrue(it.contains("L'applicazione"), it);
    assertTrue(it.contains("l'harness"), it);
  }

  // ---- localization (the popups follow the bundle, like the other dialogs) --

  @Test public void theTitlesAreLocalized() {
    assertEquals("ISPF/PDF Editor - keys", HelpText.title(EN));
    assertEquals("Editor ISPF/PDF - tasti", HelpText.title(IT));
    assertEquals("ISPF/PDF Editor - line commands (prefix)", HelpText.prefixTitle(EN));
    assertEquals("Editor ISPF/PDF - comandi di riga (prefisso)", HelpText.prefixTitle(IT));
    assertEquals("ISPF/PDF Editor - primary commands", HelpText.primaryTitle(EN));
    assertEquals("Editor ISPF/PDF - comandi primari", HelpText.primaryTitle(IT));
    assertEquals("ISPF/PDF Editor - primary extensions", HelpText.extensionsTitle(EN));
    assertEquals("Editor ISPF/PDF - estensioni dei primari", HelpText.extensionsTitle(IT));
    assertEquals("ISPF/PDF Editor - about", HelpText.aboutTitle(EN));
    assertEquals("Editor ISPF/PDF - informazioni", HelpText.aboutTitle(IT));
  }

  @Test public void everyPageIsTranslated() {
    String[] en = { HelpText.body(EN), HelpText.prefixBody(EN), HelpText.primaryBody(EN),
        HelpText.extensionsBody(EN), HelpText.aboutBody(EN, "1.2.3") };
    String[] it = { HelpText.body(IT), HelpText.prefixBody(IT), HelpText.primaryBody(IT),
        HelpText.extensionsBody(IT), HelpText.aboutBody(IT, "1.2.3") };
    for (int i = 0; i < en.length; i++) assertNotEquals(en[i], it[i], "pagina " + i);
    assertTrue(it[0].contains("Esc sblocca la tastiera"));
    assertTrue(it[1].contains("prefisso di sei celle"));
    assertTrue(it[2].contains("comandi ISPF"));
    assertTrue(it[3].contains("ESTENSIONI DEL CLONE E DIFFERENZE DA ISPF"));
    assertTrue(it[4].contains("modello AI"));
    // the commands keep their names
    assertTrue(it[2].contains("FIND string"));
    assertTrue(it[3].contains("HEX RW|RO"));
  }

  /** The help pane is a monospace block: no line may be wider than the panel. */
  @Test public void theLinesStayInsideThePanel() {
    for (Locale locale : new Locale[] { EN, IT })
      for (String body : new String[] {
          HelpText.body(locale), HelpText.prefixBody(locale), HelpText.primaryBody(locale),
          HelpText.extensionsBody(locale), HelpText.aboutBody(locale, "1.0.0-B3-SNAPSHOT") })
        for (String line : body.split("\n", -1))
          assertTrue(line.length() <= 76,
              "riga troppo larga (" + line.length() + "): [" + line + "]");
  }
}
