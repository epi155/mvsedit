package mvsedit.edit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Operandi di CREATE/REPLACE: [path] [labela labelb] [CHARSET nome]. */
public class CreateSpecTest {

  private CreateSpec p(String... a) { return CreateSpec.parse(List.of(a)); }

  @Test public void noOperandMeansChooseTheFileAndTheWholeBuffer() {
    CreateSpec s = p();
    assertTrue(s.ok(), s.error);
    assertNull(s.path);
    assertNull(s.posa);
    assertNull(s.posb);
  }

  @Test public void aPathAloneIsValid() {
    CreateSpec s = p("a/b.txt");
    assertTrue(s.ok(), s.error);
    assertEquals("a/b.txt", s.path);
  }

  @Test public void aQuotedPathStaysOneToken() {
    CreateSpec s = p("'a b/c d.txt'");
    assertTrue(s.ok(), s.error);
    assertEquals("'a b/c d.txt'", s.path);
  }

  @Test public void twoLabelsSelectTheRange() {
    CreateSpec s = p("a.txt", "2", ".END");
    assertTrue(s.ok(), s.error);
    assertEquals("a.txt", s.path);
    assertEquals("2", s.posa);
    assertEquals(".END", s.posb);
  }

  @Test public void aSingleLabelIsAnError() {
    CreateSpec s = p("a.txt", "2");
    assertFalse(s.ok());
    assertTrue(s.error.contains("two labels"), s.error);
  }

  @Test public void moreThanTwoLabelsIsAnError() {
    CreateSpec s = p("a.txt", "1", "2", "3");
    assertFalse(s.ok());
    assertTrue(s.error.contains("at most two"), s.error);
  }

  @Test public void aCharsetIsResolved() {
    CreateSpec s = p("a.txt", "CHARSET", "ISO-8859-1");
    assertTrue(s.ok(), s.error);
    assertNotNull(s.charset);
    assertEquals("ISO-8859-1", s.charset.name());
  }

  @Test public void anUnknownCharsetIsAnError() {
    CreateSpec s = p("a.txt", "CHARSET", "NO-SUCH-CHARSET");
    assertFalse(s.ok());
    assertTrue(s.error.contains("Unknown charset"), s.error);
  }

  @Test public void theOldFamilyKeywordsAreRefused() {
    for (String k : new String[] { "ASCII", "EBCDIC", "UTF8" }) {
      CreateSpec s = p("a.txt", k);
      assertFalse(s.ok(), k);
      assertTrue(s.error.contains("CHARSET"), s.error);
    }
  }

  @Test public void onlyOnePathIsAllowed() {
    CreateSpec s = p("a.txt", "b.txt");
    assertFalse(s.ok());
    assertTrue(s.error.contains("one file name"), s.error);
  }

  @Test public void blankOperandsAreIgnored() {
    CreateSpec s = p("", "   ", "a.txt");
    assertTrue(s.ok(), s.error);
    assertEquals("a.txt", s.path);
  }
}
