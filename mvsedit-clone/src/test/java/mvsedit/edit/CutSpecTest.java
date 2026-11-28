package mvsedit.edit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class CutSpecTest {
  private CutSpec p(String... args) { return CutSpec.parse(List.of(args)); }

  @Test public void emptyMeansDefaultClipboardWholeFile() {
    CutSpec s = p();
    assertNull(s.name);
    assertNull(s.posa);
    assertFalse(s.append);
    assertNull(s.error);
  }

  @Test public void labelRangeAndName() {
    CutSpec s = p(".ZFIRST", ".ZLAST", "MYBUF", "APPEND", "NX");
    assertNull(s.error, s.error);
    assertEquals(".ZFIRST", s.posa);
    assertEquals(".ZLAST", s.posb);
    assertEquals("MYBUF", s.name);
    assertTrue(s.append);
    assertTrue(s.nxOnly);
  }

  @Test public void numericRange() {
    CutSpec s = p("1", "10", "X");
    assertNull(s.error, s.error);
    assertEquals("1", s.posa);
    assertEquals("10", s.posb);
    assertTrue(s.xOnly);
  }

  @Test public void asciiEbcdicUtf8AreIgnored() {
    CutSpec s = p("ASCII", "EBCDIC", "UTF8");
    assertNull(s.error, s.error);
    assertNull(s.name);
  }

  @Test public void editsetIsIgnored() {
    CutSpec s = p("EDITSET");
    assertNull(s.error, s.error);
    assertNull(s.name);
  }

  @Test public void displayIsRecognisedButTakesNothingElse() {
    CutSpec s = p("DISPLAY");
    assertTrue(s.display);
    assertNull(s.error, s.error);
    assertNotNull(p("DISPLAY", "X").error);
  }

  @Test public void xAndNxConflict() {
    assertNotNull(p("X", "NX").error);
    assertNotNull(p("NX", "X").error);
  }

  @Test public void appendAndReplaceConflict() {
    assertNotNull(p("APPEND", "REPLACE").error);
    assertNotNull(p("REPLACE", "APPEND").error);
  }

  @Test public void singlePositionIsAnError() {
    assertNotNull(p(".ZFIRST").error);
    assertNotNull(p("1").error);
  }

  @Test public void twoNamesAreAnError() {
    assertNotNull(p("A", "B").error);
  }

  @Test public void moreThanTwoPositionsIsAnError() {
    assertNotNull(p("1", "2", "3").error);
  }
}
