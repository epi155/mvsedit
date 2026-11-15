package mvsedit.view;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * L'indicatore riga/colonna della status bar: posizione vera sul file, formato
 * {@code %d/%d} senza zeri in testa, migliaia separate secondo la locale di
 * sistema (italiano {@code 1.234}, inglese {@code 1,234}), {@code —/—} fuori
 * dal testo del file.
 */
public class PosReadoutTest {
  private static final String DASH = "\u2014"; // em dash

  @Test public void outsideTheFileTheReadoutIsDashSlashDash() {
    for (PosReadout.Area a : new PosReadout.Area[] {
        PosReadout.Area.TITLE, PosReadout.Area.COMMAND, PosReadout.Area.MARKER,
        PosReadout.Area.RULER, PosReadout.Area.BNDS, PosReadout.Area.PLACE, null }) {
      assertEquals(DASH + "/" + DASH, PosReadout.of(a, 42, 7), "area " + a);
    }
  }

  @Test public void thePrefixAndTheSeparatorKnowTheRowButNotTheColumn() {
    assertEquals("42/" + DASH, PosReadout.of(PosReadout.Area.PREFIX, 42, 7));
    assertEquals("42/" + DASH, PosReadout.of(PosReadout.Area.SEPARATOR, 42, 7));
  }

  @Test public void theFileTextKnowsBoth() {
    assertEquals("42/7", PosReadout.of(PosReadout.Area.TEXT, 42, 7));
    assertEquals("1/1", PosReadout.of(PosReadout.Area.TEXT, 1, 1));
  }

  @Test public void noLeadingZerosAndNoSixDigitTruncation() {
    // il prefisso mostra 6 cifre (e tronca): l'indicatore no
    assertEquals("7/3", PosReadout.of(PosReadout.Area.TEXT, 7, 3));
    // tutte le cifre restano, raggruppate secondo la locale (mai troncate a 6)
    String big = PosReadout.grouped(1_234_567);
    assertEquals(big + "/72", PosReadout.of(PosReadout.Area.TEXT, 1_234_567, 72));
    assertEquals(7, big.replaceAll("\\D", "").length());
    assertEquals(PosReadout.grouped(99_999_999) + "/" + DASH,
        PosReadout.of(PosReadout.Area.PREFIX, 99_999_999, 1));
  }

  /** Il separatore delle migliaia e' quello della locale di SISTEMA: in
   *  italiano il punto, in inglese la virgola (e sotto il migliaio niente). */
  @Test public void thousandsFollowTheSystemLocale() {
    Locale old = Locale.getDefault();
    try {
      Locale.setDefault(Locale.ITALY);
      assertEquals("1.234.567/5.678", PosReadout.of(PosReadout.Area.TEXT, 1_234_567, 5_678));
      assertEquals("1.234/" + DASH, PosReadout.of(PosReadout.Area.PREFIX, 1_234, 7));
      assertEquals("999/999", PosReadout.of(PosReadout.Area.TEXT, 999, 999));

      Locale.setDefault(Locale.US);
      assertEquals("1,234,567/5,678", PosReadout.of(PosReadout.Area.TEXT, 1_234_567, 5_678));
      assertEquals("1,234/" + DASH, PosReadout.of(PosReadout.Area.PREFIX, 1_234, 7));
      assertEquals("999/999", PosReadout.of(PosReadout.Area.TEXT, 999, 999));
    } finally {
      Locale.setDefault(old);
    }
  }

  @Test public void groupingCanBeAskedForAnExplicitLocale() {
    assertEquals("1.234.567", PosReadout.grouped(1_234_567, Locale.ITALY));
    assertEquals("1,234,567", PosReadout.grouped(1_234_567, Locale.US));
    assertEquals("0", PosReadout.grouped(0, Locale.ITALY));
    assertEquals("999", PosReadout.grouped(999, Locale.ITALY));
    assertEquals("1.000", PosReadout.grouped(1_000, Locale.ITALY));
  }

  @Test public void aNegativeColumnIsClampedToZero() {
    assertEquals("5/0", PosReadout.of(PosReadout.Area.TEXT, 5, -1));
  }

  @Test public void theFormattingHelpersAgreeWithTheAreaRules() {
    assertEquals(DASH + "/" + DASH, PosReadout.none());
    assertEquals("12/" + DASH, PosReadout.rowOnly(12));
    assertEquals("12/34", PosReadout.rowCol(12, 34));
    assertEquals(PosReadout.NONE, '\u2014'); // U+2014, non un trattino ASCII
  }
}
