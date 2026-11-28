package mvsedit.charset;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Catalogo: famiglie, filtri per contesto, descrizioni e ordine. */
public class CharsetCatalogTest {
  private static CharsetEntry entry(String name) {
    for (CharsetEntry e : CharsetCatalog.all()) if (e.name().equals(name)) return e;
    return null;
  }

  @Test public void catalogHasUniqueCanonicalNames() {
    List<CharsetEntry> all = CharsetCatalog.all();
    assertEquals(Charset.availableCharsets().size(), all.size());
    Set<String> names = new HashSet<>();
    for (CharsetEntry e : all) assertTrue(names.add(e.name()), "duplicato: " + e.name());
  }

  @Test public void hexListIsSingleByteOnly() {
    List<CharsetEntry> hex = CharsetCatalog.entries(CharsetContext.HEX);
    assertFalse(hex.isEmpty());
    for (CharsetEntry e : hex)
      assertTrue(CharsetRules.isSingleByte(Charset.forName(e.name())), e.name());
    // i default e i piu' usati ci sono
    for (String n : List.of("ISO-8859-1", "IBM037", "IBM280", "IBM1047", "windows-1252", "IBM437"))
      assertTrue(hex.contains(new CharsetEntry(n, "", null)), n);
    // il multibyte non compare piu' nel menu Hex
    assertFalse(hex.contains(new CharsetEntry("UTF-8", "", null)));
  }

  @Test public void fileListHasNoEbcdicAndNoUtf16() {
    List<CharsetEntry> file = CharsetCatalog.entries(CharsetContext.FILE);
    assertFalse(file.isEmpty());
    for (CharsetEntry e : file) {
      Charset cs = Charset.forName(e.name());
      assertFalse(CharsetRules.isEbcdic(cs), "EBCDIC in Charset File: " + e.name());
      assertTrue(CharsetRules.isLineSafe(cs), "terminatori non ASCII: " + e.name());
      assertFalse(CharsetRules.isStateful(cs), "charset con stato: " + e.name());
    }
    for (String n : List.of("UTF-8", "ISO-8859-1", "windows-1252", "IBM437", "Big5", "EUC-JP"))
      assertTrue(file.contains(new CharsetEntry(n, "", null)), n);
    for (String n : List.of("IBM037", "UTF-16", "UTF-16LE", "UTF-32", "ISO-2022-JP", "x-JISAutoDetect"))
      assertFalse(file.contains(new CharsetEntry(n, "", null)), n);
  }

  @Test public void familiesFollowTheContext() {
    List<String> hex = labels(CharsetCatalog.families(CharsetContext.HEX));
    assertTrue(hex.contains("ISO"));
    assertTrue(hex.contains("DOS"));
    assertTrue(hex.contains("EBCDIC"));
    assertTrue(hex.contains("WINDOWS"));
    assertTrue(hex.contains("MAC"));
    assertFalse(hex.contains("UNICODE"), "nessun charset UNICODE e' single-byte");

    List<String> file = labels(CharsetCatalog.families(CharsetContext.FILE));
    assertTrue(file.contains("UNICODE"));
    assertTrue(file.contains("ISO"));
    assertTrue(file.contains("DOS"));
    assertTrue(file.contains("WINDOWS"));
    assertTrue(file.contains("MAC"));
    assertFalse(file.contains("EBCDIC"), "Charset File non offre EBCDIC");

    // dentro l'albero le famiglie restano nell'ordine dichiarato
    assertEquals("UNICODE", file.get(0));
    assertEquals("ISO", file.get(1));
  }

