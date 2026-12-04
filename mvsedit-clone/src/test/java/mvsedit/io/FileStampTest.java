package mvsedit.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.*;

public class FileStampTest {
  @TempDir Path dir;

  @Test public void captureOfAnExistingFileHasSizeAndTime() throws Exception {
    Path p = dir.resolve("a.txt");
    Files.write(p, "abc".getBytes(StandardCharsets.UTF_8));
    FileStamp s = FileStamp.capture(p);
    assertTrue(s.exists());
    assertTrue(s.readable());
    assertEquals(3, s.size());
    assertTrue(s.matches(FileStamp.capture(p)));
  }

  @Test public void aMissingFileIsDeletedNotUnreadable() {
    Path p = dir.resolve("never.txt");
    FileStamp s = FileStamp.capture(p);
    assertFalse(s.exists());
    assertTrue(s.readable()); // "missing" is a known state, not a read error
    assertEquals(FileStamp.State.UNCHANGED, FileStamp.compare(s, FileStamp.capture(p)));
  }

  @Test public void aKnownFileThatDisappearsIsDeleted() throws Exception {
    Path p = dir.resolve("gone.txt");
    Files.write(p, "x".getBytes(StandardCharsets.UTF_8));
    FileStamp known = FileStamp.capture(p);
    Files.delete(p);
    assertEquals(FileStamp.State.DELETED, FileStamp.compare(known, FileStamp.capture(p)));
  }

  @Test public void addedBytesAreAModification() throws Exception {
    Path p = dir.resolve("grow.txt");
    Files.write(p, "abc".getBytes(StandardCharsets.UTF_8));
    FileStamp known = FileStamp.capture(p);
    Files.write(p, "abcdef".getBytes(StandardCharsets.UTF_8));
    assertEquals(FileStamp.State.MODIFIED, FileStamp.compare(known, FileStamp.capture(p)));
  }

  @Test public void aSameSizeWriteWithANewMtimeIsAModification() throws Exception {
    Path p = dir.resolve("same.txt");
    Files.write(p, "abc".getBytes(StandardCharsets.UTF_8));
    FileStamp known = FileStamp.capture(p);
    Files.write(p, "xyz".getBytes(StandardCharsets.UTF_8));
    Files.setLastModifiedTime(p, FileTime.fromMillis(System.currentTimeMillis() + 10_000));
    assertEquals(FileStamp.State.MODIFIED, FileStamp.compare(known, FileStamp.capture(p)));
  }

  @Test public void anAtomicReplaceIsAModification() throws Exception {
    Path p = dir.resolve("atomic.txt");
    Files.write(p, "old".getBytes(StandardCharsets.UTF_8));
    FileStamp known = FileStamp.capture(p);
    Path tmp = dir.resolve("atomic.tmp");
    Files.write(tmp, "new".getBytes(StandardCharsets.UTF_8));
    Files.move(tmp, p, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    assertEquals(FileStamp.State.MODIFIED, FileStamp.compare(known, FileStamp.capture(p)));
  }

  @Test public void aFileThatAppearedIsAModification() throws Exception {
    Path p = dir.resolve("late.txt");
    FileStamp known = FileStamp.capture(p); // missing
    Files.write(p, "now".getBytes(StandardCharsets.UTF_8));
    assertEquals(FileStamp.State.MODIFIED, FileStamp.compare(known, FileStamp.capture(p)));
  }

  @Test public void identityResolvesDotDotAndLinks() throws Exception {
    Path p = dir.resolve("real.txt");
    Files.write(p, "x".getBytes(StandardCharsets.UTF_8));
    Path viaDot = dir.resolve("sub").resolve("..").resolve("real.txt");
    assertEquals(FileStamp.identity(p), FileStamp.identity(viaDot));
    try {
      Path link = dir.resolve("link.txt");
      Files.createSymbolicLink(link, p);
      assertEquals(FileStamp.identity(p), FileStamp.identity(link));
    } catch (UnsupportedOperationException | java.io.IOException ignored) {
      // filesystem senza symlink: il caso del path con .. e' gia' coperto
    }
  }

  @Test public void identityOfAMissingFileFallsBackToTheNormalizedAbsolutePath() {
    Path p = dir.resolve("future.txt");
    assertEquals(p.toAbsolutePath().normalize(), FileStamp.identity(p));
  }

  @Test public void unknownStampsAreNeverEqual() {
    FileStamp a = FileStamp.missing(dir.resolve("a"));
    FileStamp b = FileStamp.missing(dir.resolve("b"));
    assertFalse(a.matches(b));
    assertFalse(a.matches(null));
  }

  @Test public void compareWithoutABaselineIsUnchanged() {
    assertEquals(FileStamp.State.UNCHANGED,
        FileStamp.compare(null, FileStamp.capture(dir.resolve("whatever"))));
  }
}
