package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** `$n` group references in CHANGE string2 when string1 is a regular expression. */
public class RegexTemplateTest {

  private static String expand(String regex, String hay, String template) {
    Matcher m = Pattern.compile(regex).matcher(hay);
    assertTrue(m.find(), "regex must match");
    return RegexTemplate.apply(template, m);
  }

  @Test public void numberedGroupsAreReordered() {
    assertEquals("13/12/2026", expand("(\\d{4})-(\\d{2})-(\\d{2})", "2026-12-13", "$3/$2/$1"));
  }

  @Test public void dollarZeroIsTheWholeMatch() {
    assertEquals("[ab1]", expand("ab[0-9]", "ab1", "[$0]"));
    assertEquals("ab1", expand("ab[0-9]", "ab1", "$0"));
  }

  @Test public void doubleDollarIsALiteralDollar() {
    assertEquals("$3", expand("(x)", "x", "$$3"));
    assertEquals("[$1]", expand("(x)", "x", "[$$1]"));
    assertEquals("$", expand("(x)", "x", "$$"));
  }

  @Test public void aGroupThatDidNotParticipateIsEmpty() {
    assertEquals("[a][]", expand("(a)|(b)", "a", "[$1][$2]"));
  }

  @Test public void literalDollarsStayLiteral() {
    assertEquals("US$", expand("(x)", "x", "US$"));
    assertEquals("$x", expand("(x)", "x", "$x"));
    assertEquals("$", expand("(x)", "x", "$"));
  }

  @Test public void multiDigitGroupNumbersWork() {
    String regex = "(a)(b)(c)(d)(e)(f)(g)(h)(i)(j)(k)(l)";
    assertEquals("l", expand(regex, "abcdefghijkl", "$12"));
  }

  @Test public void errorIsReportedAgainstTheGroupCount() {
    assertNull(RegexTemplate.error("$3/$2/$1", 3));
    assertNull(RegexTemplate.error("$0", 0));
    assertNull(RegexTemplate.error("no refs", 0));
    assertNull(RegexTemplate.error("$$3", 0)); // literal, not a reference
    assertEquals("Invalid replacement group $4 (the regular expression has 3 groups)",
        RegexTemplate.error("$4", 3));
    assertEquals("Invalid replacement group $2 (the regular expression has 1 group)",
        RegexTemplate.error("$2", 1));
  }

  @Test public void hasRefsFollowsTheSameScan() {
    assertTrue(RegexTemplate.hasRefs("$1"));
    assertTrue(RegexTemplate.hasRefs("x$12y"));
    assertFalse(RegexTemplate.hasRefs("$$1"));
    assertFalse(RegexTemplate.hasRefs("$x"));
    assertFalse(RegexTemplate.hasRefs(null));
  }

  @Test public void nullTemplateIsEmpty() {
    Matcher m = Pattern.compile("a").matcher("a");
    assertTrue(m.find());
    assertEquals("", RegexTemplate.apply(null, m));
  }
}
