package mvsedit.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class FileWatchTest {
  @TempDir Path dir;

  private static void touch(Path p) throws Exception {
    Files.setLastModifiedTime(p, FileTime.fromMillis(System.currentTimeMillis() + 10_000));
  }

  @Test public void anUnchangedFileProducesNoEvent() throws Exception {
    Path p = dir.resolve("a.txt");
    Files.write(p, "abc".getBytes(StandardCharsets.UTF_8));
    FileWatch w = new FileWatch();
    w.track(FileStamp.identity(p), FileStamp.capture(p));
    assertEquals(1, w.size());
    assertTrue(w.poll().isEmpty());
  }

  @Test public void aModificationIsReportedOnce() throws Exception {
    Path p = dir.resolve("b.txt");
    Files.write(p, "abc".getBytes(StandardCharsets.UTF_8));
    FileWatch w = new FileWatch();
    w.track(FileStamp.identity(p), FileStamp.capture(p));
    Files.write(p, "abcdef".getBytes(StandardCharsets.UTF_8));
    touch(p);
    List<FileWatch.Event> events = w.poll();
    assertEquals(1, events.size());
    assertEquals(FileStamp.identity(p), events.get(0).key);
    assertEquals(6, events.get(0).stamp.size());
    assertTrue(w.poll().isEmpty()); // lo stesso stato non si ripete
  }

  @Test public void deletionAndRecreationAreEvents() throws Exception {
    Path p = dir.resolve("c.txt");
    Files.write(p, "x".getBytes(StandardCharsets.UTF_8));
    FileWatch w = new FileWatch();
    w.track(FileStamp.identity(p), FileStamp.capture(p));
    Files.delete(p);
    List<FileWatch.Event> deleted = w.poll();
    assertEquals(1, deleted.size());
    assertFalse(deleted.get(0).stamp.exists());
    Files.write(p, "y".getBytes(StandardCharsets.UTF_8));
    List<FileWatch.Event> back = w.poll();
    assertEquals(1, back.size());
    assertTrue(back.get(0).stamp.exists());
  }

  @Test public void onlyTheChangedFileIsReported() throws Exception {
    Path a = dir.resolve("a.txt");
    Path b = dir.resolve("b.txt");
    Files.write(a, "a".getBytes(StandardCharsets.UTF_8));
    Files.write(b, "b".getBytes(StandardCharsets.UTF_8));
    FileWatch w = new FileWatch();
    w.track(FileStamp.identity(a), FileStamp.capture(a));
    w.track(FileStamp.identity(b), FileStamp.capture(b));
    Files.write(b, "bb".getBytes(StandardCharsets.UTF_8));
    touch(b);
    List<FileWatch.Event> events = w.poll();
    assertEquals(1, events.size());
    assertEquals(FileStamp.identity(b), events.get(0).key);
  }

  @Test public void trackingTwiceKeepsTheOlderBaseline() throws Exception {
    Path p = dir.resolve("d.txt");
    Files.write(p, "1".getBytes(StandardCharsets.UTF_8));
    FileWatch w = new FileWatch();
    FileStamp first = FileStamp.capture(p);
    w.track(FileStamp.identity(p), first);
    Files.write(p, "2".getBytes(StandardCharsets.UTF_8));
    touch(p);
    // il secondo tab arriva dopo la modifica: la base condivisa resta la prima
    w.track(FileStamp.identity(p), FileStamp.capture(p));
    assertEquals(1, w.size());
    assertEquals(1, w.poll().size());
  }

  @Test public void anUntrackedFileIsNotPolled() throws Exception {
    Path p = dir.resolve("e.txt");
    Files.write(p, "x".getBytes(StandardCharsets.UTF_8));
    FileWatch w = new FileWatch();
    Path id = FileStamp.identity(p);
    w.track(id, FileStamp.capture(p));
    w.untrack(id);
    assertEquals(0, w.size());
    Files.write(p, "xx".getBytes(StandardCharsets.UTF_8));
    touch(p);
    assertTrue(w.poll().isEmpty());
  }
}
