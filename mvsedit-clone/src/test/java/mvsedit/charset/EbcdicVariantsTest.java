package mvsedit.charset;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * La classificazione statica degli EBCDIC: 28 base con variante {@code -B},
 * 2 gia' biunivoci, gli altri senza variante.
 */
public class EbcdicVariantsTest {
  private static final String[] NO_VARIANT = {
      "IBM420", "IBM424", "x-IBM875", "IBM-Thai", "IBM290", "x-IBM833"
  };

  private static Integer decode(Charset cs, int b) {
    try {
      CharBuffer out = cs.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(new byte[] { (byte) b }));
      return out.remaining() == 1 ? (int) out.get(0) : null;
    } catch (Exception e) {
      return null;
    }
  }

  private static boolean isTotallyBijective(Charset cs) {
    Set<Integer> chars = new HashSet<>();
    for (int b = 0; b < 256; b++) {
      Integer c = decode(cs, b);
      if (c == null) return false;
      if (!chars.add(c)) return false;
      byte[] back = String.valueOf((char) (int) c).getBytes(cs);
      if (back.length != 1 || (back[0] & 0xFF) != b) return false;
    }
    return chars.size() == 256;
  }

  @Test public void theStaticListsHaveTheExpectedShape() {
    assertEquals(28, EbcdicVariants.BASES.size());
    assertEquals(2, EbcdicVariants.ALREADY_ONE_TO_ONE.size());
    assertTrue(EbcdicVariants.isBase("IBM037"));
    assertTrue(EbcdicVariants.isBase("ibm01140"));
    assertTrue(EbcdicVariants.isBase("X-IBM1025"));
    assertFalse(EbcdicVariants.isBase("IBM1047"));
    assertFalse(EbcdicVariants.isBase("IBM420"));

    assertEquals("IBM037-B", EbcdicVariants.variantName("ibm037"));
    assertEquals("x-IBM1025-B", EbcdicVariants.variantName("X-IBM1025"));
    assertNull(EbcdicVariants.variantName("IBM1047"));
    assertNull(EbcdicVariants.variantName("IBM420"));

    assertEquals("IBM037", EbcdicVariants.baseOfVariant("IBM037-B"));
    assertEquals("x-IBM1025", EbcdicVariants.baseOfVariant("x-IBM1025-b"));
    assertNull(EbcdicVariants.baseOfVariant("IBM1047-B"));
    assertNull(EbcdicVariants.baseOfVariant("IBM420-B"));
    assertNull(EbcdicVariants.baseOfVariant("IBM037"));
  }

  @Test public void groupAIsNotBijectiveAsJavaAndBecomesBijectiveWithTheVariant() {
    for (String baseName : EbcdicVariants.BASES) {
      Charset base = Charset.forName(baseName);
      Charset variant = Charset.forName(baseName + "-B");
      assertFalse(isTotallyBijective(base), "il base deve avere la collisione 0x15/0x25: " + baseName);
      assertTrue(isTotallyBijective(variant), "la variante deve essere biunivoca: " + baseName);
      assertTrue(EbcdicVariants.isVariant(variant.name()), baseName);
      assertEquals(baseName, EbcdicVariants.baseOfVariant(variant.name()), baseName);
    }
  }

  @Test public void groupDIsAlreadyBijectiveAndHasNoVariant() {
    for (String name : EbcdicVariants.ALREADY_ONE_TO_ONE) {
      Charset cs = Charset.forName(name);
      assertTrue(isTotallyBijective(cs), name);
      assertTrue(EbcdicVariants.isAlreadyOneToOne(name), name);
      assertTrue(EbcdicVariants.isOneToOne(name), name);
      assertFalse(EbcdicVariants.isVariant(name), name);
      assertNull(EbcdicVariants.variantName(name), name);
    }
  }

  @Test public void charsetsWithHolesOrExtraCollisionsHaveNoVariant() {
    for (String name : NO_VARIANT) {
      Charset cs = Charset.forName(name);
      assertFalse(isTotallyBijective(cs), name);
      assertFalse(EbcdicVariants.isVariant(name), name);
      assertFalse(EbcdicVariants.isOneToOne(name), name);
      assertNull(EbcdicVariants.variantName(name), name);
    }
  }
}
