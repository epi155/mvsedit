package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** Parsing and evaluation of the SORT INCLUDE/OMIT condition. */
class RecordConditionTest {

  private static RecordCondition ok(String raw) {
    RecordCondition c = RecordCondition.parseOperand(raw);
    assertNull(c.error, raw + " -> " + c.error);
    return c;
  }

  private static void bad(String raw) {
    RecordCondition c = RecordCondition.parseOperand(raw);
    assertNotNull(c.error, raw);
  }

  @Test void parsesIncludeAndOmit() {
    RecordCondition a = ok("INCLUDE(1,3,EQ,'ABC')");
    assertEquals(RecordCondition.Mode.INCLUDE, a.mode);
    assertEquals("INCLUDE", a.token());
    RecordCondition b = ok("OMIT(1,3,EQ,'ABC')");
    assertEquals(RecordCondition.Mode.OMIT, b.mode);
    assertEquals("OMIT", b.token());
  }

  @Test void includeKeepsMatchingRowsAndOmitTheOthers() {
    RecordCondition.Compiled inc = ok("INCLUDE(1,1,EQ,'A')").compile(StandardCharsets.ISO_8859_1);
    assertTrue(inc.keeps("ABC"));
    assertFalse(inc.keeps("BBC"));
    assertTrue(inc.matches("ABC"));
    assertFalse(inc.matches("BBC"));
    RecordCondition.Compiled omit = ok("OMIT(1,1,EQ,'A')").compile(StandardCharsets.ISO_8859_1);
    assertFalse(omit.keeps("ABC"));
    assertTrue(omit.keeps("BBC"));
    assertTrue(omit.matches("ABC"));
  }

  @Test void keywordsAndWhitespaceAreCaseInsensitiveIgnoredOutsideLiterals() {
    RecordCondition c = ok("include ( 1 , 2 , eq , 'aB' )");
    RecordCondition.Compiled k = c.compile(StandardCharsets.ISO_8859_1);
    assertTrue(k.keeps("aBx"));
    assertFalse(k.keeps("ABx"), "the literal case is preserved");
  }

  @Test void literalsPreserveSpacesCommasParenthesesAndEscapedQuotes() {
    RecordCondition.Compiled sp = ok("INCLUDE(1,3,EQ,'A B')").compile(StandardCharsets.ISO_8859_1);
    assertTrue(sp.keeps("A Bx"));
    assertFalse(sp.keeps("AxBx"));

    RecordCondition.Compiled punct =
        ok("INCLUDE(1,5,EQ,'A,B()')").compile(StandardCharsets.ISO_8859_1);
    assertTrue(punct.keeps("A,B()rest"));
    assertFalse(punct.keeps("A,B[]rest"));

    RecordCondition.Compiled quote = ok("INCLUDE(1,4,EQ,'IT''S')")
        .compile(StandardCharsets.ISO_8859_1);
    assertTrue(quote.keeps("IT'S"));
    assertFalse(quote.keeps("ITS "));
  }

  @Test void allOperatorsAreSupported() {
    RecordCondition.Compiled eq = ok("INCLUDE(1,1,EQ,'B')").compile(StandardCharsets.ISO_8859_1);
    RecordCondition.Compiled ne = ok("INCLUDE(1,1,NE,'B')").compile(StandardCharsets.ISO_8859_1);
    RecordCondition.Compiled lt = ok("INCLUDE(1,1,LT,'B')").compile(StandardCharsets.ISO_8859_1);
    RecordCondition.Compiled le = ok("INCLUDE(1,1,LE,'B')").compile(StandardCharsets.ISO_8859_1);
    RecordCondition.Compiled gt = ok("INCLUDE(1,1,GT,'B')").compile(StandardCharsets.ISO_8859_1);
    RecordCondition.Compiled ge = ok("INCLUDE(1,1,GE,'B')").compile(StandardCharsets.ISO_8859_1);
    for (String r : new String[] {"A", "B", "C"}) {
      assertEquals(r.equals("B"), eq.matches(r), "EQ " + r);
      assertEquals(!r.equals("B"), ne.matches(r), "NE " + r);
      assertEquals(r.compareTo("B") < 0, lt.matches(r), "LT " + r);
      assertEquals(r.compareTo("B") <= 0, le.matches(r), "LE " + r);
      assertEquals(r.compareTo("B") > 0, gt.matches(r), "GT " + r);
      assertEquals(r.compareTo("B") >= 0, ge.matches(r), "GE " + r);
    }
  }

