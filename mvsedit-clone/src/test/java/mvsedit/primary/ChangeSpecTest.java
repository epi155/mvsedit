package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** CHANGE operands: string1/string2 split, FIND operand set inherited, error texts. */
public class ChangeSpecTest {
  private ChangeSpec spec(String tail) {
    return ChangeSpec.parse(PrimaryParser.parse("CHANGE " + tail).args);
  }

  @Test public void twoStringsAndOptions() {
    ChangeSpec c = spec("ME YOU NEXT WORD");
    assertNull(c.error, String.valueOf(c.error));
    assertEquals("ME", c.find.needle);
    assertEquals("YOU", c.to);
    assertEquals("YOU", c.toDisplay);
    assertEquals(FindSpec.Dir.NEXT, c.find.dir);
    assertEquals(FindSpec.Match.WORD, c.find.match);
    // string2 is never a FIND operand: the options stay behind it
    assertEquals(List.of("ME", "NEXT", "WORD"), c.findArgs);
    assertFalse(c.isAll());
  }

  @Test public void theWholeFindOperandSetIsInherited() {
    ChangeSpec c = spec("'+' '-' .E .S FIRST PREFIX");
    assertNull(c.error, String.valueOf(c.error));
    assertEquals("+", c.find.needle);
    assertEquals("-", c.to);
    assertEquals("E", c.find.labela);
    assertEquals("S", c.find.labelb);
    assertEquals(FindSpec.Dir.FIRST, c.find.dir);
    assertEquals(FindSpec.Match.PREFIX, c.find.match);
    assertEquals(5, c.findArgs.size()); // string1 + 4 operands, string2 removed

    ChangeSpec all = spec("a b ALL");
    assertTrue(all.isAll());
    assertEquals(List.of("a", "ALL"), all.findArgs);
  }

  @Test public void columnsAndCaseRules() {
    ChangeSpec cols = spec("abc xyz 5 9"); // string1, string2, left_col right_col
    assertNull(cols.error, String.valueOf(cols.error));
    assertEquals("abc", cols.find.needle);
    assertEquals("xyz", cols.to);
    assertEquals(5, cols.find.leftCol);
    assertEquals(9, cols.find.rightCol);
    assertFalse(cols.find.caseSensitive); // default match is case-insensitive

    ChangeSpec exact = spec("C'ME' you");
    assertNull(exact.error, String.valueOf(exact.error));
    assertTrue(exact.find.caseSensitive); // only string1 carries the match rule
    assertEquals("you", exact.to);
  }

  @Test public void missingSecondString() {
    for (ChangeSpec c : new ChangeSpec[] { spec("ONLYONE"), ChangeSpec.parse(List.of()), ChangeSpec.parse(null) }) {
      assertNotNull(c.error);
      assertTrue(c.error.contains("CHANGE needs string1 and string2"), c.error);
      assertNotNull(c.find, "the parsed side stays usable for messages");
    }
  }

  @Test public void emptySearchStringIsNotAChange() {
    ChangeSpec c = spec("'' 'x'");
    assertNotNull(c.error);
    assertEquals("Nothing to change", c.error);
  }

  @Test public void keywordsAsStringsMustBeQuoted() {
    // an unquoted X is the exclusive filter, so CHANGE ... x has no string2
    assertEquals("CHANGE needs string1 and string2", spec("a x").error);
    ChangeSpec c = spec("a 'x'");
    assertNull(c.error, String.valueOf(c.error));
    assertEquals("x", c.to);
    assertFalse(c.find.xonly);
  }

  @Test public void pictureString2MustMatchString1Length() {
    ChangeSpec tooLong = spec("P'###' P'=>#<'"); // 4 picture chars vs a 3-char string1
    assertTrue(tooLong.error.contains("length"), tooLong.error);
    ChangeSpec good = spec("P'###' P'=>#'");     // 3 vs 3
    assertNull(good.error, String.valueOf(good.error));
    assertTrue(good.toPicture);
    ChangeSpec regex2 = spec("abc R'a|b'");
    assertTrue(regex2.error.contains("string2"), regex2.error);
  }

  @Test public void emptyReplacementDeletesTheMatch() {
    ChangeSpec c = spec("abc ''");
    assertNull(c.error, String.valueOf(c.error));
    assertEquals("abc", c.find.needle);
    assertEquals("", c.to);
  }

  @Test public void badOperandTextSaysChange() {
    ChangeSpec c = spec("a b BOGUS");
    assertNotNull(c.error);
    assertEquals("Invalid CHANGE operand 'BOGUS'", c.error);
  }

  @Test public void regexString1AcceptsGroupReferencesInString2() {
    ChangeSpec c = spec("R'(\\d{4})-(\\d{2})-(\\d{2})' '$3/$2/$1'");
    assertNull(c.error, String.valueOf(c.error));
    assertTrue(c.find.isRegex());
    assertTrue(c.toGroups);
    assertEquals("$3/$2/$1", c.to);
    assertEquals("'$3/$2/$1'", c.toDisplay);
  }

  @Test public void aGroupBeyondThePatternIsAParseError() {
    ChangeSpec c = spec("R'(a)(b)' '$3'");
    assertEquals("Invalid replacement group $3 (the regular expression has 2 groups)", c.error);
    assertFalse(c.toGroups);
  }

  @Test public void groupReferencesNeedARegexString1() {
    ChangeSpec c = spec("abc '$1'");
    assertNull(c.error, String.valueOf(c.error));
    assertFalse(c.toGroups);
    assertEquals("$1", c.to);
  }

  @Test public void hexString2IsNeverAGroupTemplate() {
    // X'2431' decodes to "$1": bytes are literal, not a group reference
    ChangeSpec c = ChangeSpec.parse(PrimaryParser.parse("CHANGE R'(a)' X'2431'").args,
        StandardCharsets.ISO_8859_1);
    assertNull(c.error, String.valueOf(c.error));
    assertFalse(c.toGroups);
    assertEquals("$1", c.to);
  }

  @Test public void aPlainRegexReplacementHasNoGroups() {
    ChangeSpec c = spec("R'[a-z]+[0-9]' ZZ");
    assertNull(c.error, String.valueOf(c.error));
    assertFalse(c.toGroups);
  }

  @Test public void hexStringsUseTheFindCharsetOnBothSides() {
    ChangeSpec iso = ChangeSpec.parse(PrimaryParser.parse("CHANGE X'40' '@'").args, StandardCharsets.ISO_8859_1);
    assertNull(iso.error, String.valueOf(iso.error));
    assertEquals("@", iso.find.needle);
    assertEquals("@", iso.to);

    ChangeSpec ebcdic = ChangeSpec.parse(PrimaryParser.parse("CHANGE X'40' X'40'").args,
        Charset.forName("IBM037"));
    assertNull(ebcdic.error, String.valueOf(ebcdic.error));
    assertEquals(" ", ebcdic.find.needle); // 0x40 is a blank in IBM037
    assertEquals(" ", ebcdic.to);

    ChangeSpec bad = spec("a X'4Z'"); // string2 is validated too
    assertNotNull(bad.error);
    assertTrue(bad.error.contains("Invalid hex string"), bad.error);
  }
}
