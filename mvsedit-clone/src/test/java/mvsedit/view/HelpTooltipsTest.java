package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Tooltip localizzati sulla sintassi SORT della pagina delle estensioni. */
public class HelpTooltipsTest {
  private static final Locale EN = Locale.ENGLISH;
  private static final Locale IT = Locale.ITALIAN;

  private static final Map<String, String> EXPECTED = new LinkedHashMap<>();
  static {
    EXPECTED.put("INCLUDE", "help.extensions.tip.include");
    EXPECTED.put("OMIT", "help.extensions.tip.omit");
    EXPECTED.put("INREC", "help.extensions.tip.inrec");
    EXPECTED.put("OUTREC", "help.extensions.tip.outrec");
    EXPECTED.put("UNIQUE", "help.extensions.tip.unique");
    EXPECTED.put("FIRSTDUP", "help.extensions.tip.firstdup");
    EXPECTED.put("LASTDUP", "help.extensions.tip.lastdup");
    EXPECTED.put("ALLDUPS", "help.extensions.tip.alldups");
    EXPECTED.put("NODUPS", "help.extensions.tip.nodups");
  }

  @Test public void everyKeywordInTheSyntaxBlockHasItsTooltip() {
    for (Locale locale : new Locale[] { EN, IT }) {
      String body = HelpText.extensionsBody(locale);
      for (Map.Entry<String, String> e : EXPECTED.entrySet()) {
        int at = body.indexOf(e.getKey());
        assertTrue(at >= 0, e.getKey() + " missing in " + locale);
        assertEquals(e.getValue(), HelpTooltips.keyAt(body, at), e.getKey());
        int mid = at + e.getKey().length() - 1;
        assertEquals(e.getValue(), HelpTooltips.keyAt(body, mid), e.getKey());
        assertNotNull(HelpTooltips.textAt(body, at, locale), e.getKey());
      }
    }
  }

  @Test public void theTooltipTextsAreLocalized() {
    String en = HelpText.extensionsBody(EN);
    String it = HelpText.extensionsBody(IT);
    for (Map.Entry<String, String> e : EXPECTED.entrySet()) {
      String a = HelpTooltips.textAt(en, en.indexOf(e.getKey()), EN);
      String b = HelpTooltips.textAt(it, it.indexOf(e.getKey()), IT);
      assertNotNull(a, e.getKey());
      assertNotNull(b, e.getKey());
      assertNotEquals(a, b, e.getKey());
      assertEquals(a, HelpTooltips.textAt(en, en.indexOf(e.getKey()), EN));
    }
    assertTrue(HelpTooltips.textAt(en, en.indexOf("INCLUDE"), EN).contains("INCLUDE"));
    assertTrue(HelpTooltips.textAt(it, it.indexOf("NODUPS"), IT).contains("NODUPS"));
  }

  @Test public void proseOutsideTheSyntaxBlockHasNoTooltip() {
    String prose = "INCLUDE(...) in prose\n\nSORT [INCLUDE(cond)]\n\nOMIT prose after block\n";
    assertNull(HelpTooltips.keyAt(prose, 0));
    assertNull(HelpTooltips.keyAt(prose, prose.indexOf("OMIT")));
    int inBlock = prose.indexOf("INCLUDE", prose.indexOf("SORT"));
    assertNotNull(HelpTooltips.keyAt(prose, inBlock + 6));
  }

  @Test public void invalidInputsAndPositionsHaveNoTooltip() {
    assertNull(HelpTooltips.keyAt(null, 0));
    String body = HelpText.extensionsBody(EN);
    assertNull(HelpTooltips.keyAt(body, -1));
    assertNull(HelpTooltips.keyAt(body, body.length()));
    assertNull(HelpTooltips.keyAt(body, 0)); // "CLONE EXTENSIONS..." header
    assertNull(HelpTooltips.textAt(body, 0, EN));
  }
}
