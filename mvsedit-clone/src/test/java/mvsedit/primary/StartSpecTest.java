package mvsedit.primary;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** START operands: format, LRECL, charset inheritance and validation. */
public class StartSpecTest {
  private static StartSpec spec(String tail) {
    return StartSpec.parse(PrimaryParser.parse(tail.isEmpty() ? "START" : "START " + tail).args);
  }

  /** Default del test: tab testuale UTF-8 con LRECL 72. */
  private static StartSpec.Resolved text(String tail) {
    return spec(tail).resolve(false, 72, "UTF-8");
  }

  /** Default del test: tab a record fissi IBM1047 con LRECL 72. */
  private static StartSpec.Resolved fixed(String tail) {
    return spec(tail).resolve(true, 72, "IBM1047");
  }

  private static void rejected(StartSpec.Resolved r, String messagePart) {
    assertFalse(r.ok(), "expected an error: " + r.describe());
    assertTrue(r.error.contains(messagePart), r.error);
  }

  @Test public void noArgumentsInheritEverything() {
    StartSpec.Resolved t = text("");
    assertNull(spec("").error);
    assertFalse(t.fixed);
    assertEquals(72, t.lrecl);
    assertEquals("UTF-8", t.charset.name());

    StartSpec.Resolved f = fixed("");
    assertTrue(f.fixed);
    assertEquals(72, f.lrecl);
    assertEquals("IBM1047", f.charset.name());
  }

  @Test public void vIsTextWithLrecl80ByDefault() {
    for (String tail : new String[] {"V", "VB"}) {
      StartSpec.Resolved r = text(tail);
      assertTrue(r.ok(), r.error);
      assertFalse(r.fixed);
      assertEquals(80, r.lrecl);
      assertEquals("UTF-8", r.charset.name());
    }
  }

  @Test public void vAcceptsTheLreclGluedOrSeparate() {
    assertEquals(120, text("V120").lrecl);
    assertEquals(120, text("V 120").lrecl);
    assertEquals(80, text("VB 80").lrecl);
    assertEquals(1024, text("V 1024").lrecl);
    // the B suffix does not change the format
    assertFalse(text("VB120").fixed);
  }

  @Test public void fIsFixedAndDefaultsTo80() {
    for (String tail : new String[] {"F", "FB"}) {
      StartSpec.Resolved r = fixed(tail);
      assertTrue(r.ok(), r.error);
      assertTrue(r.fixed);
      assertEquals(80, r.lrecl);
      assertEquals("IBM1047", r.charset.name());
    }
  }

  @Test public void fixedCharsetFollowsTheFixedRules() {
    StartSpec.Resolved ibm1047 = fixed("F 1024 ibm1047");
    assertTrue(ibm1047.ok(), ibm1047.error);
    assertEquals(1024, ibm1047.lrecl);
    assertEquals("IBM1047", ibm1047.charset.name()); // group D: already one-to-one

    assertEquals("IBM037-B", fixed("F IBM037").charset.name()); // group A gets -B
    assertEquals("IBM037-B", fixed("FB1024 ibm037").charset.name());
    assertEquals(1024, fixed("FB1024 ibm037").lrecl);
  }

  @Test public void charsetWithoutFormatInheritsFormatAndLrecl() {
    StartSpec.Resolved fromFixed = spec("IBM1047").resolve(true, 100, "IBM037-B");
    assertTrue(fromFixed.ok(), fromFixed.error);
    assertTrue(fromFixed.fixed);
    assertEquals(100, fromFixed.lrecl);
    assertEquals("IBM1047", fromFixed.charset.name());

    // a text tab cannot take an EBCDIC charset: the inherited format stays text
    rejected(spec("IBM037").resolve(false, 72, "UTF-8"), "not valid for text");
  }

  @Test public void fixedRejectsInvalidInheritedAndExplicitCharsets() {
    rejected(spec("F").resolve(false, 72, "UTF-8"), "not valid for fixed records");
    rejected(fixed("F 80 UTF-8"), "not valid for fixed records");
    rejected(fixed("F 80 UTF-16"), "not valid for fixed records");
    rejected(fixed("F 80 ISO-2022-JP"), "not valid for fixed records");
    rejected(fixed("F 80 NOSUCHCHARSET"), "Unknown charset");
  }

  @Test public void textRejectsEbcdicAndMultibyteLineSeparators() {
    rejected(text("V IBM1047"), "not valid for text");
    rejected(spec("V").resolve(true, 80, "IBM1047"), "not valid for text");
    rejected(text("V UTF-16"), "not valid for text");
    rejected(text("V NOSUCHCHARSET"), "Unknown charset");
  }

  @Test public void textAcceptsUtf8AndItsAliases() {
    assertEquals("UTF-8", text("V utf-8").charset.name());
    assertEquals("UTF-8", text("V UTF8").charset.name());
    assertEquals("ISO-8859-1", text("V latin1").charset.name());
    assertEquals("ISO-8859-1", text("V latin-1").charset.name());
  }

  @Test public void lreclMustBePositiveAndFitAnInt() {
    rejected(text("V 0"), "Invalid LRECL '0'");
    rejected(text("V0"), "Invalid LRECL '0'");
    rejected(text("V 999999999999"), "Invalid LRECL");
    // no upper bound beyond the int range
    StartSpec.Resolved big = text("V 1000000");
    assertTrue(big.ok(), big.error);
    assertEquals(1000000, big.lrecl);
  }

  @Test public void aFixedLreclIsCappedAtTheIspfLimit() {
    rejected(fixed("F 32761"), "32760");
    rejected(fixed("F32761"), "32760");
    rejected(fixed("FB 40000"), "32760");
    StartSpec.Resolved max = fixed("F 32760");
    assertTrue(max.ok(), max.error);
    assertEquals(32760, max.lrecl);
    // il formato testuale non ha questo tetto: e' solo la larghezza del record
    StartSpec.Resolved wide = text("V 1000000");
    assertTrue(wide.ok(), wide.error);
    assertEquals(1000000, wide.lrecl);
  }

  @Test public void aLreclNeedsAFormat() {
    rejected(text("80"), "LRECL needs V or F");
    rejected(text("80 UTF-8"), "LRECL needs V or F");
  }

  @Test public void syntaxErrors() {
    rejected(text("V 80 UTF-8 extra"), "too many operands");
    rejected(text("B"), "Unknown charset");
    rejected(text("B80"), "Unknown charset");
    rejected(text("V 80 90 100"), "too many operands");
    rejected(text("-1"), "Unknown charset");
  }

  @Test public void describeIsWhatTheStatusBarShows() {
    assertEquals("TEXT 80 UTF-8", text("V").describe());
    assertEquals("FIXED 1024 IBM1047", fixed("FB 1024 ibm1047").describe());
  }

  @Test public void aSyntaxErrorSurvivesResolve() {
    StartSpec s = spec("V 0");
    assertNotNull(s.error);
    StartSpec.Resolved r = s.resolve(false, 72, "UTF-8");
    assertEquals(s.error, r.error);
  }
}
