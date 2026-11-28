package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Etichetta del tab: max 20 caratteri, oltre
 * {@code left(10) + "…" + right(9)} (U+2026), taglio per code point, e
 * {@code noname} per un buffer senza file.
 */
public class TabLabelTest {
  @Test public void aMissingFileIsNoname() {
    assertEquals("noname", TabLabel.of(null));
    assertEquals("noname", TabLabel.of(""));
    assertEquals("noname", TabLabel.of("   "));
    assertEquals("noname", TabLabel.of("UNNAMED"));
    assertEquals("noname", TabLabel.NONAME);
  }

  @Test public void fullNameIsNotTruncated() {
    assertEquals("AWIXMP.cbl", TabLabel.fullName("AWIXMP.cbl"));
    String name = "a-very-long-dataset-name-with-many-characters.cbl";
    assertEquals(name, TabLabel.fullName(name));
    assertEquals("noname", TabLabel.fullName(null));
    assertEquals("noname", TabLabel.fullName("UNNAMED"));
  }

  @Test public void shortNamesStayIntact() {
    assertEquals("btpall1.cbl", TabLabel.of("btpall1.cbl"));
    assertEquals("a", TabLabel.of("a"));
    String twenty = "01234567890123456789"; // 20 caratteri esatti
    assertEquals(20, twenty.length());
    assertEquals(twenty, TabLabel.of(twenty));
  }

  @Test public void overTwentyIsTenPlusEllipsisPlusNine() {
    String name = "abcdefghijklmnopqrstuvwxyz"; // 26
    String label = TabLabel.of(name);
    assertEquals("abcdefghij…rstuvwxyz", label);
    assertEquals(20, label.length());
    assertEquals(10, label.indexOf(TabLabel.ELLIPSIS));
    assertEquals(TabLabel.ELLIPSIS, label.charAt(10));
    assertEquals(9, label.length() - 11);
  }

  @Test public void aLongCobolNameKeepsBothEnds() {
    String name = "BPTPG130.BAS0.TPGEG130.cbl"; // 26
    String label = TabLabel.of(name);
    assertEquals(20, label.length());
    assertTrue(label.startsWith("BPTPG130.B"), label);
    assertTrue(label.endsWith("EG130.cbl"), label);
    assertTrue(label.contains("\u2026"), label);
  }

  @Test public void theEllipsisIsU2026() {
    assertEquals('\u2026', TabLabel.ELLIPSIS);
  }

  @Test public void theCutIsByCodePointNeverInsideASurrogatePair() {
    String emoji = "😀"; // 2 char, 1 code point
    String name = emoji.repeat(30);
    String label = TabLabel.shorten(name, 20);
    assertEquals(20, label.codePointCount(0, label.length()));
    assertEquals(39, label.length()); // 19 emoji (38 char) + ellissi
    assertFalse(Character.isLowSurrogate(label.charAt(0)), "mai un low surrogate in testa");
    // nessuna coppia spezzata: ogni surrogate high e' seguita dal low
    for (int i = 0; i < label.length(); i++) {
      char c = label.charAt(i);
      if (Character.isHighSurrogate(c)) {
        assertTrue(i + 1 < label.length() && Character.isLowSurrogate(label.charAt(i + 1)));
      }
    }
  }

  @Test public void theLimitIsAParameter() {
    assertEquals("abcd…ghij", TabLabel.shorten("abcdefghij", 9));
    assertEquals("abcdefghij", TabLabel.shorten("abcdefghij", 10));
    assertEquals("…", TabLabel.shorten("abcdefghij", 1));
    assertEquals("", TabLabel.shorten("abcdefghij", 0));
    assertEquals("", TabLabel.shorten(null, 20));
  }
}
