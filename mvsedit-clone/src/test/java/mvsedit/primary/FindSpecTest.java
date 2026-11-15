package mvsedit.primary;

import java.nio.charset.Charset;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** IBM FIND operand syntax, parsed on its own (no buffer, no engine). */
public class FindSpecTest {
  private FindSpec spec(String args) {
    return FindSpec.parse(PrimaryParser.parse("FIND " + args).args);
  }

  @Test public void defaultsAreNextCharsAnywhere() {
    FindSpec s = spec("abc");
    assertNull(s.error);
    assertEquals("abc", s.needle);
    assertEquals("abc", s.display);
    assertEquals(FindSpec.Dir.NEXT, s.dir);
    assertEquals(FindSpec.Match.CHARS, s.match);
    assertFalse(s.caseSensitive);
    assertFalse(s.hex);
    assertEquals(-1, s.startCol);
    assertEquals(1, s.leftCol);
    assertEquals(-1, s.rightCol);
    assertNull(s.labela);
    assertNull(s.labelb);
  }

  @Test public void directionsAndWordRules() {
    assertEquals(FindSpec.Dir.NEXT, spec("abc NEXT").dir);
    assertEquals(FindSpec.Dir.ALL, spec("abc ALL").dir);
    assertEquals(FindSpec.Dir.FIRST, spec("abc FIRST").dir);
    assertEquals(FindSpec.Dir.LAST, spec("abc LAST").dir);
    assertEquals(FindSpec.Dir.PREV, spec("abc PREV").dir);
    assertEquals(FindSpec.Match.CHARS, spec("abc CHARS").match);
    assertEquals(FindSpec.Match.PREFIX, spec("abc PREFIX").match);
    assertEquals(FindSpec.Match.SUFFIX, spec("abc SUFFIX").match);
    assertEquals(FindSpec.Match.WORD, spec("abc WORD").match);
    // operands are case-insensitive and order-free
    FindSpec s = spec("abc prev suffix nx");
    assertEquals(FindSpec.Dir.PREV, s.dir);
    assertEquals(FindSpec.Match.SUFFIX, s.match);
    assertTrue(s.nxonly);
  }

  @Test public void labelRangeAndZFirstZLast() {
    FindSpec s = spec("abc .e .s");
    assertEquals("E", s.labela);
    assertEquals("S", s.labelb);
    FindSpec z = spec("abc .zfirst .zlast");
    assertEquals("ZFIRST", z.labela);
    assertEquals("ZLAST", z.labelb);
    assertEquals("FIND takes at most two labels", spec("abc .a .b .c").error);
    assertEquals("Invalid label '.'", spec("abc .").error);
  }

  @Test public void keywordsAreOperandsUnlessQuoted() {
    // the manual examples put the operands before the string
    FindSpec all = spec("ALL MIMIC");
    assertEquals("MIMIC", all.needle);
    assertEquals(FindSpec.Dir.ALL, all.dir);
    FindSpec nx = spec("NX ABC");
    assertEquals("ABC", nx.needle);
    assertTrue(nx.nxonly);
    // a quoted keyword is a literal search string
    assertEquals("ALL", spec("'ALL'").needle);
    assertEquals(FindSpec.Dir.NEXT, spec("'ALL'").dir);
    assertEquals("X", spec("'X'").needle);
    assertFalse(spec("'X'").xonly);
    assertEquals("PREFIX", spec("'PREFIX'").needle);
    assertEquals(FindSpec.Match.CHARS, spec("'PREFIX'").match);
    // a bare keyword with no string is not a search
    assertEquals("Nothing to find", spec("ALL").error);
    assertEquals("Nothing to find", spec("PREFIX").error);
  }

  @Test public void stringTypeLetterMayLeadOrTrail() {
    assertEquals(FindSpec.Kind.CHAR, spec("'abc'C").kind);
    assertTrue(spec("'abc'C").caseSensitive);
    assertEquals("AB", spec("'4142'X").needle);
    assertTrue(spec("'4142'X").hex);
    assertEquals(FindSpec.Kind.PICTURE, spec("'###'P").kind);
    assertEquals("###", spec("'###'P").pattern);
    assertEquals(FindSpec.Kind.REGEX, spec("'a|b'R").kind);
    assertFalse(spec("'a|b'R").caseSensitive);
    assertEquals(FindSpec.Kind.REGEX, spec("RC'a'").kind);
    assertTrue(spec("RC'a'").caseSensitive);
    assertTrue(spec("R'['").error.contains("Invalid regular expression"), spec("R'['").error);
    assertTrue(spec("AB'c'").error.contains("Invalid string"), spec("AB'c'").error);
  }

  @Test public void pictureAndRegexKinds() {
    FindSpec pic = spec("P'=###'");
    assertEquals(FindSpec.Kind.PICTURE, pic.kind);
    assertEquals("=###", pic.pattern);
    assertEquals(4, pic.fixedLength());
    FindSpec re = spec("R'ab+'");
    assertEquals(FindSpec.Kind.REGEX, re.kind);
    assertEquals("ab+", re.pattern);
    assertEquals(-1, re.fixedLength());
  }

