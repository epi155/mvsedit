package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Parsing e validazione degli operandi di TRIM. */
public class TrimSpecTest {

  private TrimSpec p(String... a) { return TrimSpec.parse(Arrays.asList(a)); }

  @Test public void noOperandsMeansTheWholeFile() {
    TrimSpec s = p();
    assertNull(s.error);
    assertNull(s.posa);
    assertNull(s.posb);
    assertFalse(s.xOnly);
    assertFalse(s.nxOnly);
  }

  @Test public void aRangeOfLabels() {
    TrimSpec s = p(".A", ".B");
    assertNull(s.error);
    assertEquals(".A", s.posa);
    assertEquals(".B", s.posb);
  }

  @Test public void aHyphenatedRangeIsSplit() {
    TrimSpec s = p(".A-.B");
    assertNull(s.error);
    assertEquals(".A", s.posa);
    assertEquals(".B", s.posb);
  }

  @Test public void lineNumbersArePositions() {
    TrimSpec s = p("10", "20");
    assertNull(s.error);
    assertEquals("10", s.posa);
    assertEquals("20", s.posb);
  }

  @Test public void xAndNxAreExclusive() {
    assertEquals("Specify either X or NX", p("X", "NX").error);
    assertEquals("Specify either X or NX", p("NX", "X").error);
  }

  @Test public void theFilterCanBeAnywhere() {
    TrimSpec s = p("X", ".A", ".B");
    assertNull(s.error);
    assertTrue(s.xOnly);
    assertEquals(".A", s.posa);
  }

  @Test public void aBadOperandIsAnError() {
    assertEquals("Invalid TRIM operand 'FOO'", p("FOO").error);
  }

  @Test public void tooManyPositionsAreAnError() {
    assertEquals("Too many operands in TRIM", p(".A", ".B", ".C").error);
  }

  @Test public void onePositionIsAllowed() {
    TrimSpec s = p(".A");
    assertNull(s.error);
    assertEquals(".A", s.posa);
    assertNull(s.posb);
  }
}
