package mvsedit.primary;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Avanzamento della scansione: animazione ASCII, percentuale e conteggi. */
public class ScanProgressTest {
  private static final long T0 = 1_000_000_000L;

  @Test public void firstUpdateIsDueAfterTheInterval() {
    ScanProgress sp = new ScanProgress("FIND", 100, ScanProgress.Counters.NONE, T0);
    assertFalse(sp.due(T0), "subito dopo l'inizio non si ridisegna");
    assertFalse(sp.due(T0 + ScanProgress.INTERVAL_MS * 1_000_000L - 1));
    assertTrue(sp.due(T0 + ScanProgress.INTERVAL_MS * 1_000_000L));
  }

  @Test public void updatesAreThrottled() {
    ScanProgress sp = new ScanProgress("FIND", 100, ScanProgress.Counters.NONE, T0);
    long at = T0 + ScanProgress.INTERVAL_MS * 1_000_000L;
    assertTrue(sp.due(at));
    assertFalse(sp.due(at + 1_000_000L), "un aggiornamento ogni 250 ms, non uno per riga");
    assertTrue(sp.due(at + ScanProgress.INTERVAL_MS * 1_000_000L));
  }

  @Test public void frameSpinsThroughFourGlyphs() {
    ScanProgress sp = new ScanProgress("FIND", 100, ScanProgress.Counters.NONE, T0);
    assertEquals('|', sp.frame());
    StringBuilder seen = new StringBuilder();
    long at = T0;
    for (int i = 0; i < 4; i++) {
      at += ScanProgress.INTERVAL_MS * 1_000_000L;
      assertTrue(sp.due(at));
      seen.append(sp.frame());
    }
    assertEquals("/-\\|", seen.toString());
  }

  @Test public void messageCarriesPercentAndLineCount() {
    ScanProgress sp = new ScanProgress("FIND", 1000, ScanProgress.Counters.NONE, T0);
    assertEquals("FIND: | 45% (450/1000 lines)", sp.message(450, 0, 0));
  }

  @Test public void percentNeverReachesHundredWhileScanning() {
    ScanProgress sp = new ScanProgress("FIND", 10, ScanProgress.Counters.NONE, T0);
    assertTrue(sp.message(10, 0, 0).contains("99%"));
    // oltre il totale (non deve succedere) il messaggio resta coerente
    assertTrue(sp.message(50, 0, 0).contains("(10/10 lines)"));
  }

  @Test public void findAllShowsHowManyWereFoundSoFar() {
    ScanProgress sp = new ScanProgress("FIND ALL", 1000, ScanProgress.Counters.FOUND, T0);
    assertEquals("FIND ALL: | 20% (200/1000 lines) - 7 found", sp.message(200, 7, 0));
  }

  @Test public void changeAllShowsFoundAndChanged() {
    ScanProgress sp = new ScanProgress("CHANGE ALL", 1000, ScanProgress.Counters.FOUND_CHANGED, T0);
    assertEquals("CHANGE ALL: | 20% (200/1000 lines) - 7 found, 7 changed",
        sp.message(200, 7, 7));
  }

  @Test public void emptyBufferDoesNotDivideByZero() {
    ScanProgress sp = new ScanProgress("FIND", 0, ScanProgress.Counters.NONE, T0);
    assertTrue(sp.message(0, 0, 0).contains("100% (0/0 lines)"), sp.message(0, 0, 0));
  }
}
