package mvsedit.diff;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Operando di COMPARE: [path]. */
public class CompareSpecTest {

  private CompareSpec p(String... a) { return CompareSpec.parse(List.of(a)); }

  @Test public void noOperandMeansTheFileChooser() {
    CompareSpec s = p();
    assertTrue(s.ok());
    assertNull(s.path);
  }

  @Test public void aPathAloneIsValid() {
    CompareSpec s = p("a/b.txt");
    assertTrue(s.ok());
    assertEquals("a/b.txt", s.path);
  }

  @Test public void aQuotedPathStaysOneToken() {
    CompareSpec s = p("'a b/c d.txt'");
    assertTrue(s.ok());
    assertEquals("'a b/c d.txt'", s.path); // gli apici li toglie PathRef
  }

  @Test public void onlyOnePathIsAllowed() {
    CompareSpec s = p("a.txt", "b.txt");
    assertFalse(s.ok());
    assertTrue(s.error.contains("one file name"), s.error);
  }

  @Test public void blankOperandsAreIgnored() {
    CompareSpec s = p("", "   ", "a.txt");
    assertTrue(s.ok());
    assertEquals("a.txt", s.path);
  }
}
