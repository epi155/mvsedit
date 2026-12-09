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

  @Test void anOrderOnDiskCountsItsBytes() {
    // 5000 interi = 5 pagine da 1024 int + tag GCM.
    long order = SortSpace.orderBytes(5000);
    assertEquals(5L * (4L * 1024 + 16), order);
    assertEquals(SortSpace.Mode.KEYS,
        SortSpace.plan(SortSpace.RESERVE + order, 0, 5000, 80).mode);
    assertEquals(SortSpace.Mode.REFUSE,
        SortSpace.plan(SortSpace.RESERVE + order - 1, 0, 5000, 80).mode);
    assertEquals(0, SortSpace.orderBytes(0));
  }

  @Test void onlyTheParticipatingRowsFillTheRuns() {
    int kw = 80;
    long full = (long) (1_000_000 * SortSpace.keysPerRow(kw) * SortSpace.FACTOR)
        + SortSpace.RESERVE;
    long free = full - 1;
    // Un range da un milione di righe non ci sta, ma se ne partecipano solo
    // 1000 i run sono minuscoli: il piano non deve contare le righe escluse.
    assertEquals(SortSpace.Mode.POSITIONS,
        SortSpace.plan(free, 1_000_000, 0, kw).mode);
    assertEquals(SortSpace.Mode.KEYS,
        SortSpace.plan(free, 1000, 0, kw).mode);
  }

  @Test void writeErrorsDistinguishAFullDisk() {
    assertEquals(SortSpace.DISK_FULL, SortSpace.writeError(0));
    assertEquals(SortSpace.DISK_FULL, SortSpace.writeError(SortSpace.RESERVE - 1));
    assertEquals(SortSpace.TEMP_ERROR, SortSpace.writeError(SortSpace.RESERVE));
    assertEquals(SortSpace.TEMP_ERROR, SortSpace.writeError(1024L * MB));
  }

  @Test void theAgreedMessagesAreStable() {
    assertEquals("SORT: not enough swap space", SortSpace.NO_SPACE);
    assertEquals("SORT: not enough swap space (disk full)", SortSpace.DISK_FULL);
    assertEquals("SORT: swap space busy (another SORT is running) - try again later",
        SortSpace.BUSY);
  }
}
