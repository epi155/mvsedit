package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Column window rules of FIND: BOUNDS vs left_col/right_col/start_col. */
public class FindMatcherTest {
  private FindSpec spec(String args) { return FindSpec.parse(PrimaryParser.parse("FIND " + args).args); }

  @Test public void boundsRequireTheWholeMatch() {
    FindSpec s = spec("abc");
    // BOUNDS 4..6 (1-based) = indexes 3..5: "abc" fits starting at 3 only
    assertEquals(3, FindMatcher.firstIn("yyyabcabc", s, 0, 4, 6));
    assertEquals(-1, FindMatcher.firstIn("yyyabcabc", s, 0, 4, 5));
  }

  @Test public void columnWindowRequiresTheWholeMatchInside() {
    // ABC runs over cols 3-5 on line 1: it fits inside 3-5, never inside 3-4
    assertEquals(-1, FindMatcher.firstIn("xxabc", spec("abc 3 4"), 0, 1, 72));
    assertEquals(2, FindMatcher.firstIn("xxabc", spec("abc 3 5"), 0, 1, 72));
    assertEquals(3, FindMatcher.firstIn("yyyabc", spec("abc 4 6"), 0, 1, 72));
    assertEquals(-1, FindMatcher.firstIn("yyyabc", spec("abc 4 5"), 0, 1, 72));
    // the window also respects BOUNDS
    assertEquals(-1, FindMatcher.firstIn("xxabc", spec("abc 3 5"), 0, 1, 2));
    assertEquals(-1, FindMatcher.firstIn("yyyabc", spec("abc 3 5"), 0, 1, 3));
  }

  @Test public void singleColumnIsExact() {
    FindSpec s = spec("abc 4");
    assertEquals(3, FindMatcher.firstIn("yyyabc", s, 0, 1, 72));
    assertEquals(-1, FindMatcher.firstIn("yyyabc", s, 0, 1, 5));   // the match runs past BOUNDS
    assertEquals(-1, FindMatcher.firstIn("xyabc", s, 0, 1, 72));   // starts at col 3
  }

  @Test public void backwardStopsAtToCol() {
    FindSpec s = spec("abc");
    assertEquals(4, FindMatcher.lastIn("abc abc", s, 72, 1, 72));
    assertEquals(0, FindMatcher.lastIn("abc abc", s, 3, 1, 72));
    assertEquals(-1, FindMatcher.lastIn("abc abc", s, -1, 1, 72)); // nothing before the cursor
    assertEquals(-1, FindMatcher.lastIn("zzz", s, 72, 1, 72));
  }

  @Test public void matchIsCaseInsensitiveUnlessAsked() {
    assertEquals(0, FindMatcher.firstIn("AbC", spec("abc"), 0, 1, 72));
    assertEquals(0, FindMatcher.firstIn("abc", spec("C'abc'"), 0, 1, 72));
    assertEquals(-1, FindMatcher.firstIn("AbC", spec("C'abc'"), 0, 1, 72));
    assertEquals(0, FindMatcher.firstIn("AB", spec("X'4142'"), 0, 1, 72)); // hex 4142 = "AB"
    assertEquals(-1, FindMatcher.firstIn("ab", spec("X'4142'"), 0, 1, 72));
  }

  @Test public void emptyNeedleNeverMatches() {
    assertEquals(-1, FindMatcher.firstIn("abc", spec("C''"), 0, 1, 72));
    assertEquals(-1, FindMatcher.lastIn("abc", spec("C''"), 72, 1, 72));
  }

