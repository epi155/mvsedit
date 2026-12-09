package mvsedit.edit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Operandi di EDIT/VIEW: [path] [V|VB|F|FB][n] [CHARSET nome], con la stessa
 * sintassi di START ma con il testo come formato predefinito.
 */
public class EditSpecTest {

  private EditSpec p(String... a) { return EditSpec.parse(List.of(a)); }

  /** Default del test: apertura testuale con UTF-8 ereditato. */
  private EditSpec.Resolved text(EditSpec s) { return s.resolve("UTF-8", "UTF-8"); }

  /** Default del test: apertura fixed con IBM1047 ereditato. */
  private EditSpec.Resolved fixed(EditSpec s) { return s.resolve("UTF-8", "IBM1047"); }

  private static void rejected(EditSpec.Resolved r, String messagePart) {
    assertFalse(r.ok(), "expected an error: " + r.describe());
    assertTrue(r.error.contains(messagePart), r.error);
  }

  @Test public void noOperandsIsValid() {
    EditSpec s = p();
    assertTrue(s.ok());
    assertNull(s.path);
    assertNull(s.charsetName);
    assertNull(s.lrecl);
    assertFalse(s.fixed);
    assertFalse(s.formatGiven);
  }

  @Test public void aPathAloneIsValidAndStaysText() {
    EditSpec s = p("a/b.txt");
    assertTrue(s.ok());
    assertEquals("a/b.txt", s.path);
    assertFalse(s.formatGiven);
    EditSpec.Resolved r = text(s);
    assertTrue(r.ok(), r.error);
    assertFalse(r.fixed);
    assertEquals("UTF-8", r.charset.name());
  }

  @Test public void aQuotedPathStaysOneToken() {
    EditSpec s = p("'a b/c d.txt'");
    assertTrue(s.ok());
    assertEquals("'a b/c d.txt'", s.path); // gli apici li toglie PathRef
  }

  @Test public void theCharsetMayComeBeforeOrAfterThePath() {
    EditSpec a = p("CHARSET", "UTF-8", "x.txt");
    assertTrue(a.ok());
    assertEquals("x.txt", a.path);
    assertEquals("UTF-8", a.charsetName);
    assertEquals("UTF-8", text(a).charset.name());

    EditSpec b = p("x.txt", "CHARSET", "ISO-8859-1");
    assertTrue(b.ok());
    assertEquals("x.txt", b.path);
    assertEquals("ISO-8859-1", text(b).charset.name());
  }

  @Test public void anUnknownCharsetIsAnError() {
    rejected(text(p("x.txt", "CHARSET", "NO-SUCH-CHARSET")), "Unknown charset");
  }

  @Test public void aTextCharsetMustBeSelectable() {
    // EBCDIC e UTF-16 non sono "line safe": per il testo non si accettano
    rejected(text(p("x.txt", "CHARSET", "IBM037")), "not valid for text");
    rejected(text(p("x.txt", "CHARSET", "UTF-16")), "not valid for text");
    assertEquals("UTF-8", text(p("x.txt", "CHARSET", "UTF-8")).charset.name());
  }

  @Test public void onlyOnePathIsAllowed() {
    EditSpec s = p("a.txt", "b.txt");
    assertFalse(s.ok());
    assertTrue(s.error.contains("one file name"), s.error);
  }

  @Test public void theCharsetCannotBeRepeated() {
    EditSpec s = p("a.txt", "CHARSET", "UTF-8", "CHARSET", "ISO-8859-1");
    assertFalse(s.ok());
    assertTrue(s.error.contains("twice"), s.error);
  }

  @Test public void theCharsetNeedsAName() {
    EditSpec s = p("a.txt", "CHARSET");
    assertFalse(s.ok());
    assertTrue(s.error.contains("needs a name"), s.error);
  }

  @Test public void fixedAcceptsTheLreclGluedOrSeparate() {
    EditSpec glued = p("x.txt", "F1024");
    assertTrue(glued.ok(), glued.error);
    assertTrue(glued.fixed);
    assertEquals(1024, glued.lrecl);
    assertEquals("x.txt", glued.path);

    EditSpec separate = p("x.txt", "F", "1024");
    assertTrue(separate.ok(), separate.error);
    assertTrue(separate.fixed);
    assertEquals(1024, separate.lrecl);
    assertEquals("x.txt", separate.path);

    EditSpec beforePath = p("F", "1024", "x.txt");
    assertTrue(beforePath.ok(), beforePath.error);
    assertTrue(beforePath.fixed);
    assertEquals(1024, beforePath.lrecl);
    assertEquals("x.txt", beforePath.path);
  }

  @Test public void fixedDefaultsTo80() {
    for (String fmt : new String[] {"F", "FB"}) {
      EditSpec s = p("x.txt", fmt);
      assertTrue(s.ok(), s.error);
      assertNull(s.lrecl);
      EditSpec.Resolved r = fixed(s);
      assertTrue(r.ok(), r.error);
      assertTrue(r.fixed);
      assertEquals(80, r.lrecl);
    }
  }