  @Test public void wordAliasesAndCommaColumns() {
    assertEquals(FindSpec.Match.PREFIX, spec("abc PRE").match);
    assertEquals(FindSpec.Match.SUFFIX, spec("abc SUF").match);
    assertEquals(FindSpec.Match.CHARS, spec("abc CHAR").match);
    FindSpec c = spec("abc 3,40");
    assertEquals(3, c.leftCol);
    assertEquals(40, c.rightCol);
    assertEquals(-1, c.startCol);
  }

  @Test public void starReusesTheLastSearchString() {
    FindSpec s = FindSpec.parse(PrimaryParser.parse("FIND * NEXT").args, null, "C'last'");
    assertNull(s.error);
    assertEquals("last", s.needle);
    assertTrue(s.caseSensitive);
    FindSpec none = FindSpec.parse(PrimaryParser.parse("FIND *").args, null, null);
    assertEquals("No previous search string", none.error);
  }

  @Test public void columns() {
    FindSpec one = spec("abc 4");
    assertEquals(4, one.startCol);
    assertEquals(-1, one.rightCol);
    FindSpec two = spec("abc 3 40");
    assertEquals(-1, two.startCol);
    assertEquals(3, two.leftCol);
    assertEquals(40, two.rightCol);
    assertEquals("Invalid column '0'", spec("abc 0").error);
    assertEquals("Invalid column range 40 3", spec("abc 40 3").error);
    assertTrue(spec("abc 1 2 3").error.contains("at most two column"), spec("abc 1 2 3").error);
  }

  @Test public void stringTypes() {
    FindSpec c = spec("C'ELSE'");
    assertEquals("ELSE", c.needle);
    assertEquals("C'ELSE'", c.display);
    assertTrue(c.caseSensitive);
    assertFalse(c.hex);
    FindSpec plain = spec("'else'");
    assertEquals("else", plain.needle);
    assertFalse(plain.caseSensitive);
    FindSpec h = spec("X'4142'");
    assertEquals("AB", h.needle);
    assertTrue(h.hex);
    assertTrue(h.caseSensitive);
    assertTrue(spec("X'4'").error.contains("Invalid hex string"), spec("X'4'").error);
    assertTrue(spec("X'GG'").error.contains("Invalid hex string"), spec("X'GG'").error);
  }

  @Test public void operandErrors() {
    assertEquals("Nothing to find", spec("").error);
    assertEquals("Invalid FIND operand 'FRIST'", spec("abc FRIST").error);
    assertEquals("X and NX cannot be combined", spec("abc X NX").error);
  }

  @Test public void wordRulesOnText() {
    FindSpec prefix = spec("abc PREFIX");
    assertTrue(prefix.wordOk("abc def", 0));
    assertTrue(prefix.wordOk(" abc", 1));
    assertFalse(prefix.wordOk("xabc", 1));
    assertFalse(prefix.wordOk("9abc", 1));
    FindSpec suffix = spec("abc SUFFIX");
    assertTrue(suffix.wordOk("abc def", 0));
    assertTrue(suffix.wordOk("xx abc-", 3));
    assertFalse(suffix.wordOk("abcdef", 0));
    FindSpec word = spec("abc WORD");
    assertTrue(word.wordOk("abc", 0));
    assertFalse(word.wordOk("xabc", 1));
    assertFalse(word.wordOk("abcx", 0));
  }

  @Test public void hexBytesDecodeWithTheFindCharset() {
    // same bytes, different characters: the whole point of Settings > Charset Hex
    assertEquals("@", hex("X'40'", StandardCharsets.ISO_8859_1));
    assertEquals("@", hex("X'40'", StandardCharsets.UTF_8));
    assertEquals(" ", hex("X'40'", Charset.forName("IBM037")));
    assertEquals(" ", hex("X'40'", Charset.forName("IBM280")));
    assertEquals(" ", hex("X'40'", Charset.forName("IBM1047")));
    // multi-byte: C3A9 is one 'é' in UTF-8, two Latin-1 characters
    assertEquals("é", hex("X'C3A9'", StandardCharsets.UTF_8));
    assertEquals("\u00C3\u00A9", hex("X'C3A9'", StandardCharsets.ISO_8859_1));
    // bytes the charset cannot represent are reported, never guessed
    FindSpec bad = FindSpec.parse(PrimaryParser.parse("FIND X'FF'").args, StandardCharsets.UTF_8);
    assertNotNull(bad.error);
    assertTrue(bad.error.contains("Invalid hex string"), bad.error);
    assertTrue(bad.error.contains("UTF-8"), bad.error);
    assertNull(FindSpec.parse(PrimaryParser.parse("FIND X'FF'").args, StandardCharsets.ISO_8859_1).error);
  }

  private String hex(String tok, Charset cs) {
    FindSpec s = FindSpec.parse(PrimaryParser.parse("FIND " + tok).args, cs);
    assertNull(s.error, String.valueOf(s.error));
    return s.needle;
  }
}
