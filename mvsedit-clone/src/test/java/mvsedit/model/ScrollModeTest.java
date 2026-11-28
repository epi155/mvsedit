package mvsedit.model;

import org.junit.jupiter.api.Test;

import static mvsedit.model.ScrollMode.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

public class ScrollModeTest {
  @Test public void strictFullNames() {
    assertEquals(CSR, ScrollMode.parseStrict("CSR").getKind());
    assertEquals(PAGE, ScrollMode.parseStrict("page").getKind());
    assertEquals(HALF, ScrollMode.parseStrict(" Half ").getKind());
    assertEquals(DATA, ScrollMode.parseStrict("DATA").getKind());
    assertEquals(MAX, ScrollMode.parseStrict("MAX").getKind());
  }

  @Test public void strictUniquePrefixes() {
    assertEquals(PAGE, ScrollMode.parseStrict("P").getKind());
    assertEquals(PAGE, ScrollMode.parseStrict("PA").getKind());
    assertEquals(PAGE, ScrollMode.parseStrict("PAG").getKind());
    assertEquals(CSR, ScrollMode.parseStrict("C").getKind());
    assertEquals(CSR, ScrollMode.parseStrict("CS").getKind());
    assertEquals(HALF, ScrollMode.parseStrict("H").getKind());
    assertEquals(HALF, ScrollMode.parseStrict("HA").getKind());
    assertEquals(HALF, ScrollMode.parseStrict("HAL").getKind());
    assertEquals(DATA, ScrollMode.parseStrict("D").getKind());
    assertEquals(DATA, ScrollMode.parseStrict("DAT").getKind());
    assertEquals(MAX, ScrollMode.parseStrict("M").getKind());
    assertEquals(MAX, ScrollMode.parseStrict("MA").getKind());
  }

  @Test public void strictAliasesNumbersAndEmpty() {
    assertEquals(CSR, ScrollMode.parseStrict("").getKind());
    assertEquals(CSR, ScrollMode.parseStrict("CRS").getKind());
    assertEquals(CSR, ScrollMode.parseStrict("CURSOR").getKind());
    assertEquals(CSR, ScrollMode.parseStrict("CURS").getKind()); // 4-char field limit
    assertEquals(7, ScrollMode.parseStrict("7").getFixed());
    assertEquals(FIXED, ScrollMode.parseStrict("7").getKind());
    assertEquals(1, ScrollMode.parseStrict("0").getFixed()); // clamped
  }

  @Test public void completeExpandsPartialsAndKeepsTheCanonicalValue() {
    assertEquals("PAGE", ScrollMode.complete("P"));
    assertEquals("PAGE", ScrollMode.complete("pag"));
    assertEquals("CSR", ScrollMode.complete("C"));
    assertEquals("HALF", ScrollMode.complete("H"));
    assertEquals("DATA", ScrollMode.complete("D"));
    assertEquals("MAX", ScrollMode.complete("M"));
    assertEquals("CSR", ScrollMode.complete(""));
    assertEquals("7", ScrollMode.complete("7"));
    assertEquals("1", ScrollMode.complete("0")); // clamped, canonical
    assertNull(ScrollMode.complete("garbage"));
    assertNull(ScrollMode.complete(null));
  }

  @Test public void strictRejectsGarbage() {
    for (String s : new String[] {"X", "PAZ", "CSRX", "HALF1", "PAGEX", "S", "12A"}) {
      assertThrows(IllegalArgumentException.class, () -> ScrollMode.parseStrict(s), s);
    }
    assertThrows(IllegalArgumentException.class, () -> ScrollMode.parseStrict(null));
  }

  @Test public void lenientKeepsLegacyFallback() {
    assertEquals(CSR, ScrollMode.parse("garbage").getKind()); // old callers never throw
    assertEquals(PAGE, ScrollMode.parse("P").getKind()); // partials expand here too
    assertEquals("HALF", ScrollMode.parse("H").toString());
  }
}
