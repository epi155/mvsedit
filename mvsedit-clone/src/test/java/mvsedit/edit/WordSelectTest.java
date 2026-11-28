package mvsedit.edit;

import mvsedit.highlight.Language;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The word under a double click: with the language Off the plain {@code \w},
 * otherwise the punctuation the language allows inside a name.
 */
public class WordSelectTest {
  private static int[] w(String text, int col, Language lang) {
    return WordSelect.wordAt(text, col, lang);
  }

  private static String word(String text, int col, Language lang) {
    int[] w = w(text, col, lang);
    return w == null ? null : text.substring(w[0], w[1]);
  }

  @Test public void languageOffUsesRegexW() {
    int[] w = w("foo_bar9 x", 5, Language.NONE);
    assertNotNull(w);
    assertEquals(0, w[0]);
    assertEquals(8, w[1]);
    assertNull(w("a b", 1, Language.NONE), "the blank is not a word");
    assertNull(w("", 0, Language.NONE), "empty line");
    assertNull(w("abc", 3, Language.NONE), "past the end of the line");
  }

  @Test public void regexWIsAscii() {
    // \w without UNICODE_CHARACTER_CLASS does not match the accented letter
    assertEquals("caf", word("café", 1, Language.NONE));
    assertNull(w("café", 3, Language.NONE));
  }

  @Test public void cobolHyphenBelongsToTheName() {
    String line = "MOVE W-DT-OGGI-MM TO X.";
    assertEquals("W-DT-OGGI-MM", word(line, 8, Language.COBOL));
    assertEquals("W-DT-OGGI-MM", word(line, 5, Language.COBOL));
    assertEquals("W-DT-OGGI-MM", word(line, 16, Language.COBOL));
    assertNull(w(line, 17, Language.COBOL), "blank after the name");
    assertEquals(5, w(line, 8, Language.COBOL)[0]);
    assertEquals(17, w(line, 8, Language.COBOL)[1]);
    // the hyphen alone is not a word either
    assertNull(w("-", 0, Language.COBOL));
  }

  @Test public void otherLanguagesUseTheirOwnPunctuation() {
    assertEquals("my-tag", word("my-tag other", 2, Language.XML));
    assertEquals("ns:tag", word("ns:tag", 1, Language.XML));
    assertEquals("font-size", word("font-size: 12px;", 3, Language.CSS));
    assertEquals("my-key", word("my-key=1", 2, Language.PROPERTIES));
    assertEquals("MY.PDS.NAME", word("//DD1 DD DSN=MY.PDS.NAME,DISP=SHR", 15, Language.JCL));
    assertEquals("STEP-01", word("//STEP-01 EXEC PGM=IEFBR14", 4, Language.JCL));
    assertEquals("a$b", word("a$b c", 1, Language.JAVA));
    assertEquals("points$", word("int points$ = 1;", 6, Language.C));
    assertEquals("#TEMP", word("SELECT * FROM #TEMP", 15, Language.SQL));
    assertEquals("A.B", word("A.B = 1", 0, Language.REXX));
    // LaTeX: il comando intero, la chiave con i due punti, il nome con il trattino
    assertEquals("\\section", word("\\section{Intro}", 3, Language.LATEX));
    assertEquals("fig:intro", word("\\ref{fig:intro}", 7, Language.LATEX));
    assertEquals("eq-1", word("\\eqref{eq-1}", 8, Language.LATEX));
  }

  @Test public void languagesWithoutExtrasArePlainW() {
    assertEquals("HOME", word("echo $HOME", 6, Language.BASH));
    assertEquals("hello_world", word("hello_world", 3, Language.BATCH));
    assertEquals("x", word("x(y)", 0, Language.JSON));
    assertEquals("abc", word("abc,def", 1, Language.AUTO), "Auto behaves like Off");
  }

  @Test public void extrasTable() {
    assertEquals("", WordSelect.extras(Language.NONE));
    assertEquals("", WordSelect.extras(null));
    assertTrue(WordSelect.extras(Language.COBOL).contains("-"));
    assertTrue(WordSelect.extras(Language.JCL).contains("."));
    assertTrue(WordSelect.extras(Language.JAVA).contains("$"));
    assertTrue(WordSelect.extras(Language.XML).contains(":"));
  }

  @Test public void wordCharactersAreLanguageSpecific() {
    assertTrue(WordSelect.isWordChar('-', Language.COBOL));
    assertFalse(WordSelect.isWordChar('-', Language.NONE));
    assertTrue(WordSelect.isWordChar('_', Language.NONE));
    assertTrue(WordSelect.isWordChar('7', Language.NONE));
    assertFalse(WordSelect.isWordChar(' ', Language.COBOL));
    assertFalse(WordSelect.isWordChar('(', Language.C));
  }
}
