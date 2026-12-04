package mvsedit.primary;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Spazio su disco del merge esterno: con chiavi, soli pos, rifiuto. */
class SortSpaceTest {
  private static final long MB = 1024 * 1024;

  @Test void enoughSpaceKeepsTheKeys() {
    SortSpace.Plan p = SortSpace.plan(10_000L * MB, 1_000_000, 80);
    assertEquals(SortSpace.Mode.KEYS, p.mode);
  }

  @Test void aTightSpaceFallsBackToPositionsOnly() {
    long keys = (long) (1_000_000 * SortSpace.keysPerRow(80) * SortSpace.FACTOR)
        + SortSpace.RESERVE;
    SortSpace.Plan p = SortSpace.plan(keys - 1, 1_000_000, 80);
    assertEquals(SortSpace.Mode.POSITIONS, p.mode);
  }

  @Test void noSpaceRefusesTheSort() {
    SortSpace.Plan p = SortSpace.plan(0, 1_000_000, 80);
    assertEquals(SortSpace.Mode.REFUSE, p.mode);
  }

  @Test void anEmptyRangeNeedsNothing() {
    SortSpace.Plan p = SortSpace.plan(0, 0, 80);
    assertEquals(SortSpace.Mode.KEYS, p.mode);
  }
}
