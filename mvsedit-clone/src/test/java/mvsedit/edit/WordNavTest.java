package mvsedit.edit;

import mvsedit.highlight.Language;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Ctrl+Home/Ctrl+End (inizio/fine riga) e Ctrl+Left/Ctrl+Right (parola
 * precedente/successiva) sulla riga di testo: colonne del file 0-based, con la
 * stessa idea di "parola" del doppio click.
 */
public class WordNavTest {
  private static final Language OFF = Language.NONE;

  @Test public void beginOfLineIsTheFirstNonBlank() {
    assertEquals(2, WordNav.beginOfLine("  abc"));
    assertEquals(0, WordNav.beginOfLine("abc"));
    assertEquals(1, WordNav.beginOfLine("\tabc"));
    assertEquals(0, WordNav.beginOfLine("     "), "riga di soli blank: primo carattere");
    assertEquals(0, WordNav.beginOfLine(""));
    assertEquals(0, WordNav.beginOfLine(null));
  }

  @Test public void endOfLineIsTheLastNonBlank() {
    assertEquals(2, WordNav.endOfLine("abc   "));
    assertEquals(2, WordNav.endOfLine("abc"));
    assertEquals(2, WordNav.endOfLine("   "), "riga di soli blank: ultimo carattere");
    assertEquals(0, WordNav.endOfLine(""));
    assertEquals(0, WordNav.endOfLine(null));
  }

  @Test public void afterLastCharIsTheTextLength() {
    assertEquals(6, WordNav.afterLastChar("abc   "), "Ctrl+End va dopo l'ultimo carattere");
    assertEquals(3, WordNav.afterLastChar("abc"));
    assertEquals(3, WordNav.afterLastChar("   "));
    assertEquals(0, WordNav.afterLastChar(""));
    assertEquals(0, WordNav.afterLastChar(null));
  }

  @Test public void beginNextWordSkipsTheCurrentWordAndTheBlanks() {
    String line = "abc def";
    assertEquals(4, WordNav.beginNextWord(line, 0, OFF)); // inizio della prima parola
    assertEquals(4, WordNav.beginNextWord(line, 1, OFF)); // a meta' della parola
    assertEquals(4, WordNav.beginNextWord(line, 3, OFF)); // sul blank
    assertEquals(7, WordNav.beginNextWord(line, 4, OFF), "nessuna parola dopo: fine del testo");
    assertEquals(7, WordNav.beginNextWord(line, 7, OFF), "gia' oltre la fine");
  }

  @Test public void beginNextWordOnBlankAndEmptyLines() {
    assertEquals(3, WordNav.beginNextWord("   ", 0, OFF));
    assertEquals(0, WordNav.beginNextWord("", 0, OFF));
    assertEquals(0, WordNav.beginNextWord(null, 0, OFF));
  }

  @Test public void beginPrevWordInsideAWordGoesToItsStart() {
    String line = "abc def";
    assertEquals(0, WordNav.beginPrevWord(line, 2, OFF), "dentro la prima parola");
    assertEquals(4, WordNav.beginPrevWord(line, 5, OFF), "dentro la seconda: inizio della corrente");
    assertEquals(4, WordNav.beginPrevWord(line, 6, OFF));
  }

  @Test public void beginPrevWordAtAWordStartOrOutsideGoesToThePreviousWord() {
    String line = "abc def";
    assertEquals(0, WordNav.beginPrevWord(line, 4, OFF), "inizio della seconda: parola precedente");
    assertEquals(0, WordNav.beginPrevWord(line, 3, OFF), "sul blank: parola precedente");
    assertEquals(4, WordNav.beginPrevWord(line, 7, OFF), "oltre la fine: ultima parola");
    assertEquals(0, WordNav.beginPrevWord(line, 0, OFF), "nessuna parola precedente: inizio riga");
    assertEquals(0, WordNav.beginPrevWord("   ", 2, OFF));
  }

  @Test public void languageOffSplitsOnPunctuation() {
    String line = "MOVE X-1 TO Y.";
    assertEquals(5, WordNav.beginNextWord(line, 0, OFF)); // X-1 sono due parole con Off
    assertEquals(7, WordNav.beginNextWord(line, 5, OFF));
    assertEquals(9, WordNav.beginNextWord(line, 7, OFF));
    assertEquals(12, WordNav.beginNextWord(line, 9, OFF));
  }

  @Test public void cobolHyphenKeepsTheNameInOneWord() {
    String line = "MOVE W-DT-OGGI-MM TO X.";
    assertEquals(5, WordNav.beginNextWord(line, 0, Language.COBOL));
    assertEquals(18, WordNav.beginNextWord(line, 5, Language.COBOL));
    assertEquals(18, WordNav.beginNextWord(line, 10, Language.COBOL), "dentro il nome: lo salta tutto");
    assertEquals(21, WordNav.beginNextWord(line, 18, Language.COBOL));
    assertEquals(line.length(), WordNav.beginNextWord(line, 21, Language.COBOL));
    assertEquals(5, WordNav.beginPrevWord(line, 18, Language.COBOL));
    assertEquals(18, WordNav.beginPrevWord(line, 19, Language.COBOL), "dentro TO");
    assertEquals(5, WordNav.beginPrevWord(line, 10, Language.COBOL), "dentro il nome: inizio del nome");
    assertEquals(0, WordNav.beginPrevWord(line, 5, Language.COBOL));
    assertEquals(21, WordNav.beginPrevWord(line, line.length(), Language.COBOL));
    assertEquals(21, WordNav.beginPrevWord(line, 22, Language.COBOL), "sul punto finale");
  }

  @Test public void aPunctuationOnlyRunIsNotAWord() {
    // in COBOL il '-' e' carattere di parola, ma "---" da solo non e' una parola
    String line = "A --- B";
    assertEquals(6, WordNav.beginNextWord(line, 0, Language.COBOL));
    assertEquals(0, WordNav.beginPrevWord(line, 6, Language.COBOL));
    assertEquals(0, WordNav.beginPrevWord(line, 4, Language.COBOL), "dentro il trattino: si torna indietro");
    // in JCL il '.' e' carattere di parola: il dataset resta intero
    String jcl = "//MY.PDS.NAME EXEC";
    assertEquals(2, WordNav.beginPrevWord(jcl, 13, Language.JCL));
    assertEquals(2, WordNav.beginNextWord(jcl, 0, Language.JCL));
    assertEquals(14, WordNav.beginNextWord(jcl, 2, Language.JCL));
  }

  @Test public void aWordCanStartPastTheEndOfTheLine() {
    // nessuna parola dopo: il cursore va sulla cella dopo l'ultimo carattere
    assertEquals(3, WordNav.beginNextWord("abc", 0, OFF));
    assertEquals(3, WordNav.beginNextWord("abc", 3, OFF));
    // chi e' gia' oltre la fine non torna indietro con "parola successiva"
    assertEquals(5, WordNav.beginNextWord("abc", 5, OFF));
    assertEquals(0, WordNav.beginPrevWord("abc", 5, OFF), "parola precedente: si torna all'ultima parola");
  }
}
