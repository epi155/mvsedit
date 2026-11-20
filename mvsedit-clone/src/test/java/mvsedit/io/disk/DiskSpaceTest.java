package mvsedit.io.disk;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiskSpaceTest {
  private static final long MB = 1024 * 1024;

  @Test void plentyOfSpaceIsPossible() {
    DiskSpace.Plan p = DiskSpace.decide(4_000 * MB, 4_000 * MB, 500 * MB);
    assertTrue(p.possible);
    assertTrue(p.journalCap >= DiskSpace.MIN_JOURNAL);
    assertTrue(p.journalCap <= 4_000 * MB);
  }

  @Test void swapBelowReserveIsNotPossible() {
    DiskSpace.Plan p = DiskSpace.decide(DiskSpace.SWAP_RESERVE + DiskSpace.MIN_JOURNAL - 1,
        10_000 * MB, 10 * MB);
    assertFalse(p.possible);
    assertEquals(0, p.journalCap);
  }

  @Test void journalCapNeverExceedsFileSizeUnlessBelowMinimum() {
    // file piccolo: il journal serve almeno MIN_JOURNAL
    assertEquals(DiskSpace.MIN_JOURNAL,
        DiskSpace.decide(10_000 * MB, 10_000 * MB, 1 * MB).journalCap);
    // file grande: il journal non supera lo spazio utile nello swap
    long free = DiskSpace.SWAP_RESERVE + 100 * MB;
    assertEquals(100 * MB, DiskSpace.decide(free, 100_000 * MB, 10_000 * MB).journalCap);
  }

  @Test void noRoomForTheSaveCopyIsNotPossible() {
    DiskSpace.Plan p = DiskSpace.decide(10_000 * MB, 100 * MB, 500 * MB);
    assertFalse(p.possible);
  }

  @Test void saveCopyFitsWithReserve() {
    DiskSpace.Plan p = DiskSpace.decide(10_000 * MB,
        500 * MB + DiskSpace.SAVE_RESERVE, 500 * MB);
    assertTrue(p.possible);
  }

  @Test void checkOnRealFiles(@TempDir Path dir) throws Exception {
    Path file = dir.resolve("big.txt");
    Files.write(file, "a\nb\n".getBytes(StandardCharsets.UTF_8));
    Path swap = dir.resolve("swap");
    DiskSpace.Plan p = DiskSpace.check(file, swap);
    assertTrue(Files.isDirectory(swap)); // la cartella viene creata
    // lo spazio reale della macchina non e' prevedibile, ma il piano non mente:
    if (p.possible) assertTrue(p.journalCap >= DiskSpace.MIN_JOURNAL);
    else assertEquals(0, p.journalCap);
  }

  @Test void missingFileIsNotPossible(@TempDir Path dir) {
    DiskSpace.Plan p = DiskSpace.check(dir.resolve("nope.txt"), dir.resolve("swap"));
    assertFalse(p.possible);
  }
}