  @Test public void theBSuffixDoesNotChangeTheFormat() {
    assertTrue(p("x.txt", "FB80").fixed);
    assertTrue(p("x.txt", "F80").fixed);
    assertFalse(p("x.txt", "VB80").fixed);
    assertFalse(p("x.txt", "V80").fixed);
  }

  @Test public void vIsTextAndAcceptsAnLrecl() {
    EditSpec s = p("x.txt", "V80");
    assertTrue(s.ok(), s.error);
    assertTrue(s.formatGiven);
    assertFalse(s.fixed);
    assertEquals(80, s.lrecl);
    EditSpec.Resolved r = text(s);
    assertTrue(r.ok(), r.error);
    assertFalse(r.fixed);
  }

  @Test public void aLoneFormatLetterIsAPath() {
    EditSpec f = p("F");
    assertTrue(f.ok(), f.error);
    assertEquals("F", f.path);
    assertFalse(f.formatGiven);

    EditSpec v = p("VB");
    assertTrue(v.ok(), v.error);
    assertEquals("VB", v.path);
    assertFalse(v.formatGiven);
  }

  @Test public void aLoneFormatLetterBecomesAFormatWithAnotherOperand() {
    EditSpec withPath = p("F", "x.txt");
    assertTrue(withPath.ok(), withPath.error);
    assertTrue(withPath.fixed);
    assertEquals("x.txt", withPath.path);

    EditSpec withCharset = p("F", "CHARSET", "UTF-8");
    assertTrue(withCharset.ok(), withCharset.error);
    assertTrue(withCharset.fixed);
    assertNull(withCharset.path);
    assertEquals("UTF-8", withCharset.charsetName);
  }

  @Test public void aFormatWithDigitsIsAlwaysAFormat() {
    EditSpec s = p("f80");
    assertTrue(s.ok(), s.error);
    assertTrue(s.fixed);
    assertEquals(80, s.lrecl);
    assertNull(s.path);

    EditSpec quoted = p("'f80'");
    assertTrue(quoted.ok(), quoted.error);
    assertFalse(quoted.formatGiven);
    assertEquals("'f80'", quoted.path);
  }

  @Test public void aLoneNumberIsAPath() {
    EditSpec s = p("80");
    assertTrue(s.ok(), s.error);
    assertEquals("80", s.path);
    assertFalse(s.formatGiven);
  }

  @Test public void fixedCharsetFollowsTheFixedRules() {
    EditSpec.Resolved ebcdic = fixed(p("x.txt", "F80", "CHARSET", "IBM037"));
    assertTrue(ebcdic.ok(), ebcdic.error);
    assertEquals("IBM037-B", ebcdic.charset.name()); // gruppo A: variante -B

    rejected(fixed(p("x.txt", "F80", "CHARSET", "UTF-8")), "not valid for fixed records");
    rejected(fixed(p("x.txt", "F80", "CHARSET", "NOSUCHCHARSET")), "Unknown charset");
  }

  @Test public void fixedInheritsTheGivenCharsetAndRevalidatesIt() {
    EditSpec.Resolved inherited = fixed(p("x.txt", "F80"));
    assertTrue(inherited.ok(), inherited.error);
    assertEquals("IBM1047", inherited.charset.name());

    rejected(p("x.txt", "F80").resolve("UTF-8", "UTF-8"),
        "not valid for fixed records");
  }

  @Test public void textInheritsTheGivenCharset() {
    EditSpec.Resolved r = p("x.txt").resolve("ISO-8859-1", "IBM1047");
    assertTrue(r.ok(), r.error);
    assertFalse(r.fixed);
    assertEquals("ISO-8859-1", r.charset.name());
  }

  @Test public void lreclMustBePositiveAndFitAnInt() {
    assertNotNull(p("x.txt", "F0").error);
    assertNotNull(p("x.txt", "F", "0").error);
    assertNotNull(p("x.txt", "F999999999999").error);
    assertNotNull(p("x.txt", "V0").error);
    // il testo non ha il tetto dei record fissi
    EditSpec s = p("x.txt", "V1000000");
    assertTrue(s.ok(), s.error);
    assertEquals(1000000, s.lrecl);
  }

  @Test public void aFixedLreclIsCappedAtTheIspfLimit() {
    assertTrue(p("x.txt", "F32761").error.contains("32760"));
    assertTrue(p("x.txt", "F", "40000").error.contains("32760"));
    EditSpec max = p("x.txt", "F32760");
    assertTrue(max.ok(), max.error);
    assertEquals(32760, max.lrecl);
  }

  @Test public void theFormatCannotBeRepeated() {
    EditSpec s = p("x.txt", "F80", "V80");
    assertFalse(s.ok());
    assertTrue(s.error.contains("twice"), s.error);
  }

  @Test public void aSyntaxErrorSurvivesResolve() {
    EditSpec s = p("x.txt", "F0");
    assertNotNull(s.error);
    EditSpec.Resolved r = text(s);
    assertEquals(s.error, r.error);
  }

  @Test public void describeIsWhatTheStatusBarShows() {
    assertEquals("TEXT 80 UTF-8", text(p("V80")).describe());
    assertEquals("FIXED 1024 IBM1047", fixed(p("FB1024")).describe());
  }
}
