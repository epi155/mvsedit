package mvsedit.primary;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** La guardia del SORT: stima, budget e scelta del percorso. */
class SortPolicyTest {
  private static final long MB = 1024 * 1024;

  @Test void theBudgetStaysWithinItsLimits() {
    assertEquals(SortPolicy.MIN_BUDGET, SortPolicy.budget(0));
    assertEquals(SortPolicy.MIN_BUDGET, SortPolicy.budget(1024));
    assertEquals(64 * MB, SortPolicy.budget(256 * MB)); // heap/4
    assertEquals(SortPolicy.MAX_BUDGET, SortPolicy.budget(8L * 1024 * MB));
  }

  @Test void theEstimateGrowsWithRowsKeysAndText() {
    long small = SortPolicy.estimate(10, 80, 80, false);
    long moreRows = SortPolicy.estimate(100, 80, 80, false);
    long widerKeys = SortPolicy.estimate(10, 160, 80, false);
    long longerText = SortPolicy.estimate(10, 80, 200, false);
    assertTrue(moreRows > small);
    assertTrue(widerKeys > small);
    assertTrue(longerText > small);
    assertTrue(SortPolicy.estimate(10, 80, 80, true) > small); // la copia su disco costa
  }

  @Test void anEmptyRangeCostsNothing() {
    assertEquals(0, SortPolicy.estimate(0, 80, 80, true));
    assertTrue(SortPolicy.undoFits(0, 80));
  }

  @Test void aSmallRangeUsesMemoryAndKeepsUndo() {
    SortPolicy.Decision d = SortPolicy.decide(false, 10, 80, 80, 1024 * MB);
    assertEquals(SortPolicy.Mode.IN_MEMORY, d.mode);
    assertTrue(d.keepUndo);
    assertNull(d.reason);
  }

  @Test void aHugeRangeOnDiskNeedsTheExternalSort() {
    SortPolicy.Decision d = SortPolicy.decide(true, 10_000_000, 80, 80, 1024 * MB);
    assertEquals(SortPolicy.Mode.EXTERNAL, d.mode);
    assertFalse(d.keepUndo);
    assertNotNull(d.reason);
  }

  @Test void aHugeRangeInMemoryIsRefused() {
    SortPolicy.Decision d = SortPolicy.decide(false, 10_000_000, 80, 80, 1024 * MB);
    assertEquals(SortPolicy.Mode.REFUSE, d.mode);
    assertTrue(d.reason.contains("too large"), d.reason);
  }

  @Test void undoIsDroppedPastItsOwnLimits() {
    assertTrue(SortPolicy.undoFits(10_000, 80));
    assertFalse(SortPolicy.undoFits(SortPolicy.UNDO_MAX_ROWS + 1, 0));
    assertFalse(SortPolicy.undoFits(100_000, 1000)); // 400 MiB di pre-immagini
  }
}
