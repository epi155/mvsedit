package mvsedit.sort;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** I run cifrati del merge esterno: round trip, cifratura, pulizia. */
class SortRunTest {
  @Test void writesAndReadsRecordsInOrder(@TempDir Path dir) throws Exception {
    try (SortRun run = SortRun.create(dir, 2, true)) {
      run.write(7, new int[][] {{1, 2}, {3}});
      run.write(2, new int[][] {{0}, {}});
      run.write(9, new int[][] {{255, 256, 70000}, {4}});
      run.finishWriting();
      try (SortRun.Cursor c = run.cursor()) {
        SortRun.Record r = c.next();
        assertEquals(7, r.pos);
        assertArrayEquals(new int[] {1, 2}, r.keys[0]);
        assertArrayEquals(new int[] {3}, r.keys[1]);
        r = c.next();
        assertEquals(2, r.pos);
        assertArrayEquals(new int[] {0}, r.keys[0]);
        assertArrayEquals(new int[0], r.keys[1]);
        r = c.next();
        assertEquals(9, r.pos);
        assertArrayEquals(new int[] {255, 256, 70000}, r.keys[0]);
        assertNull(c.next());
        assertFalse(c.isBroken());
      }
    }
  }

  @Test void positionsOnlyRunsStoreNoKeys(@TempDir Path dir) throws Exception {
    try (SortRun run = SortRun.create(dir, 1, false)) {
      run.write(42, new int[][] {{1, 2, 3}});
      run.finishWriting();
      try (SortRun.Cursor c = run.cursor()) {
        SortRun.Record r = c.next();
        assertEquals(42, r.pos);
        assertNull(r.keys);
        assertNull(c.next());
      }
    }
  }

  @Test void theTextIsNotInClearOnDisk(@TempDir Path dir) throws Exception {
    Path p;
    try (SortRun run = SortRun.create(dir, 1, true)) {
      run.write(3, new int[][] {{0x53, 0x45, 0x43, 0x52, 0x45, 0x54}}); // "SECRET"
      run.finishWriting();
      p = run.path();
      byte[] disk = Files.readAllBytes(p);
      byte[] clear = "SECRET".getBytes(StandardCharsets.ISO_8859_1);
      assertFalse(indexOf(disk, clear) >= 0);
    }
  }

  @Test void closeRemovesTheTemporaryFile(@TempDir Path dir) throws Exception {
    Path p;
    try (SortRun run = SortRun.create(dir, 0, true)) {
      p = run.path();
      run.finishWriting();
      assertTrue(Files.exists(p));
    }
    assertFalse(Files.exists(p));
  }

  @Test void aBigRunIsSplitIntoEncryptedBlocks(@TempDir Path dir) throws Exception {
    try (SortRun run = SortRun.create(dir, 1, true)) {
      for (int i = 0; i < 20_000; i++) run.write(i, new int[][] {{i % 251, i % 7}});
      run.finishWriting();
      assertTrue(run.bytes() > SortRun.BLOCK_BYTES);
      try (SortRun.Cursor c = run.cursor()) {
        for (int i = 0; i < 20_000; i++) {
          SortRun.Record r = c.next();
          assertNotNull(r);
          assertEquals(i, r.pos);
          assertArrayEquals(new int[] {i % 251, i % 7}, r.keys[0]);
        }
        assertNull(c.next());
      }
    }
  }

  private static int indexOf(byte[] hay, byte[] needle) {
    outer:
    for (int i = 0; i + needle.length <= hay.length; i++) {
      for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer;
      return i;
    }
    return -1;
  }
}