  @Test public void dosAndEbcdicAreDifferentFamilies() {
    assertEquals(CharsetFamily.DOS, entry("IBM437").family());
    assertEquals(CharsetFamily.DOS, entry("IBM850").family());
    assertEquals(CharsetFamily.EBCDIC, entry("IBM037").family());
    assertEquals(CharsetFamily.EBCDIC, entry("IBM01144").family());
    assertEquals(CharsetFamily.ISO, entry("ISO-8859-1").family());
    assertEquals(CharsetFamily.WINDOWS, entry("windows-1252").family());
    assertEquals(CharsetFamily.MAC, entry("x-MacRoman").family());
    assertEquals(CharsetFamily.UNICODE, entry("UTF-8").family());
    assertEquals(CharsetFamily.ASIA, entry("Big5").family());
  }

  @Test public void descriptionsOnlyForTheCommonOnes() {
    assertEquals("Western European", CharsetCatalog.describe("ISO-8859-1"));
    assertEquals("Central European", CharsetCatalog.describe("windows-1250"));
    assertEquals("OEM United States", CharsetCatalog.describe("IBM437"));
    assertEquals("EBCDIC Italy", CharsetCatalog.describe("IBM280"));
    assertEquals("", CharsetCatalog.describe("x-MacDingbat"), "non curata: resta il solo codice");
    assertEquals("", CharsetCatalog.describe("nope"));
    // un alias vale come il nome canonico
    assertEquals("Western European", CharsetCatalog.describe("latin1"));
  }

  @Test public void variantsInheritTheDescriptionOfTheBase() {
    assertEquals("EBCDIC US-Canada", CharsetCatalog.describe("IBM037-B"));
    assertEquals("EBCDIC US-Canada (Euro)", CharsetCatalog.describe("IBM01140-B"));
    assertEquals("", CharsetCatalog.describe("x-IBM1025-B"),
        "il base non ha una descrizione curata");
    // nessun suffisso aggiunto: la stessa descrizione del base
    assertEquals(CharsetCatalog.describe("IBM037"), CharsetCatalog.describe("IBM037-B"));
  }

  @Test public void theTreeFiltersFollowTheTwoCheckboxes() {
    // I conteggi sono quelli degli EBCDIC single-byte del contesto Hex.
    assertEquals(28, ebcdicNames(false, false).size());
    assertEquals(36, ebcdicNames(true, false).size());
    assertEquals(24, ebcdicNames(false, true).size());
    assertEquals(30, ebcdicNames(true, true).size());

    List<String> legacyOff = ebcdicNames(false, false);
    assertTrue(legacyOff.contains("IBM037"));
    assertTrue(legacyOff.contains("IBM420"), "B resta con biunivoci spento");
    assertTrue(legacyOff.contains("IBM290"), "E resta con biunivoci spento");
    assertTrue(legacyOff.contains("IBM1047"));
    assertFalse(legacyOff.contains("IBM037-B"), "nessuna variante -B");
    assertFalse(legacyOff.contains("x-IBM1025"));
    assertFalse(legacyOff.contains("x-IBM1097"));

    List<String> legacyOn = ebcdicNames(true, false);
    assertTrue(legacyOn.contains("x-IBM1025"));
    assertTrue(legacyOn.contains("x-IBM1097"));
    assertTrue(legacyOn.contains("x-IBM833"));
    assertFalse(legacyOn.contains("x-IBM1025-B"));

    List<String> oneToOneOff = ebcdicNames(false, true);
    assertTrue(oneToOneOff.contains("IBM037-B"));
    assertTrue(oneToOneOff.contains("IBM1047"));
    assertFalse(oneToOneOff.contains("IBM037"));
    assertFalse(oneToOneOff.contains("IBM420"));
    assertFalse(oneToOneOff.contains("IBM290"));
    assertFalse(oneToOneOff.contains("x-IBM1025-B"));
    assertFalse(oneToOneOff.contains("x-IBM1097"));

    List<String> oneToOneOn = ebcdicNames(true, true);
    assertTrue(oneToOneOn.contains("IBM037-B"));
    assertTrue(oneToOneOn.contains("x-IBM1025-B"));
    assertTrue(oneToOneOn.contains("IBM1047"));
    assertTrue(oneToOneOn.contains("x-IBM1097"));
    assertFalse(oneToOneOn.contains("IBM037"));
    assertFalse(oneToOneOn.contains("IBM420"));
    assertFalse(oneToOneOn.contains("IBM290"));

    assertNoDuplicates(legacyOff);
    assertNoDuplicates(legacyOn);
    assertNoDuplicates(oneToOneOff);
    assertNoDuplicates(oneToOneOn);
  }

