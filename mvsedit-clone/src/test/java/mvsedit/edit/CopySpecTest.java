package mvsedit.edit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Operandi di COPY: [path] [AFTER|BEFORE label] [CHARSET nome]. */
public class CopySpecTest {

  private CopySpec p(String... a) { return CopySpec.parse(List.of(a)); }

  @Test public void noOperandMeansTheFileChooser() {
    CopySpec s = p();
    assertTrue(s.ok(), s.error);
    assertNull(s.path);
    assertFalse(s.targetSet);
  }

  @Test public void aPathAloneIsValid() {
    CopySpec s = p("a/b.txt");
    assertTrue(s.ok(), s.error);
    assertEquals("a/b.txt", s.path);
    assertFalse(s.targetSet);
  }

  @Test public void aQuotedPathStaysOneToken() {
    CopySpec s = p("'a b/c d.txt'");
    assertTrue(s.ok(), s.error);
    assertEquals("'a b/c d.txt'", s.path); // gli apici li toglie PathRef
  }

  @Test public void afterAndBeforeTakeOneLabel() {
    CopySpec after = p("a.txt", "AFTER", ".TOP");
    assertTrue(after.ok(), after.error);
    assertTrue(after.targetSet);
    assertFalse(after.before);
    assertEquals(".TOP", after.label);

    CopySpec before = p("BEFORE", ".END", "a.txt");
    assertTrue(before.ok(), before.error);
    assertEquals("a.txt", before.path);
    assertTrue(before.before);
    assertEquals(".END", before.label);
  }

  @Test public void aCharsetIsResolved() {
    CopySpec s = p("a.txt", "CHARSET", "ISO-8859-1");
    assertTrue(s.ok(), s.error);
    assertNotNull(s.charset);
    assertEquals("ISO-8859-1", s.charset.name());
  }

  @Test public void anUnknownCharsetIsAnError() {
    CopySpec s = p("a.txt", "CHARSET", "NO-SUCH-CHARSET");
    assertFalse(s.ok());
    assertTrue(s.error.contains("Unknown charset"), s.error);
  }

  @Test public void aNonTextCharsetIsRefused() {
    CopySpec s = p("a.txt", "CHARSET", "IBM037");
    assertFalse(s.ok());
    assertTrue(s.error.contains("cannot be used"), s.error);
  }

  @Test public void theOldFamilyKeywordsAreRefused() {
    for (String k : new String[] { "ASCII", "EBCDIC", "UTF8" }) {
      CopySpec s = p("a.txt", k);
      assertFalse(s.ok(), k);
      assertTrue(s.error.contains("CHARSET"), s.error);
    }
  }

  @Test public void onlyOnePathIsAllowed() {
    CopySpec s = p("a.txt", "b.txt");
    assertFalse(s.ok());
    assertTrue(s.error.contains("one file name"), s.error);
  }

  @Test public void aDestinationNeedsALabel() {
    CopySpec s = p("a.txt", "AFTER");
    assertFalse(s.ok());
    assertTrue(s.error.contains("needs a label"), s.error);
  }

  @Test public void onlyOneDestinationIsAllowed() {
    CopySpec s = p("a.txt", "AFTER", ".A", "BEFORE", ".B");
    assertFalse(s.ok());
    assertTrue(s.error.contains("one AFTER/BEFORE"), s.error);
  }

  @Test public void blankOperandsAreIgnored() {
    CopySpec s = p("", "   ", "a.txt");
    assertTrue(s.ok(), s.error);
    assertEquals("a.txt", s.path);
  }
}
