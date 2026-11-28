package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The boundary between the real text and the formal padding shown by
 * {@code NULLS ON}: it is the text length, so trailing spaces really stored in
 * the file are not formal.
 */
public class FormalPaddingTest {
  @Test public void theBoundaryIsTheTextLength() {
    assertEquals(7, FormalPadding.start("HELLO  ", 80));
    assertEquals(73, FormalPadding.count("HELLO  ", 80));
    // the two trailing spaces are real: the bullets start after them
    assertFalse(FormalPadding.isFormal("HELLO  ", 6, 80));
    assertTrue(FormalPadding.isFormal("HELLO  ", 7, 80));
    assertTrue(FormalPadding.isFormal("HELLO  ", 79, 80));
    assertFalse(FormalPadding.isFormal("HELLO  ", 80, 80)); // LRECL is the end
  }

  @Test public void anEmptyLineIsAllFormal() {
    assertEquals(0, FormalPadding.start("", 10));
    assertEquals(10, FormalPadding.count("", 10));
    assertEquals(10, FormalPadding.count(null, 10));
    assertTrue(FormalPadding.isFormal("", 0, 10));
  }

  @Test public void aLineAtOrPastLreclHasNoFormalPadding() {
    assertEquals(0, FormalPadding.count("0123456789", 10));
    assertEquals(0, FormalPadding.count("0123456789ABC", 10));
    assertFalse(FormalPadding.isFormal("0123456789ABC", 10, 10));
    assertEquals(0, FormalPadding.count("x", 0));
    assertEquals(0, FormalPadding.count("x", -5));
  }

  @Test public void theVisibleWindowClipsBothEnds() {
    // text 7, LRECL 80, window [10, 20): formal from 10 to 20
    assertEquals(10, FormalPadding.visibleFrom("HELLO  ", 80, 10));
    assertEquals(20, FormalPadding.visibleTo(80, 10, 10));
    // window before the text: nothing formal is visible
    assertEquals(7, FormalPadding.visibleFrom("HELLO  ", 80, 0));
    // window after LRECL: the run stops at LRECL
    assertEquals(80, FormalPadding.visibleTo(80, 75, 20));
    assertEquals(0, FormalPadding.visibleTo(0, 0, 10));
  }

  @Test public void glyphsAreOneBulletPerCell() {
    assertEquals("", FormalPadding.glyphs(0));
    assertEquals("", FormalPadding.glyphs(-3));
    String g = FormalPadding.glyphs(5);
    assertEquals(5, g.length());
    assertEquals("\u2022\u2022\u2022\u2022\u2022", g);
    assertEquals(FormalPadding.GLYPH, g.charAt(0));
  }
}