  @Test public void legacyVariantsCanBeHidden() {
    // il default della casella nel popup: varianti x-* nascoste
    List<CharsetEntry> clean = CharsetCatalog.entries(CharsetContext.FILE, false);
    for (CharsetEntry e : clean) assertFalse(CharsetCatalog.isLegacyVariant(e), e.name());
    assertTrue(clean.contains(new CharsetEntry("UTF-8", "", null)));
    assertTrue(clean.contains(new CharsetEntry("windows-1252", "", null)));
    assertFalse(clean.contains(new CharsetEntry("x-windows-950", "", null)));
    assertFalse(clean.contains(new CharsetEntry("x-IBM943", "", null)));
    // i Mac esistono solo con il prefisso x-: restano sempre visibili
    assertTrue(clean.contains(new CharsetEntry("x-MacRoman", "", null)));
    assertFalse(CharsetCatalog.isLegacyVariant(entry("x-MacRoman")));
    assertTrue(CharsetCatalog.isLegacyVariant(entry("x-windows-950")));
    assertTrue(CharsetCatalog.isLegacyVariant(entry("x-ISO-2022-CN-GB")));
    // con la casella accesa tornano tutte
    assertEquals(CharsetCatalog.entries(CharsetContext.FILE).size(),
        CharsetCatalog.entries(CharsetContext.FILE, true).size());
    assertTrue(CharsetCatalog.entries(CharsetContext.FILE, true)
        .contains(new CharsetEntry("x-windows-950", "", null)));
    // e le famiglie vuote spariscono comunque
    for (CharsetCatalog.Family f : CharsetCatalog.families(CharsetContext.HEX, false))
      assertFalse(f.entries().isEmpty(), f.label());
  }

  @Test public void numbersSortAsNumbers() {
    List<String> iso = new ArrayList<>();
    for (CharsetEntry e : CharsetCatalog.families(CharsetContext.HEX).stream()
        .filter(f -> f.family() == CharsetFamily.ISO).findFirst().orElseThrow().entries())
      iso.add(e.name());
    assertTrue(iso.indexOf("ISO-8859-2") < iso.indexOf("ISO-8859-13"), iso.toString());
    assertTrue(CharsetCatalog.compareNames("IBM850", "IBM01140") < 0);
    assertTrue(CharsetCatalog.compareNames("IBM437", "IBM850") < 0);
  }

  @Test public void labelPadsTheDescription() {
    CharsetEntry bare = entry("x-MacDingbat"); // nessuna descrizione curata: solo il codice
    assertEquals("x-MacDingbat", bare.label());
    CharsetEntry iso = entry("ISO-8859-1");
    assertTrue(iso.label().startsWith("ISO-8859-1   "));
    assertTrue(iso.label().endsWith("Western European"));
    assertEquals(iso.label(), iso.toString());
  }

  private static List<String> labels(List<CharsetCatalog.Family> families) {
    List<String> out = new ArrayList<>();
    for (CharsetCatalog.Family f : families) out.add(f.label());
    return out;
  }

  private static List<String> ebcdicNames(boolean showLegacy, boolean showOneToOne) {
    List<String> out = new ArrayList<>();
    for (CharsetEntry e : CharsetCatalog.treeEntries(
        CharsetContext.HEX, showLegacy, showOneToOne))
      if (e.family() == CharsetFamily.EBCDIC) out.add(e.name());
    return out;
  }

  private static void assertNoDuplicates(List<String> names) {
    assertEquals(names.size(), new HashSet<>(names).size(), names.toString());
  }
}
