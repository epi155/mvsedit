package mvsedit.charset;

import java.nio.charset.Charset;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * I charset di {@code --charset}: qualunque charset single-byte della JVM (la
 * regola del menu Charset Hex), indipendentemente da quelli gia' scelti nel
 * menu e dalla lista di Charset File.
 */
public class FixedCharsetsTest {
  @Test public void theHistoricNamesStillWork() {
    assertEquals(6, FixedCharsets.NAMES.size());
    for (String n : FixedCharsets.NAMES) {
      Charset cs = FixedCharsets.fromName(n);
      assertNotNull(cs, n);
      assertEquals(n, cs.name());
      assertTrue(CharsetRules.isSingleByte(cs), n); // un byte = un carattere
      assertEquals(cs, FixedCharsets.fromName(n.toLowerCase()));
    }
  }

  @Test public void theOneToOneVariantIsAcceptedUnderItsDescriptiveNames() {
    // il nome di un Charset non puo' avere spazi: sulla riga di comando si'
    for (String n : new String[] { "IBM037-B-one-to-one", "IBM037-B one-to-one",
        "ibm037-b   ONE-TO-ONE", "ibm037b" }) {
      Charset cs = FixedCharsets.fromName(n);
      assertNotNull(cs, n);
      assertEquals("IBM037-B", cs.name(), n);
    }
    assertTrue(FixedCharsets.isAllowed("IBM037-B"));
  }

  @Test public void everyVariantAcceptsTheThreeSuffixSpellings() {
    for (String base : EbcdicVariants.BASES) {
      String canonical = base + "-B";
      for (String n : new String[] { canonical, base + "B", base + "_B",
          canonical.toLowerCase(), base.toLowerCase() + "b", base.toLowerCase() + "_b",
          canonical + "-one-to-one", canonical.toLowerCase() + " one-to-one" }) {
        Charset cs = FixedCharsets.fromName(n);
        assertNotNull(cs, n);
        assertEquals(canonical, cs.name(), n);
      }
    }
  }

  @Test public void aVariantSuffixIsRefusedWhenTheBaseHasNoVariant() {
    for (String n : new String[] { "ibm1047b", "ibm1047-b", "ibm1047_b",
        "ibm420b", "ibm420-b", "ibm424b", "ibm875b",
        "ibmthai-b", "ibm290b", "ibm833b" }) {
      assertNull(FixedCharsets.fromName(n), n);
      assertFalse(FixedCharsets.isAllowed(n), n);
    }
  }

  @Test public void latin1IsASynonym() {
    assertEquals(Charset.forName("ISO-8859-1"), FixedCharsets.fromName("latin1"));
    assertEquals(Charset.forName("ISO-8859-1"), FixedCharsets.fromName(" LATIN-1 "));
  }

  @Test public void anySingleByteCharsetIsAccepted() {
    for (String n : new String[] { "IBM500", "IBM850", "CP437", "windows-1252",
        "KOI8-R", "ISO-8859-15", "TIS-620", "x-MacRoman", "US-ASCII" }) {
      Charset cs = FixedCharsets.fromName(n);
      assertNotNull(cs, n);
      assertEquals(Charset.forName(n), cs, n);
      assertTrue(CharsetRules.isSingleByte(cs), n);
    }
  }

  /** Ogni charset offerto dal menu Charset Hex deve essere accettato. */
  @Test public void everyCharsetHexEntryIsAccepted() {
    int n = 0;
    for (CharsetEntry e : CharsetCatalog.entries(CharsetContext.HEX)) {
      Charset cs = FixedCharsets.fromName(e.name());
      assertNotNull(cs, e.name());
      assertEquals(e.name(), cs.name(), e.name());
      n++;
    }
    assertTrue(n > 20, "il contesto HEX dovrebbe offrire molti charset: " + n);
  }

  @Test public void multibyteAndUnknownNamesAreRefused() {
    for (String n : new String[] { "UTF-8", "utf8", "UTF-16", "UTF-32", "GB18030",
        "Big5", "Shift_JIS", "ISO-2022-JP", "NOPE", "", "   ",
        "ibm1047b", "ibm420b", "ibmthai-b", "ibm290b" }) {
      assertNull(FixedCharsets.fromName(n), n);
      assertFalse(FixedCharsets.isAllowed(n), n);
    }
    assertNull(FixedCharsets.fromName(null));
    assertTrue(FixedCharsets.isAllowed("ibm1047"));
  }
}