  @Test public void pictureStrings() {
    // # digit, @ letter, = any, - non-digit
    FindSpec s = spec("P'##@@'");
    assertEquals(2, FindMatcher.firstIn("xy12ab", s, 0, 1, 72)); // "12ab" at index 2
    assertEquals(-1, FindMatcher.firstIn("xyab12", s, 0, 1, 72));
    assertEquals(4, FindMatcher.lengthAt("xy12ab", s, 2));
    FindSpec notBlank = spec("P'\u00AC\u00AC\u00AC'");
    assertEquals(0, FindMatcher.firstIn("abc ", notBlank, 0, 1, 72));
    FindSpec blank = spec("P'==='");
    assertEquals(0, FindMatcher.firstIn("a b", blank, 0, 1, 72));
    // the picture defines the match length; the window still applies
    assertEquals(-1, FindMatcher.firstIn("xy12ab", s, 0, 1, 5));
    assertEquals(2, FindMatcher.lastIn("xy12ab", s, 72, 1, 72));
  }

  @Test public void regularExpressions() {
    FindSpec s = spec("R'a+b'");
    assertEquals(2, FindMatcher.firstIn("xxaaab", s, 0, 1, 72)); // "aaab" at index 2
    assertEquals(4, FindMatcher.lengthAt("xxaaab", s, 2));
    assertEquals(3, FindMatcher.firstIn("xxaaab", s, 3, 1, 72)); // "aab" at index 3
    FindSpec alt = spec("R'cat|dog'");
    assertEquals(2, FindMatcher.firstIn("a dog!", alt, 0, 1, 72));
    assertEquals(3, FindMatcher.lengthAt("a dog!", alt, 2));
    // case-insensitive by default, exact with RC
    assertEquals(0, FindMatcher.firstIn("ABC", spec("R'abc'"), 0, 1, 72));
    assertEquals(-1, FindMatcher.firstIn("ABC", spec("RC'abc'"), 0, 1, 72));
    // variable-length match: BOUNDS must contain the whole hit
    assertEquals(-1, FindMatcher.firstIn("aaab", spec("R'a+b'"), 0, 1, 3));
    assertEquals(0, FindMatcher.firstIn("aaab", spec("R'a+b'"), 0, 1, 4));
  }

  /**
   * La regex e' compilata una volta per comando, non a ogni riga: prima
   * {@code lengthAt} ricompilava l'espressione per ogni match.
   */
  @Test public void aRegexIsCompiledOncePerCommand() {
    FindSpec s = spec("R'a+b'");
    Pattern p = RegexMatcher.compile(s);
    assertNotNull(p);
    assertSame(p, RegexMatcher.compile(s));
    assertSame(p, s.regexPattern());
    FindSpec bad = spec("R'a['");
    assertNotNull(bad.error);
    assertNull(RegexMatcher.compile(bad));
  }

  /**
   * La scansione completa (FIND ALL) calcola la riga in maiuscolo una volta sola
   * per riga e la passa a tutte le ricerche di quella riga: il risultato deve
   * essere identico a quello del percorso normale.
   */
  @Test public void precomputedUppercaseGivesTheSameMatches() {
    String hay = "xxAbCyyabcABC";
    String[] specs = { "abc", "ABC", "C'abc'", "C'ABC'", "X'616263'", "P'@@@'", "R'a.c'" };
    for (String args : specs) {
      FindSpec s = spec(args);
      String up = FindMatcher.upperOf(hay, s);
      for (int from = 0; from <= hay.length(); from++) {
        assertEquals(FindMatcher.firstIn(hay, s, from, 1, 72),
            FindMatcher.firstIn(hay, up, s, from, 1, 72), "firstIn " + args + " from " + from);
      }
      // solo il testo senza distinzione di maiuscole si porta dietro la copia
      if (args.startsWith("C") || args.startsWith("X") || args.startsWith("P") || args.startsWith("R"))
        assertNull(up, args);
      else
        assertEquals(hay.toUpperCase(java.util.Locale.ROOT), up, args);
    }
  }

  @Test public void wordMatchingSurvivesThePrecomputedUppercase() {
    FindSpec s = spec("ABC WORD");
    String hay = "xabc ABC";
    String up = FindMatcher.upperOf(hay, s);
    assertEquals(5, FindMatcher.firstIn(hay, s, 0, 1, 72));
    assertEquals(5, FindMatcher.firstIn(hay, up, s, 0, 1, 72));
  }
}
