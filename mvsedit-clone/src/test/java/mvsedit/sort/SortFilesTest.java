package mvsedit.sort;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * I file temporanei del merge esterno: nome non prevedibile, permessi privati e
 * pulizia dei run/ordini rimasti da un processo morto.
 */
class SortFilesTest {
  private static final Set<PosixFilePermission> DIR_700 =
      PosixFilePermissions.fromString("rwx------");
  private static final Set<PosixFilePermission> FILE_600 =
      PosixFilePermissions.fromString("rw-------");

  @Test void createUsesThePidAndTheSuffix(@TempDir Path dir) throws Exception {
    Path f = SortFiles.create(dir.resolve("swap"), "run");
    String name = f.getFileName().toString();
    assertTrue(name.startsWith("sort-" + ProcessHandle.current().pid() + "-"), name);
    assertTrue(name.endsWith(".run"), name);
    assertTrue(Files.isRegularFile(f));
  }

  @Test void permissionsArePrivateWherePosixIsAvailable(@TempDir Path dir) throws Exception {
    Assumptions.assumeTrue(
        dir.getFileSystem().supportedFileAttributeViews().contains("posix"));
    Path swap = dir.resolve("swap");
    Path f = SortFiles.create(swap, "ord");
    assertEquals(DIR_700, Files.getPosixFilePermissions(swap));
    assertEquals(FILE_600, Files.getPosixFilePermissions(f));
  }

  @Test void cleanStaleRemovesTheFilesOfDeadProcesses(@TempDir Path dir) throws Exception {
    long dead = deadPid();
    Path run = dir.resolve("sort-" + dead + "-abc.run");
    Path ord = dir.resolve("sort-" + dead + "-def.ord");
    Files.writeString(run, "x");
    Files.writeString(ord, "x");
    SortFiles.cleanStale(dir);
    assertFalse(Files.exists(run), "il run di un processo morto e' rimasto");
    assertFalse(Files.exists(ord), "l'ordine di un processo morto e' rimasto");
  }

  @Test void cleanStaleKeepsTheFilesOfLiveProcesses(@TempDir Path dir) throws Exception {
    Path live = dir.resolve("sort-" + ProcessHandle.current().pid() + "-abc.run");
    Files.writeString(live, "x");
    SortFiles.cleanStale(dir);
    assertTrue(Files.exists(live), "il run del processo corrente e' stato cancellato");
  }

  @Test void cleanStaleIgnoresForeignNamesAndOtherFiles(@TempDir Path dir) throws Exception {
    Path badPid = dir.resolve("sort-nope-1.run");
    Path badOrd = dir.resolve("sort-x-y.ord");
    Path other = dir.resolve("keep.txt");
    Files.writeString(badPid, "x");
    Files.writeString(badOrd, "x");
    Files.writeString(other, "x");
    SortFiles.cleanStale(dir);
    assertTrue(Files.exists(badPid), "un nome non nostro non va toccato");
    assertTrue(Files.exists(badOrd), "un nome non nostro non va toccato");
    assertTrue(Files.exists(other));
  }

  @Test void cleanStaleOnAMissingDirectoryDoesNothing(@TempDir Path dir) {
    assertDoesNotThrow(() -> SortFiles.cleanStale(dir.resolve("missing")));
  }

  /** Un pid che il sistema non conosce (i ProcessHandle non inventano processi). */
  private static long deadPid() {
    long pid = 4_000_000L;
    while (ProcessHandle.of(pid).isPresent()) pid++;
    return pid;
  }
}
