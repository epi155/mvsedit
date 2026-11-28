package mvsedit.charset;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Le varianti EBCDIC {@code -B}: ogni byte torna al suo byte, i due byte di
 * controllo non collassano piu' e tutti gli altri restano quelli del base.
 */
public class EbcdicOneToOneTest {
  private static final Charset CS = Charset.forName("IBM037-B");

  private static char decode(Charset cs, int b) {
    return new String(new byte[] { (byte) b }, cs).charAt(0);
  }

  private static int encode(Charset cs, char c) {
    byte[] b = String.valueOf(c).getBytes(cs);
    assertEquals(1, b.length, "un carattere = un byte");
    return b[0] & 0xFF;
  }

  @Test public void theCharsetIsVisibleToTheJvmLikeAnyOther() {
    assertTrue(Charset.isSupported("IBM037-B"), "il provider deve registrarlo");
    assertTrue(Charset.availableCharsets().containsKey("IBM037-B"));
    assertEquals("IBM037-B", Charset.forName("IBM037-B-one-to-one").name(), "alias");
    assertTrue(CS.isRegistered());
    assertTrue(CS.contains(CS));
    assertFalse(CS.contains(Charset.forName("IBM037")));
  }

  @Test public void theLfAndNelBytesAreBijective() {
    // la tabella IBM037 della JVM manda 0x15 e 0x25 entrambi su U+000A
    assertEquals('\n', decode(Charset.forName("IBM037"), 0x15));
    assertEquals('\n', decode(Charset.forName("IBM037"), 0x25));
    // nella variante 0x25 e' LF, 0x15 e' NEL: nessuno dei due si perde
    assertEquals('\n', decode(CS, 0x25));
    assertEquals((char) 0x85, decode(CS, 0x15));
    assertEquals(0x25, encode(CS, '\n'));
    assertEquals(0x15, encode(CS, (char) 0x85));
  }

  @Test public void everyByteComesBackFromItsCharacter() {
    int failures = 0;
    StringBuilder where = new StringBuilder();
    for (int b = 0; b < 256; b++) {
      int back = encode(CS, decode(CS, b));
      if (back != b) {
        failures++;
        if (failures < 4) where.append(String.format("%02X->%02X ", b, back));
      }
    }
    assertEquals(0, failures, "byte che non tornano: " + where);
  }

  @Test public void everythingElseIsTheBaseTable() {
    Charset base = Charset.forName("IBM037");
    StringBuilder diff = new StringBuilder();
    for (int b = 0; b < 256; b++) {
      char a = decode(base, b);
      if (a != decode(CS, b)) diff.append(String.format("%02X ", b));
    }
    assertEquals("15 ", diff.toString(), "l'unico byte che cambia e' 0x15");
    assertEquals('A', decode(CS, 0xC1)); // EBCDIC
    assertEquals(' ', decode(CS, 0x40)); // spazio EBCDIC
    assertEquals(0x40, encode(CS, ' ')); // quindi il padding dei record fissi
  }

  @Test public void everyVariantIsBijectiveAndLooksLikeAnEbcdicCharset() {
    for (String baseName : EbcdicVariants.BASES) {
      Charset base = Charset.forName(baseName);
      Charset variant = Charset.forName(baseName + "-B");
      assertTrue(variant instanceof EbcdicOneToOne, baseName);
      assertEquals(baseName + "-B", variant.name(), baseName);
      assertEquals(baseName, ((EbcdicOneToOne) variant).baseName(), baseName);

      assertTrue(CharsetRules.isSingleByte(variant), baseName);
      assertTrue(CharsetRules.isEbcdic(variant), baseName);
      assertTrue(CharsetRules.selectable(CharsetContext.HEX, variant), baseName);
      assertFalse(CharsetRules.selectable(CharsetContext.FILE, variant), baseName);

      // il base ha LF su entrambi i byte di controllo, la variante li separa
      assertEquals('\n', decode(base, 0x15), baseName);
      assertEquals('\n', decode(base, 0x25), baseName);
      assertEquals('\n', decode(variant, 0x25), baseName);
      assertEquals((char) 0x85, decode(variant, 0x15), baseName);

      for (int b = 0; b < 256; b++) {
        assertEquals(b, encode(variant, decode(variant, b)), baseName + " byte " + b);
        if (b != 0x15) assertEquals(decode(base, b), decode(variant, b),
            baseName + " byte " + b);
      }
    }
  }

  @Test public void twoVariantsAreNotTheSameCharset() {
    Charset ibm037 = Charset.forName("IBM037-B");
    Charset ibm273 = Charset.forName("IBM273-B");
    assertFalse(ibm037.contains(ibm273));
    assertFalse(ibm273.contains(ibm037));
    assertTrue(ibm037.contains(ibm037));
  }

  @Test public void theRulesSeeAnEbcdicSingleByteCharset() {
    assertTrue(CharsetRules.isSingleByte(CS));
    assertTrue(CharsetRules.isEbcdic(CS));
    assertTrue(CharsetRules.selectable(CharsetContext.HEX, CS), "offerto in Charset Hex");
    assertFalse(CharsetRules.selectable(CharsetContext.FILE, CS), "EBCDIC: mai in Charset File");
    // nel catalogo finisce nella famiglia EBCDIC, con la descrizione del base
    CharsetEntry e = CharsetCatalog.all().stream()
        .filter(x -> CS.name().equals(x.name())).findFirst().orElse(null);
    assertNotNull(e, "IBM037-B deve essere nel catalogo");
    assertEquals(CharsetFamily.EBCDIC, e.family());
    assertEquals("EBCDIC US-Canada", CharsetCatalog.describe(CS.name()));
  }

  @Test public void unknownCharactersStayUnmappable() {
    // U+0100 non esiste in IBM037: l'encoder lo segnala invece di inventarlo
    java.nio.charset.CharsetEncoder enc =
        CS.newEncoder().onUnmappableCharacter(CodingErrorAction.REPORT);
    assertFalse(enc.canEncode((char) 0x0100));
    assertTrue(enc.canEncode((char) 0x85), "NEL invece si'");
  }

  @Test public void aTextLineWithLfAndNelIsReadAndWrittenAsItWas() throws Exception {
    byte[] raw = { (byte) 0xC1, (byte) 0x25, (byte) 0x15, (byte) 0xC2 };
    String text = new String(raw, CS);
    assertEquals("A\n\u0085B", text);
    assertArrayEquals(raw, text.getBytes(CS));
    // con la tabella standard entrambi i byte finirebbero su 0x15
    assertArrayEquals(new byte[] { (byte) 0xC1, (byte) 0x15, (byte) 0x15, (byte) 0xC2 },
        new String(new byte[] { (byte) 0xC1, (byte) 0x25, (byte) 0x25, (byte) 0xC2 },
            Charset.forName("IBM037")).getBytes(Charset.forName("IBM037")));
    // il decoder lavora byte per byte, senza sorprese sui buffer
    CharBuffer out = CS.newDecoder().decode(ByteBuffer.wrap(raw));
    assertEquals(4, out.remaining());
  }
}
