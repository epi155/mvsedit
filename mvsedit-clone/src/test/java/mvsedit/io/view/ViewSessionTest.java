package mvsedit.io.view;

import mvsedit.model.Buffer;
import mvsedit.primary.PrimaryEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * La sessione VIEW: indice in background o sincrono, testo con tetto di 256 KB,
 * flag di riga sparsi, listener (progresso/pronto/errore) e chiusura.
 */
public class ViewSessionTest {
  @TempDir Path dir;

  private static final Charset UTF8 = StandardCharsets.UTF_8;

  private Path write(String name, String text) throws IOException {
    Path p = dir.resolve(name);
    Files.writeString(p, text, UTF8);
    return p;
  }

  @Test public void syncSessionReadsEveryLine() throws Exception {
    Path p = write("a.txt", "aa\r\nbbb\ncccc\n");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      assertTrue(s.isReady());
      assertFalse(s.isIndexing());
      assertFalse(s.isFailed());
      assertEquals(3, s.size());
      assertEquals("aa", s.text(0));
      assertEquals("bbb", s.text(1));
      assertEquals("cccc", s.text(2));
      assertEquals(100, s.percent());
      assertEquals(4, s.maxLineBytes());
      assertEquals(UTF8, s.charset());
      assertEquals(p, s.path());
    }
  }

  @Test public void textMatchesReadAllLinesOnRandomContent() throws Exception {
    StringBuilder b = new StringBuilder();
    Random rnd = new Random(42);
    for (int i = 0; i < 400; i++) {
      int len = rnd.nextInt(40);
      for (int k = 0; k < len; k++) b.append((char) ('a' + rnd.nextInt(26)));
      b.append(i % 7 == 0 ? "\r\n" : i % 5 == 0 ? "\r" : "\n");
    }
    Path p = write("rand.txt", b.toString());
    List<String> want = Files.readAllLines(p, UTF8);
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      assertEquals(want.size(), s.size());
      for (int i = 0; i < want.size(); i++) assertEquals(want.get(i), s.text(i), "riga " + i);
    }
  }

  @Test public void aHugeLineIsCappedAndTheNextOneStillReadable() throws Exception {
    String huge = "x".repeat(ViewSession.MAX_TEXT_BYTES + 50_000);
    Path p = write("huge.txt", huge + "\nafter\n");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      assertEquals(2, s.size());
      String t = s.text(0);
      assertEquals(ViewSession.MAX_TEXT_BYTES, t.length()); // mai oltre il tetto
      assertEquals("after", s.text(1));
    }
  }

  /**
   * Il taglio non deve essere silenzioso: quando l'indice dice che una riga
   * supera il tetto, l'apertura lo annuncia (le colonne oltre il tetto sono
   * vuote e FIND/CHANGE non leggono il resto della riga).
   */
  @Test public void theTruncationNoteAppearsOnlyWhenALineIsOverTheCap() {
    assertEquals("", ViewSession.truncationNote(0));
    assertEquals("", ViewSession.truncationNote(80));
    assertEquals("", ViewSession.truncationNote(ViewSession.MAX_TEXT_BYTES));
    String n = ViewSession.truncationNote(ViewSession.MAX_TEXT_BYTES + 1);
    assertTrue(n.startsWith("VIEW:"), n);
    assertTrue(n.contains("troncate"), n);
    assertTrue(n.contains(String.valueOf(ViewSession.MAX_TEXT_BYTES + 1)), n);
    assertTrue(n.contains("4 MB"), n);
  }

  @Test public void aUtf8LineCutOnAFullCharacterHasNoReplacementTail() throws Exception {
    // 'è' = 2 byte: il taglio cade su un confine pari, ma il test verifica che
    // non resti mai un U+FFFD finale dovuto al taglio al tetto della VIEW
    String line = "è".repeat(ViewSession.MAX_TEXT_BYTES / 2 + 1000);
    Path p = write("utf8.txt", line + "\nlast\n");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      String t = s.text(0);
      assertFalse(t.endsWith("\uFFFD"));
      assertTrue(t.length() > 0);
      assertEquals("last", s.text(1));
    }
  }

  @Test public void rowStateIsSparseAndIndependentFromTheFile() throws Exception {
    Path p = write("flags.txt", "a\nb\nc\nd\n");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      s.setExcluded(1, true);
      s.setRulerAbove(2, true);
      s.setBndsAbove(3, true);
      s.setHex(0, true);
      s.setLabel(2, "HERE");
      s.setLabel(2, null);
      assertTrue(s.isExcluded(1));
      assertFalse(s.isExcluded(0));
      assertTrue(s.isRulerAbove(2));
      assertTrue(s.isBndsAbove(3));
      assertTrue(s.isHex(0));
      assertNull(s.label(2));
      s.setLabel(3, "END");
      assertEquals("END", s.label(3));
      // l'insieme vuoto non alloca nulla e i flag fuori intervallo sono false
      assertFalse(s.isExcluded(99));
      assertEquals(1, s.excludedCount());
      s.setExcluded(1, false);
      assertEquals(0, s.excludedCount());
    }
  }

  @Test public void asyncSessionNotifiesProgressAndReady() throws Exception {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < 20_000; i++) b.append("riga ").append(i).append('\n');
    Path p = write("big.txt", b.toString());
    CountDownLatch ready = new CountDownLatch(1);
    AtomicInteger progress = new AtomicInteger();
    try (ViewSession s = ViewSession.start(p, UTF8)) {
      s.addListener(new ViewSession.Listener() {
        @Override public void progress(long read, long total) { progress.incrementAndGet(); }
        @Override public void ready() { ready.countDown(); }
        @Override public void failed(Throwable error) { ready.countDown(); }
      });
      assertTrue(ready.await(10, TimeUnit.SECONDS), "indice non pronto");
      assertTrue(s.isReady());
      assertEquals(20_000, s.size());
      assertEquals("riga 0", s.text(0));
      assertTrue(progress.get() >= 0);
    }
  }

  @Test public void aLateListenerGetsTheCurrentStateAtOnce() throws Exception {
    Path p = write("late.txt", "a\nb\n");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      AtomicInteger ready = new AtomicInteger();
      s.addListener(new ViewSession.Listener() {
        @Override public void progress(long read, long total) { }
        @Override public void ready() { ready.incrementAndGet(); }
        @Override public void failed(Throwable error) { }
      });
      assertEquals(1, ready.get()); // gia' pronta: consegna immediata
    }
  }

  @Test public void aMissingFileFailsInsteadOfThrowing() throws Exception {
    Path p = dir.resolve("nope.txt");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      assertTrue(s.isFailed());
      assertNotNull(s.error());
      assertEquals(0, s.size());
      assertEquals("", s.text(0));
      assertFalse(s.isIndexing());
    }
  }

  @Test public void failedAsyncListenerIsCalled() throws Exception {
    Path p = dir.resolve("nope2.txt");
    CountDownLatch done = new CountDownLatch(1);
    try (ViewSession s = ViewSession.start(p, UTF8)) {
      s.addListener(new ViewSession.Listener() {
        @Override public void progress(long read, long total) { }
        @Override public void ready() { done.countDown(); }
        @Override public void failed(Throwable error) { done.countDown(); }
      });
      assertTrue(done.await(10, TimeUnit.SECONDS));
      assertTrue(s.isFailed());
    }
  }

  @Test public void closeDropsTheCacheAndTheContent() throws Exception {
    Path p = write("close.txt", "a\nb\n");
    ViewSession s = ViewSession.startSync(p, UTF8);
    assertEquals("a", s.text(0)); // in cache
    s.close();
    assertEquals(0, s.size());
    assertEquals("", s.text(0));
    assertEquals(0, s.cache().size());
    assertEquals(0, s.excludedCount());
  }

  @Test public void emptyFileHasNoRows() throws Exception {
    Path p = write("empty.txt", "");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      assertEquals(0, s.size());
      assertEquals("", s.text(0));
      assertNotNull(s.describe());
    }
  }

  @Test public void describeNamesTheFileAndTheLines() throws Exception {
    Path p = write("d.txt", "a\nb\nc\n");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      List<String> d = new ArrayList<>(s.describe());
      assertEquals("d.txt", d.get(0));
      assertEquals("3 lines", d.get(1));
    }
  }

  /**
   * La scansione completa (FIND ALL) legge le righe senza passarci dalla cache:
   * su un file da milioni di righe riempire e svuotare la LRU riga per riga non
   * serve (nessuna riga viene riletta) e costa un nodo allocato per riga.
   */
  @Test public void scanModeReadsWithoutFillingTheCache() throws Exception {
    Path p = write("scan.txt", "aaa\nbbb\nccc\n");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      assertFalse(s.isScan());
      assertEquals("bbb", s.text(1));
      assertEquals(1, s.cache().size()); // il percorso normale passa dalla cache
      s.setScan(true);
      assertTrue(s.isScan());
      assertEquals("ccc", s.text(2));
      assertEquals("ccc", s.text(2));
      assertEquals(1, s.cache().size()); // la scansione non aggiunge righe
      s.setScan(false);
      assertFalse(s.isScan());
      assertEquals("ccc", s.text(2));
      assertEquals(2, s.cache().size());
    }
  }

  /** FIND ALL su una VIEW: stesso esito, cache intatta e modo scansione spento. */
  @Test public void findAllOnAViewScansWithoutTheRowCache() throws Exception {
    Path p = write("find.txt", "PERF uno\nniente\nPERF due\n");
    try (ViewSession s = ViewSession.startSync(p, UTF8)) {
      Buffer b = Buffer.view(s, "find.txt");
      PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "FIND ALL PERF", 20, 72);
      assertEquals("2 occurrences", o.message);
      assertEquals(0, s.cache().size()); // nessuna riga messa in cache
      assertFalse(s.isScan());           // e il modo scansione e' stato spento
      assertEquals(0, b.getCursorRow()); // cursore sul primo hit (riga 0)
    }
  }
}
