package mvsedit.edit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Operandi di EDIT/VIEW: [path] [CHARSET nome]. */
public class EditSpecTest {

  private EditSpec p(String... a) { return EditSpec.parse(List.of(a)); }

  @Test public void noOperandsIsValid() {
    EditSpec s = p();
    assertTrue(s.ok());
    assertNull(s.path);
    assertNull(s.charsetName);
    assertNull(s.charset);
  }

  @Test public void aPathAloneIsValid() {
    EditSpec s = p("a/b.txt");
    assertTrue(s.ok());
    assertEquals("a/b.txt", s.path);
    assertNull(s.charset);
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
    assertNotNull(a.charset);

    EditSpec b = p("x.txt", "CHARSET", "ISO-8859-1");
    assertTrue(b.ok());
    assertEquals("x.txt", b.path);
    assertEquals("ISO-8859-1", b.charset.name());
  }

  @Test public void anUnknownCharsetIsAnError() {
    EditSpec s = p("x.txt", "CHARSET", "NO-SUCH-CHARSET");
    assertFalse(s.ok());
    assertTrue(s.error.contains("Unknown charset"), s.error);
  }

  @Test public void theCharsetMustBeTextual() {
    // EBCDIC e UTF-16 non sono "line safe": per il testo non si accettano
    EditSpec ebcdic = p("x.txt", "CHARSET", "IBM037");
    assertFalse(ebcdic.ok());
    assertTrue(ebcdic.error.contains("text"), ebcdic.error);

    EditSpec utf16 = p("x.txt", "CHARSET", "UTF-16");
    assertFalse(utf16.ok());

    EditSpec utf8 = p("x.txt", "CHARSET", "UTF-8");
    assertTrue(utf8.ok());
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
}
