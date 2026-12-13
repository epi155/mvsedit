package mvsedit.control;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;

/**
 * File &gt; Open Recent: etichette, ordine, deduplica, tetto di 10, scadenza a
 * 90 giorni, persistenza e pulizia dei file spariti. Nessun accesso al nodo
 * reale delle preferenze (nodo temporaneo, rimosso a fine test).
 */
public class RecentFilesTest {
  private static final long T0 = 1_700_000_000_000L; // istante fisso, orologio iniettato

  private Preferences node(String name) {
    Preferences p = Preferences.userRoot().node("mvsedit/clone-test-recent-" + name);
    try { p.clear(); } catch (Exception ignored) { /* best effort */ }
    return p;
  }

  private static void drop(Preferences p) {
    try { p.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
  }

  @Test public void labelsShowNameDirectoryAndCharset() {
    RecentFiles.Entry text = new RecentFiles.Entry(
        Path.of("/home/john/Documents/foo.txt"), "UTF-8", 0, T0);
    assertEquals("foo.txt [/home/john/Documents] UTF-8", text.label());
    assertFalse(text.label().contains("/home/john/Documents/foo.txt"),
        "the file name must not be repeated");
    assertFalse(text.fixed());

    RecentFiles.Entry fixed = new RecentFiles.Entry(
        Path.of("/tmp/data.bin"), "IBM1047", 250, T0);
    assertEquals("data.bin [/tmp:250] IBM1047", fixed.label());
    assertTrue(fixed.fixed());
  }

  @Test public void aFileInTheRootShowsTheRootAsDirectory() {
    RecentFiles.Entry e = new RecentFiles.Entry(Path.of("/boot.ini"), "UTF-8", 0, T0);
    assertEquals("boot.ini [/] UTF-8", e.label());
  }

  @Test public void theNewestEntryComesFirstAndDuplicatesMoveUp() {
    Preferences p = node("order");
    try {
      RecentFiles r = new RecentFiles(p, () -> T0);
      r.add(Path.of("/tmp/a.txt"), "UTF-8", 0);
      r.add(Path.of("/tmp/b.txt"), "UTF-8", 0);
      assertEquals("b.txt", name(r, 0));
      r.add(Path.of("/tmp/a.txt"), "ISO-8859-1", 0);
      assertEquals(2, r.entries().size(), "the same file must not be listed twice");
      assertEquals("a.txt", name(r, 0));
      assertEquals("ISO-8859-1", r.entries().get(0).charset, "the latest charset wins");
    } finally { drop(p); }
  }

  @Test public void atMostTenEntriesAreKept() {
    Preferences p = node("cap");
    try {
      RecentFiles r = new RecentFiles(p, () -> T0);
      for (int i = 0; i < 12; i++) r.add(Path.of("/tmp/f" + i + ".txt"), "UTF-8", 0);
      assertEquals(RecentFiles.MAX, r.entries().size());
      assertEquals("f11.txt", name(r, 0));
      assertEquals("f2.txt", name(r, RecentFiles.MAX - 1));
      // persiste il taglio
      assertEquals(RecentFiles.MAX, new RecentFiles(p, () -> T0).entries().size());
    } finally { drop(p); }
  }

  @Test public void entriesOlderThanNinetyDaysAreDropped() {
    Preferences p = node("age");
    try {
      long[] clock = { T0 };
      RecentFiles r = new RecentFiles(p, () -> clock[0]);
      r.add(Path.of("/tmp/old.txt"), "UTF-8", 0);
      clock[0] = T0 + 89L * 24 * 60 * 60 * 1000;
      r.reload();
      assertEquals(1, r.entries().size(), "89 days is still recent");
      clock[0] = T0 + 91L * 24 * 60 * 60 * 1000;
      r.reload();
      assertTrue(r.entries().isEmpty(), "older than 90 days must be dropped");
    } finally { drop(p); }
  }

  @Test public void theFixedFormatAndCharsetArePersisted() {
    Preferences p = node("fixed");
    try {
      new RecentFiles(p, () -> T0).add(Path.of("/tmp/data.bin"), "IBM1047", 250);
      RecentFiles.Entry e = new RecentFiles(p, () -> T0).entries().get(0);
      assertEquals(250, e.lrecl);
      assertTrue(e.fixed());
      assertEquals("IBM1047", e.charset);
      assertEquals("/tmp/data.bin", e.path.toString());
    } finally { drop(p); }
  }

  @Test public void escapeRoundTripsAwkwardPaths() {
    RecentFiles.Entry e = new RecentFiles.Entry(
        Path.of("/tmp/with space/back\\slash\tand\ttabs\nnewline.txt"), "UTF-8", 0, T0);
    RecentFiles.Entry back = RecentFiles.decode(RecentFiles.encode(e));
    assertNotNull(back);
    assertEquals(e.path, back.path);
    assertEquals(e.openedAt, back.openedAt);
    assertEquals(e.charset, back.charset);
  }

  @Test public void malformedRecordsAreIgnored() {
    assertNull(RecentFiles.decode(null));
    assertNull(RecentFiles.decode(""));
    assertNull(RecentFiles.decode("not a record"));
    assertNull(RecentFiles.decode("1\t0\tUTF-8"));            // campo mancante
    assertNull(RecentFiles.decode("x\t0\tUTF-8\t/tmp/a"));    // timestamp non numerico
    assertNull(RecentFiles.decode("1\t-1\tUTF-8\t/tmp/a"));   // LRECL negativo
    assertNull(RecentFiles.decode("1\t0\tUTF-8\t"));          // path vuoto
  }

  @Test public void clearRemovesEveryEntryForAllWindows() {
    Preferences p = node("clear");
    try {
      RecentFiles a = new RecentFiles(p, () -> T0);
      a.add(Path.of("/tmp/a.txt"), "UTF-8", 0);
      a.add(Path.of("/tmp/b.txt"), "UTF-8", 0);
      a.clear();
      assertTrue(a.isEmpty());
      assertTrue(new RecentFiles(p, () -> T0).isEmpty());
    } finally { drop(p); }
  }

  @Test public void removeMissingDropsOnlyTheGoneFiles() {
    Preferences p = node("missing");
    try {
      RecentFiles r = new RecentFiles(p, () -> T0);
      r.add(Path.of("/tmp/gone.txt"), "UTF-8", 0);
      r.add(Path.of("/tmp/here.txt"), "UTF-8", 0);
      assertEquals(1, r.removeMissing(x -> x.endsWith("gone.txt")));
      assertEquals(1, r.entries().size());
      assertEquals("here.txt", name(r, 0));
      assertEquals(0, r.removeMissing(x -> false));
      assertEquals(1, new RecentFiles(p, () -> T0).entries().size());
    } finally { drop(p); }
  }

  @Test public void twoWindowsSeeEachOthersEntries() {
    Preferences p = node("shared");
    try {
      RecentFiles a = new RecentFiles(p, () -> T0);
      RecentFiles b = new RecentFiles(p, () -> T0);
      a.add(Path.of("/tmp/a.txt"), "UTF-8", 0);
      b.reload();
      assertEquals(1, b.entries().size());
      b.add(Path.of("/tmp/b.txt"), "UTF-8", 0);
      a.reload();
      assertEquals(2, a.entries().size());
      assertEquals("b.txt", name(a, 0));
    } finally { drop(p); }
  }

  @Test public void trimRemovesDuplicatesAndExpiredEntries() {
    long now = T0;
    List<RecentFiles.Entry> read = List.of(
        new RecentFiles.Entry(Path.of("/tmp/a.txt"), "UTF-8", 0, now),
        new RecentFiles.Entry(Path.of("/tmp/../tmp/a.txt"), "UTF-8", 0, now - 1),
        new RecentFiles.Entry(Path.of("/tmp/old.txt"), "UTF-8", 0, 0),
        new RecentFiles.Entry(Path.of("/tmp/ancient.txt"), "UTF-8", 0,
            now - 91L * 24 * 60 * 60 * 1000));
    List<RecentFiles.Entry> kept = RecentFiles.trim(read, now);
    assertEquals(1, kept.size());
    assertEquals("/tmp/a.txt", kept.get(0).path.toString());
  }

  private static String name(RecentFiles r, int i) {
    Path p = r.entries().get(i).path;
    return p.getFileName().toString();
  }
}
