package mvsedit.sort;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lock dello spazio di swap del SORT: un solo merge alla volta, file lasciato
 * in place e mai seguito attraverso un symlink.
 */
class SortLockTest {
  @Test void theSecondAcquireIsBusyUntilTheFirstIsReleased(@TempDir Path dir) throws Exception {
    SortLock first = SortLock.tryAcquire(dir);
    assertNotNull(first);
    try {
      assertTrue(first.isHeld());
      assertNull(SortLock.tryAcquire(dir), "un secondo SORT deve trovare il lock occupato");
    } finally {
      first.close();
    }
    assertFalse(first.isHeld());
    try (SortLock again = SortLock.tryAcquire(dir)) {
      assertNotNull(again, "rilasciato il lock lo si riprende");
    }
  }

  @Test void aLockLeftByACrashIsReused(@TempDir Path dir) throws Exception {
    Path f = dir.resolve(SortLock.FILE_NAME);
    Files.writeString(f, "left behind by a dead process\n");
    try (SortLock lock = SortLock.tryAcquire(dir)) {
      assertNotNull(lock);
      assertTrue(Files.readString(f).startsWith("MVSSORT 1 "), Files.readString(f));
    }
  }

  @Test void theLockFileIsPrivateWherePosixIsAvailable(@TempDir Path dir) throws Exception {
    Assumptions.assumeTrue(
        dir.getFileSystem().supportedFileAttributeViews().contains("posix"));
    try (SortLock lock = SortLock.tryAcquire(dir)) {
      assertNotNull(lock);
    }
    assertEquals(PosixFilePermissions.fromString("rw-------"),
        Files.getPosixFilePermissions(dir.resolve(SortLock.FILE_NAME)));
  }

  @Test void aSymlinkIsNeverFollowed(@TempDir Path dir) throws Exception {
    Assumptions.assumeTrue(
        dir.getFileSystem().supportedFileAttributeViews().contains("posix"));
    Path target = dir.resolve("target.txt");
    Files.writeString(target, "keep");
    try {
      Files.createSymbolicLink(dir.resolve(SortLock.FILE_NAME), target.getFileName());
    } catch (UnsupportedOperationException | IOException e) {
      Assumptions.assumeTrue(false, "symlinks not available here");
    }
    assertThrows(IOException.class, () -> SortLock.tryAcquire(dir));
    assertEquals("keep", Files.readString(target), "il symlink non va mai seguito");
  }
}
