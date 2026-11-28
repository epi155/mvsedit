package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Control characters are painted as U+25A1 and nothing else changes: the
 * mapping is one character to one character (columns, cursor, selections and
 * FIND marks keep their cells) and only the painted text is substituted.
 */
public class CtrlGlyphsTest {
  @Test public void everyCharacterOfTheListIsSubstituted() {
    for (char c = 0x00; c <= 0x1F; c++) {
      assertTrue(CtrlGlyphs.isControl(c), "C0 " + (int) c);
      assertEquals(CtrlGlyphs.GLYPH, CtrlGlyphs.display(c), "C0 " + (int) c);
    }
    assertTrue(CtrlGlyphs.isControl((char) 0x7F)); // DEL
    assertEquals(CtrlGlyphs.GLYPH, CtrlGlyphs.display((char) 0x7F));
    for (char c = 0x80; c <= 0x9F; c++) {
      assertTrue(CtrlGlyphs.isControl(c), "C1 " + (int) c);
      assertEquals(CtrlGlyphs.GLYPH, CtrlGlyphs.display(c), "C1 " + (int) c);
    }
    assertTrue(CtrlGlyphs.isControl((char) 0xAD)); // soft hyphen
    assertEquals(CtrlGlyphs.GLYPH, CtrlGlyphs.display((char) 0xAD));
  }

  @Test public void realGlyphsAreLeftAlone() {
    for (char c : new char[] {' ', 'A', 'z', '0', '\u00A0', '\u00AE', '\u00E0', '\u20AC',
        '\u25A1', '\uFFFD', '\u00A1'}) {
      assertFalse(CtrlGlyphs.isControl(c), "char " + (int) c);
      assertEquals(c, CtrlGlyphs.display(c));
    }
    // just outside the substituted ranges
    assertFalse(CtrlGlyphs.isControl((char) 0x20));
    assertFalse(CtrlGlyphs.isControl((char) 0x7E));
    assertFalse(CtrlGlyphs.isControl((char) 0xA0));
    assertFalse(CtrlGlyphs.isControl((char) 0xAE)); // registered sign, not the soft hyphen
  }

  @Test public void onlyTheControlCharactersChangeAndTheLengthIsTheSame() {
    String raw = "A\u0001B\u0085C\u007FD";
    String shown = CtrlGlyphs.display(raw);
    assertEquals(raw.length(), shown.length());
    assertEquals("A" + CtrlGlyphs.GLYPH + "B" + CtrlGlyphs.GLYPH + "C"
        + CtrlGlyphs.GLYPH + "D", shown);
    assertEquals(raw, "A\u0001B\u0085C\u007FD"); // the input is never modified
  }

  @Test public void aCleanLineIsReturnedAsItIs() {
    String clean = "PROGRAM-ID. TEST.";
    assertSame(clean, CtrlGlyphs.display(clean)); // no copy on the paint path
    assertSame("", CtrlGlyphs.display(""));
    assertEquals("", CtrlGlyphs.display(null));
  }

  @Test public void surrogatePairsAndAccentsSurvive() {
    String s = "\uD83D\uDE00 \u00E0\u00E8 \uD83C\uDFC6"; // emoji + accents
    assertSame(s, CtrlGlyphs.display(s));
    String mapped = CtrlGlyphs.display("\u0000" + s);
    assertEquals(s.length() + 1, mapped.length()); // one cell in, one cell out
    assertEquals(CtrlGlyphs.GLYPH + s, mapped);
  }

  @Test public void aUnicodeSupplementaryControlIsNotTouched() {
    // U+E0001 (language tag) lives outside the BMP: only char-by-char ranges count
    String tag = "\uDB40\uDC41";
    assertSame(tag, CtrlGlyphs.display(tag));
  }

  /**
   * La variante a finestra controlla solo le colonne visibili: su una riga da
   * MB (un bundle js/css minimizzato) il repaint non paga piu' una passata
   * intera. Gli indici restano assoluti e, se la finestra e' pulita, la
   * stringa e' la stessa istanza.
   */
  @Test public void theWindowVariantOnlyLooksAtTheVisibleColumns() {
    String raw = "A\u0001B"; // controllo in colonna 1 (fuori da una finestra che parte dopo)
    String s = "x".repeat(1_000_000) + "\u0000" + "y".repeat(10);
    // finestra sulle sole 'x': niente sostituzione, nessuna copia
    assertSame(s, CtrlGlyphs.display(s, 0, 72));
    assertSame(s, CtrlGlyphs.display(s, 500_000, 500_072));
    // finestra che contiene il controllo: sostituzione (indici assoluti)
    String shown = CtrlGlyphs.display(s, 999_990, 999_990 + 72);
    assertEquals(s.length(), shown.length());
    assertEquals(CtrlGlyphs.GLYPH, shown.charAt(1_000_000));
    assertEquals('y', shown.charAt(1_000_001));
    // bordi fuori range e stringa nulla
    assertEquals("", CtrlGlyphs.display(null, 0, 72));
    assertSame("abc", CtrlGlyphs.display("abc", 10, 30)); // finestra oltre la fine
    assertSame("abc", CtrlGlyphs.display("abc", -5, 0));  // finestra vuota
    assertSame(raw, CtrlGlyphs.display(raw, 2, 3));       // il controllo e' fuori
    assertEquals(CtrlGlyphs.GLYPH + "B", CtrlGlyphs.display(raw, 0, 3).substring(1));
  }
}