  @Test void andBindsTighterThanOr() {
    RecordCondition.Compiled k = ok(
        "INCLUDE(1,1,EQ,'A' OR 1,1,EQ,'B' AND 2,1,EQ,'1')")
        .compile(StandardCharsets.ISO_8859_1);
    // A OR (B AND 1)
    assertTrue(k.matches("A0"), "A alone is true");
    assertTrue(k.matches("B1"));
    assertFalse(k.matches("B0"));
    assertFalse(k.matches("C1"));
  }

  @Test void parenthesesOverridePrecedence() {
    RecordCondition.Compiled k = ok(
        "INCLUDE((1,1,EQ,'A' OR 1,1,EQ,'B') AND 2,1,EQ,'1')")
        .compile(StandardCharsets.ISO_8859_1);
    assertTrue(k.matches("A1"));
    assertTrue(k.matches("B1"));
    assertFalse(k.matches("A0"));
    assertFalse(k.matches("B0"));
    assertFalse(k.matches("C1"));
  }

  @Test void shortFieldsAndRowsAreBlankPadded() {
    RecordCondition.Compiled c = ok("INCLUDE(2,3,EQ,'B  ')")
        .compile(StandardCharsets.ISO_8859_1);
    assertTrue(c.keeps("AB"), "short row padded to the field length");
    assertFalse(c.keeps("ABC"));
    RecordCondition.Compiled blank = ok("INCLUDE(1,2,EQ,'  ')")
        .compile(StandardCharsets.ISO_8859_1);
    assertTrue(blank.keeps(""));
    RecordCondition.Compiled past = ok("INCLUDE(5,2,EQ,'  ')")
        .compile(StandardCharsets.ISO_8859_1);
    assertTrue(past.keeps("AB"), "field starting past the text is all blanks");
    assertFalse(ok("INCLUDE(5,1,EQ,'X')").compile(StandardCharsets.ISO_8859_1)
        .keeps("AB"));
  }

  @Test void comparisonsUseTheCharsetHexBytes() {
    RecordCondition c = ok("INCLUDE(1,1,LT,'0')");
    assertFalse(c.compile(StandardCharsets.ISO_8859_1).matches("A"));
    assertFalse(c.compile(StandardCharsets.ISO_8859_1).matches("A")); // 'A' 0x41 > '0' 0x30
    // EBCDIC: 'A' = 0xC1, '0' = 0xF0
    assertTrue(c.compile(Charset.forName("IBM037")).matches("A"));
  }

  @Test void sourceColumnsMustFitTheRecord() {
    RecordCondition c = ok("INCLUDE(3,2,EQ,'AB')");
    assertNull(c.sourceError(4, "INCLUDE"));
    assertTrue(c.sourceError(3, "INCLUDE").contains("exceeds record length 3"));
  }

  @Test void rejectsMalformedOperands() {
    bad("COND(1,1,EQ,'A')");
    bad("INCLUDE");
    bad("INCLUDE(1,1,EQ,'A'");
    bad("INCLUDE()");
    bad("INCLUDE(1,1,EQ,'A') X");
    bad("INCLUDE(1,1,XX,'A')");
    bad("INCLUDE(1,1,EQ,'AB')");
    bad("INCLUDE(1,1,EQ,'A)");
    bad("INCLUDE(1,1,EQ,'A,''B')");
    bad("INCLUDE(0,1,EQ,'A')");
    bad("INCLUDE(1,0,EQ,'A')");
    bad("INCLUDE(9999999999,1,EQ,'A')");
    bad("INCLUDE(1,1,EQ)");
    bad("INCLUDE(1,1,NOT,'A')");
    bad("INCLUDE(1,1,EQ,'A' NOT 2,1,EQ,'B')");
    bad("INCLUDE(1,1,EQ,'A' AND)");
    bad("INCLUDE(1,1,EQ,'A' OR)");
    bad("INCLUDE(1,1,EQ,'A' ORDER)");
    bad("INCLUDE(1 1 EQ 'A')");
    bad("OMIT(1,1,EQ,'A') INCLUDE(1,1,EQ,'B')");
  }
}
