package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SaveProgressTest {
  private static final long MS = 1_000_000L;

  @Test void firstUpdateWaitsForTheInterval() {
    SaveProgress sp = new SaveProgress("data.txt", 100, 0);
    assertFalse(sp.due(249 * MS));
    assertTrue(sp.due(250 * MS));
    assertFalse(sp.due(300 * MS));
    assertTrue(sp.due(500 * MS));
  }

  @Test void theSpinCyclesThroughTheFourFrames() {
    SaveProgress sp = new SaveProgress("data.txt", 100, 0);
    assertEquals('|', sp.frame());
    sp.due(250 * MS); assertEquals('/', sp.frame());
    sp.due(500 * MS); assertEquals('-', sp.frame());
    sp.due(750 * MS); assertEquals('\\', sp.frame());
    sp.due(1000 * MS); assertEquals('|', sp.frame());
  }

  @Test void percentStopsAtNinetyNineAndHandlesEmpty() {
    SaveProgress sp = new SaveProgress("f", 100, 0);
    assertEquals(0, sp.percent(0));
    assertEquals(42, sp.percent(42));
    assertEquals(99, sp.percent(100));
    assertEquals(99, sp.percent(500)); // oltre il totale: mai 100 durante
    assertEquals(0, new SaveProgress("f", 0, 0).percent(10));
  }

  @Test void messageIsTheSpinnerNameAndPercent() {
    SaveProgress sp = new SaveProgress("BIG.TXT", 200, 0);
    assertEquals("| Saving BIG.TXT 0%", sp.message(0));
    assertEquals("| Saving BIG.TXT 50%", sp.message(100));
    sp.due(250 * MS);
    assertEquals("/ Saving BIG.TXT 50%", sp.message(100));
  }

  @Test void missingNameFallsBackToFile() {
    assertEquals("| Saving file 0%", new SaveProgress(null, 10, 0).message(0));
    assertEquals("| Saving file 0%", new SaveProgress("", 10, 0).message(0));
  }
}
