package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** Byte collation keys built with the Charset Hex (single-byte). */
public class SortKeyTest {
  private final Charset latin1 = StandardCharsets.ISO_8859_1;
  private final Charset ebcdic = Charset.forName("IBM037");

  @Test public void digitsAndLettersFollowTheCharsetBytes() {
    int[] zero = SortKey.encode("0", latin1);
    int[] a = SortKey.encode("A", latin1);
    assertArrayEquals(new int[] {0x30}, zero);
    assertArrayEquals(new int[] {0x41}, a);
    assertTrue(SortKey.compare(zero, a) < 0);

    int[] ez = SortKey.encode("0", ebcdic);
    int[] ea = SortKey.encode("A", ebcdic);
    assertArrayEquals(new int[] {0xF0}, ez);
    assertArrayEquals(new int[] {0xC1}, ea);
    assertTrue(SortKey.compare(ea, ez) < 0, "EBCDIC: A before 0");
  }

  @Test public void comparisonIsLexicographicAndSignedByteSafe() {
    int[] a = SortKey.encode("A", latin1);
    int[] b = SortKey.encode("AB", latin1);
    assertTrue(SortKey.compare(a, b) < 0); // prefix wins
    assertTrue(SortKey.compare(b, a) > 0);
    assertEquals(0, SortKey.compare(b, b));
    // unsigned: 0xFF is the largest byte, not -1
    int[] high = SortKey.encode("\u00FF", latin1);
    assertArrayEquals(new int[] {0xFF}, high);
    assertTrue(SortKey.compare(a, high) < 0);
  }

  @Test public void fieldsAreClippedToTheTextLikeTheOldComparison() {
    assertArrayEquals(SortKey.encode("BB", latin1), SortKey.of("xxBB", 3, 4, latin1));
    assertArrayEquals(SortKey.encode("B", latin1), SortKey.of("AB", 2, 99, latin1));
    assertArrayEquals(new int[0], SortKey.of("AB", 5, 6, latin1));
    assertArrayEquals(new int[0], SortKey.of(null, 1, 80, latin1));
  }

  @Test public void anUnmappableCharacterUsesASentinelAboveEveryByte() {
    int[] euro = SortKey.encode("\u20AC", latin1); // € has no ISO-8859-1 byte
    assertEquals(1, euro.length);
    assertEquals(SortKey.UNMAPPABLE + 0x20AC, euro[0]);
    assertTrue(euro[0] > 0xFF);
    int[] maxByte = SortKey.encode("\u00FF", latin1);
    assertTrue(SortKey.compare(maxByte, euro) < 0,
        "every representable byte precedes an unmappable character");
  }

  @Test public void differentUnmappableCharactersKeepTheirCodePointOrder() {
    int[] euro = SortKey.encode("\u20AC", latin1);
    int[] emoji = SortKey.encode("\uD83D\uDE00", latin1); // U+1F600, one code point
    assertEquals(1, emoji.length);
    assertEquals(SortKey.UNMAPPABLE + 0x1F600, emoji[0]);
    assertTrue(SortKey.compare(euro, emoji) < 0);
  }

  @Test public void aMixedFieldKeepsMappedBytesAndSentinelsInPlace() {
    int[] key = SortKey.encode("A\u20ACB", latin1);
    assertArrayEquals(new int[] {0x41, SortKey.UNMAPPABLE + 0x20AC, 0x42}, key);
  }
}
