package mvsedit.edit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public class OpenFilesTest {
  @TempDir Path dir;

  private static final String HOST = "testhost";

  @Test public void escapeAndUnescapeRoundTrip() {
    String p = "/tmp/a b\\c\nd\re";
    assertEquals("/tmp/a b\\\\c\\nd\\re", OpenFiles.escape(p));
    assertEquals(p, OpenFiles.unescape(OpenFiles.escape(p)));
  }

  @Test public void anotherLiveInstanceIsReported() {
    Path file = dir.resolve("shared.cbl").toAbsolutePath();
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me", "other"));
    OpenFiles other = OpenFiles.open(dir, "other", HOST, () -> List.of("me", "other"));
    assertTrue(me.otherOwners(file).isEmpty());
    other.add(file);
    assertEquals(List.of("other"), me.otherOwners(file));
    other.close();
    assertTrue(me.otherOwners(file).isEmpty());
  }

  @Test public void aDeadInstanceIsIgnoredAndItsFileRemoved() throws Exception {
    Path file = dir.resolve("dead.txt").toAbsolutePath();
    OpenFiles dead = OpenFiles.open(dir, "dead", HOST, () -> List.of("dead"));
    dead.add(file);
    Path deadFile = dir.resolve("dead.files");
    assertTrue(Files.exists(deadFile));

    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me")); // "dead" non viva
    assertTrue(me.otherOwners(file).isEmpty());
    assertFalse(Files.exists(deadFile));
  }

  @Test public void aFileOfAnotherHostDoesNotWarn() {
    Path file = dir.resolve("remote.txt").toAbsolutePath();
    OpenFiles far = OpenFiles.open(dir, "far", "otherhost", () -> List.of("far"));
    far.add(file);
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me", "far"));
    assertTrue(me.otherOwners(file).isEmpty());
  }

  @Test public void ownPathsAreNotOwners() {
    Path file = dir.resolve("mine.txt").toAbsolutePath();
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me"));
    me.add(file);
    assertEquals(List.of(file.toString()), me.ownPaths());
    assertTrue(me.otherOwners(file).isEmpty());
  }

  @Test public void removeRewritesTheListAndAnEmptyListDeletesTheFile() throws Exception {
    Path a = dir.resolve("a.txt").toAbsolutePath();
    Path b = dir.resolve("b.txt").toAbsolutePath();
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me"));
    me.add(a);
    me.add(b);
    assertTrue(Files.exists(dir.resolve("me.files")));
    me.remove(a);
    assertEquals(List.of(b.toString()), me.ownPaths());
    me.remove(b);
    assertFalse(Files.exists(dir.resolve("me.files")));
  }

  @Test public void aMalformedRegistryFileIsIgnored() throws Exception {
    Path bad = dir.resolve("bad.files");
    Files.writeString(bad, "not a registry\nx\n", StandardCharsets.UTF_8);
    assertNull(OpenFiles.read(bad, HOST));
    Files.writeString(bad, "", StandardCharsets.UTF_8);
    assertNull(OpenFiles.read(bad, HOST));
  }

  @Test public void aReadableRegistryFileListsItsPaths() throws Exception {
    Path f = dir.resolve("x.files");
    Files.writeString(f, OpenFiles.MAGIC + " 1 " + HOST + "\n/tmp/a\n/tmp/b\\nc\n",
        StandardCharsets.UTF_8);
    assertEquals(List.of("/tmp/a", "/tmp/b\nc"), OpenFiles.read(f, HOST));
    assertNull(OpenFiles.read(f, "anotherhost"));
  }

  @Test public void oldTempFilesAreCleanedButFreshOnesAreLeft() throws Exception {
    Path file = dir.resolve("atomic.txt").toAbsolutePath();
    Path stale = dir.resolve("me-old.tmp");
    Files.writeString(stale, "stale", StandardCharsets.UTF_8);
    Files.setLastModifiedTime(stale,
        java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 7_200_000L));
    Path fresh = dir.resolve("me-new.tmp");
    Files.writeString(fresh, "in corso", StandardCharsets.UTF_8);
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me"));
    me.add(file);
    assertTrue(me.otherOwners(file).isEmpty());
    assertFalse(Files.exists(stale));
    assertTrue(Files.exists(fresh)); // puo' essere la scrittura di un'altra finestra
  }

  @Test public void collectRemovesDeadEntriesOfThisHostAndKeepsLiveOnes() throws Exception {
    Path file = dir.resolve("x.txt").toAbsolutePath();
    OpenFiles dead = OpenFiles.open(dir, "dead", HOST, () -> List.of("dead"));
    dead.add(file);
    OpenFiles live = OpenFiles.open(dir, "live", HOST, () -> List.of("live"));
    live.add(file);
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me", "live"));
    assertEquals(1, me.collect());
    assertFalse(Files.exists(dir.resolve("dead.files")));
    assertTrue(Files.exists(dir.resolve("live.files")));
    assertEquals(0, me.collect()); // idempotente
  }

  @Test public void collectNeverRemovesAnotherHostEntry() throws Exception {
    Path file = dir.resolve("remote.txt").toAbsolutePath();
    OpenFiles far = OpenFiles.open(dir, "far", "otherhost", () -> List.of("far"));
    far.add(file);
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me"));
    assertEquals(0, me.collect());
    assertTrue(Files.exists(dir.resolve("far.files")));
  }

  @Test public void collectRemovesOnlyStaleTempFiles() throws Exception {
    Path stale = dir.resolve("crashed-1.tmp");
    Files.writeString(stale, "x", StandardCharsets.UTF_8);
    Files.setLastModifiedTime(stale,
        java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 7_200_000L));
    Path fresh = dir.resolve("running-1.tmp");
    Files.writeString(fresh, "x", StandardCharsets.UTF_8);
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me"));
    assertEquals(1, me.collect());
    assertFalse(Files.exists(stale));
    assertTrue(Files.exists(fresh));
  }

  @Test public void closeRunsTheCollection() throws Exception {
    Path file = dir.resolve("y.txt").toAbsolutePath();
    OpenFiles dead = OpenFiles.open(dir, "dead", HOST, () -> List.of("dead"));
    dead.add(file);
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () -> List.of("me"));
    me.add(file);
    me.close();
    assertFalse(Files.exists(dir.resolve("dead.files")));
    assertFalse(Files.exists(dir.resolve("me.files")));
  }

  @Test public void aWindowStartedAfterTheSnapshotIsNotCollected() throws Exception {
    Path file = dir.resolve("late.txt").toAbsolutePath();
    OpenFiles late = OpenFiles.open(dir, "late", HOST, () -> List.of("late"));
    late.add(file);
    Path lateFile = dir.resolve("late.files");
    assertTrue(Files.exists(lateFile));

    // prima lettura: "late" non c'e'; rilettura: e' nata nel frattempo
    AtomicInteger calls = new AtomicInteger();
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () ->
        calls.getAndIncrement() == 0 ? List.of("me") : List.of("me", "late"));
    assertEquals(0, me.collect());
    assertTrue(Files.exists(lateFile));
  }

  @Test public void otherOwnersReReadsLivenessBeforeDroppingAnEntry() throws Exception {
    Path file = dir.resolve("late-open.txt").toAbsolutePath();
    OpenFiles late = OpenFiles.open(dir, "late", HOST, () -> List.of("late"));
    late.add(file);

    AtomicInteger calls = new AtomicInteger();
    OpenFiles me = OpenFiles.open(dir, "me", HOST, () ->
        calls.getAndIncrement() == 0 ? List.of("me") : List.of("me", "late"));
    assertEquals(List.of("late"), me.otherOwners(file));
    assertTrue(Files.exists(dir.resolve("late.files")));
  }
}
