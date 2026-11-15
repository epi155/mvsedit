package mvsedit.primary;

import java.awt.AWTEvent;
import java.awt.Canvas;
import java.awt.event.KeyEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Svuotamento non bloccante della coda eventi durante una scansione lunga:
 * Esc interrompe, gli altri tasti si scartano, il resto torna in coda.
 */
public class ScanPumpTest {
  private final Canvas src = new Canvas();

  private KeyEvent key(int id, int code) {
    return new KeyEvent(src, id, 0L, 0, code, KeyEvent.CHAR_UNDEFINED);
  }

  private static final class FakeSource implements ScanPump.Source {
    final Deque<AWTEvent> events = new ArrayDeque<>();
    @Override public AWTEvent poll() { return events.poll(); }
  }

  private static final class FakeSink implements ScanPump.Sink {
    final List<AWTEvent> events = new ArrayList<>();
    @Override public void repost(AWTEvent event) { events.add(event); }
  }

  @Test public void anEmptyQueueDoesNotCancel() {
    FakeSource s = new FakeSource();
    FakeSink sink = new FakeSink();
    assertFalse(ScanPump.drain(s, sink));
    assertTrue(sink.events.isEmpty());
  }

  @Test public void escapePressCancelsAndIsNotQueuedAgain() {
    FakeSource s = new FakeSource();
    s.events.add(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_ESCAPE));
    FakeSink sink = new FakeSink();
    assertTrue(ScanPump.drain(s, sink));
    assertTrue(sink.events.isEmpty());
    assertTrue(s.events.isEmpty());
  }

  @Test public void otherKeysAreDiscardedAndNonKeyEventsReposted() {
    FakeSource s = new FakeSource();
    s.events.add(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_A));
    AWTEvent paint = new AWTEvent(src, AWTEvent.RESERVED_ID_MAX) { };
    s.events.add(paint);
    s.events.add(key(KeyEvent.KEY_RELEASED, KeyEvent.VK_ESCAPE)); // solo la pressione interrompe
    FakeSink sink = new FakeSink();
    assertFalse(ScanPump.drain(s, sink));
    assertEquals(List.of(paint), sink.events);
    assertTrue(s.events.isEmpty());
  }

  @Test public void aLaterEscapeStillCancels() {
    FakeSource s = new FakeSource();
    s.events.add(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_A));
    s.events.add(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_ESCAPE));
    s.events.add(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_B));
    FakeSink sink = new FakeSink();
    assertTrue(ScanPump.drain(s, sink));
    assertTrue(sink.events.isEmpty());
    assertTrue(s.events.isEmpty());
  }
}
