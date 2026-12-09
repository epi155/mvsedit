package mvsedit.control;

import mvsedit.io.FileStamp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Il monitor non deve svegliare il thread ogni due secondi quando non c'e'
 * nulla da seguire: il task periodico parte con il primo file e si ferma con
 * l'ultimo.
 */
public class FileMonitorIdleTest {
  @TempDir Path dir;

  @Test public void noFileMeansNoPeriodicPolling() throws Exception {
    try (FileMonitor m = new FileMonitor(1000, (k, s) -> { })) {
      assertFalse(m.isPolling());
      Path f = dir.resolve("a.txt");
      Files.writeString(f, "x");
      Path id = FileStamp.identity(f);
      m.track(id, FileStamp.capture(f));
      assertTrue(m.isPolling());
      m.untrack(id);
      assertFalse(m.isPolling());
      assertEquals(0, m.size());
    }
  }

  @Test public void aChangeIsStillDeliveredAfterAnIdleStart() throws Exception {
    Path f = dir.resolve("b.txt");
    Files.writeString(f, "one");
    Path id = FileStamp.identity(f);
    List<Path> hits = new CopyOnWriteArrayList<>();
    try (FileMonitor m = new FileMonitor(200, (k, s) -> hits.add(k))) {
      m.track(id, FileStamp.capture(f));
      Files.writeString(f, "two-two-two"); // dimensione diversa: non serve l'mtime
      long end = System.currentTimeMillis() + 5000;
      while (hits.isEmpty() && System.currentTimeMillis() < end) Thread.sleep(20);
      assertTrue(hits.contains(id));
    }
  }

  @Test public void pollNowWorksWhileIdle() throws Exception {
    Path f = dir.resolve("c.txt");
    Files.writeString(f, "one");
    Path id = FileStamp.identity(f);
    AtomicInteger events = new AtomicInteger();
    try (FileMonitor m = new FileMonitor(60_000, (k, s) -> events.incrementAndGet())) {
      m.track(id, FileStamp.capture(f));
      m.untrack(id);
      assertFalse(m.isPolling());
      m.track(id, FileStamp.capture(f));
      Files.writeString(f, "changed changed");
      m.pollNow();
      assertEquals(1, events.get());
    }
  }

  @Test public void oneThrowingListenerDoesNotHideTheOtherEvents() throws Exception {
    Path a = dir.resolve("d.txt");
    Path b = dir.resolve("e.txt");
    Files.writeString(a, "one");
    Files.writeString(b, "one");
    Path ia = FileStamp.identity(a);
    Path ib = FileStamp.identity(b);
    AtomicInteger events = new AtomicInteger();
    try (FileMonitor m = new FileMonitor(60_000, (k, s) -> {
      events.incrementAndGet();
      throw new IllegalStateException("listener failure");
    })) {
      m.track(ia, FileStamp.capture(a));
      m.track(ib, FileStamp.capture(b));
      Files.writeString(a, "changed a");
      Files.writeString(b, "changed b");
      m.pollNow();
      assertEquals(2, events.get(), "both events must be delivered");
    }
  }
}
