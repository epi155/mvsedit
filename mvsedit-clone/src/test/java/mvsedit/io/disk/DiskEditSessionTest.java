package mvsedit.io.disk;

import mvsedit.highlight.Language;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.view.HighlightCache;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiskEditSessionTest {
  private static final long MB = 1024 * 1024;

  private Path source(Path dir, String... lines) throws Exception {
    Path p = dir.resolve("data.txt");
    Files.write(p, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
    return p;
  }

  private DiskEditSession open(Path file, Path dir) throws Exception {
    return DiskEditSession.openSync(file, StandardCharsets.UTF_8, dir.resolve("swap"), 64 * MB);
  }

  @Test void readsTheOriginalRows(@TempDir Path dir) throws Exception {
    Path f = source(dir, "ALPHA", "BETA", "GAMMA");
    try (DiskEditSession s = open(f, dir)) {
      assertTrue(s.isReady());
      assertEquals(3, s.size());
      assertEquals("ALPHA", s.text(0));
      assertEquals("GAMMA", s.text(2));
      assertFalse(s.hasChangedRows());
    }
  }

  @Test void editKeepsTheSourceRowsReadable(@TempDir Path dir) throws Exception {
    Path f = source(dir, "one", "two", "three");
    try (DiskEditSession s = open(f, dir)) {
      s.setText(1, "TWO", true);
      assertEquals("one", s.text(0)); // riga del file non toccata
      assertEquals("TWO", s.text(1)); // riscritta, stesso id
      assertEquals("three", s.text(2));
      assertEquals(3, s.size());
      assertTrue(s.hasChangedRows());
    }
  }

  @Test void insertAndRemoveRows(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    try (DiskEditSession s = open(f, dir)) {
      Line n = new Line("new");
      s.insert(1, n);
      assertEquals(4, s.size());
      assertEquals("a", s.text(0));
      assertEquals("new", s.text(1));
      assertEquals("b", s.text(2));
      assertEquals("c", s.text(3));

      s.remove(2);
      assertEquals(3, s.size());
      assertEquals("a", s.text(0));
      assertEquals("new", s.text(1));
      assertEquals("c", s.text(2));
    }
  }

  @Test void stableIdsFollowTheRows(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    try (DiskEditSession s = open(f, dir)) {
      long idB = s.idAt(1);
      s.insert(0, new Line("top"));
      assertEquals(2, s.rowOfId(idB)); // la riga del file si e' spostata
      assertEquals(idB, s.idAt(2));
      Line b = s.line(2);
      assertEquals(2, s.rowOf(b));
      assertEquals("b", b.getText());
    }
  }

  @Test void rowFlagsAreKeyedByStableId(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    try (DiskEditSession s = open(f, dir)) {
      s.setExcluded(1, true);
      s.setLabel(1, "LOOP");
      s.setHex(1, true);
      s.insert(0, new Line("x"));
      assertTrue(s.isExcluded(2)); // la riga "b" ha seguito il proprio id
      assertEquals("LOOP", s.label(2));
      assertTrue(s.isHex(2));
      assertFalse(s.isExcluded(0));
      assertEquals(2, s.excludedRunStart(2));
      assertEquals(2, s.excludedRunEnd(2));
    }
  }

  @Test void pendingRowsAreReported(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b");
    try (DiskEditSession s = open(f, dir)) {
      Line p = new Line("");
      p.setPendingInsert(true);
      s.insert(1, p);
      s.setPendingInsert(1, true);
      assertEquals(1, s.pendingRows().length);
      assertEquals(1, s.pendingRows()[0]);
      assertTrue(s.isPendingMulti(1) == false);
      s.setPendingMulti(1, true);
      assertEquals(1, s.pendingMultiRows().length);
    }
  }

  @Test void saveStreamsEveryRow(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    Path out = dir.resolve("out.txt");
    try (DiskEditSession s = open(f, dir)) {
      s.setText(0, "A", true);
      s.insert(3, new Line("d"));
      s.save(out, StandardCharsets.UTF_8);
      assertFalse(s.hasChangedRows());
      List<String> read = Files.readAllLines(out, StandardCharsets.UTF_8);
      assertEquals(List.of("A", "b", "c", "d"), read);
      assertEquals("A", s.text(0));
    }
  }

  @Test void saveReportsProgressPerRow(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    try (DiskEditSession s = open(f, dir)) {
      List<long[]> seen = new java.util.ArrayList<>();
      s.save(dir.resolve("p.txt"), StandardCharsets.UTF_8,
          (done, total) -> seen.add(new long[] { done, total }));
      assertEquals(3, seen.size());
      assertEquals(1, seen.get(0)[0]);
      assertEquals(3, seen.get(2)[0]);
      assertEquals(3, seen.get(2)[1]);
    }
  }

  @Test void journalSpillKeepsMemorySmallAndTextCorrect(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    Path out = dir.resolve("out.txt");
    try (DiskEditSession s = open(f, dir)) {
      s.setText(0, "FIRST", true);
      s.setText(1, "SECOND", true);
      s.setText(2, "THIRD", true);
      assertTrue(s.memoryBytes() > 0);
      s.setTextBudget(0); // forza lo spill di tutto il testo modificato
      assertEquals(0, s.memoryBytes());
      assertTrue(s.journalBytes() > 0);
      assertEquals("FIRST", s.text(0));
      assertEquals("SECOND", s.text(1));
      assertEquals("THIRD", s.text(2));
      s.save(out, StandardCharsets.UTF_8);
      assertEquals(List.of("FIRST", "SECOND", "THIRD"),
          Files.readAllLines(out, StandardCharsets.UTF_8));
    }
  }

  @Test void editTheSpilledTextAgain(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b");
    try (DiskEditSession s = open(f, dir)) {
      s.setText(0, "first", true);
      s.setTextBudget(0);
      assertEquals("first", s.text(0));
      s.setTextBudget(64 * MB); // di nuovo spazio in memoria
      s.setText(0, "again", true);
      assertEquals("again", s.text(0));
      // la cella riscritta e' di nuovo in memoria, il journal vecchio e' orfano
      assertTrue(s.memoryBytes() > 0);
    }
  }

  @Test void spilledTextIsEncryptedOnDisk(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b");
    Path swap = dir.resolve("swap");
    String secret = "SEGRETO DEL DATASET";
    try (DiskEditSession s = DiskEditSession.openSync(f, StandardCharsets.UTF_8, swap, 64 * MB)) {
      s.setText(0, secret, true);
      s.setTextBudget(0);
      assertTrue(s.journalBytes() > 0);
      assertEquals(secret, s.text(0)); // riletto e decifrato
      Path j = Files.list(swap).findFirst().orElseThrow();
      byte[] disk = Files.readAllBytes(j);
      assertFalse(contains(disk, secret.getBytes(StandardCharsets.UTF_16BE)));
      assertEquals(secret, s.text(0));
    }
  }

  private static boolean contains(byte[] haystack, byte[] needle) {
    outer:
    for (int i = 0; i + needle.length <= haystack.length; i++) {
      for (int k = 0; k < needle.length; k++) {
        if (haystack[i + k] != needle[k]) continue outer;
      }
      return true;
    }
    return false;
  }

  @Test void emptyFileHasOneEmptyRow(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("empty.txt");
    Files.write(f, new byte[0]);
    try (DiskEditSession s = open(f, dir)) {
      assertEquals(1, s.size());
      assertEquals("", s.text(0));
    }
  }

  @Test void bufferIntegrationEditsAndSaves(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    Path out = dir.resolve("out.txt");
    DiskEditSession s = open(f, dir);
    Buffer b = Buffer.disk(s, "data.txt");
    assertEquals(3, b.size());
    assertEquals("b", b.text(1));
    assertFalse(b.isView());
    assertTrue(b.isDiskEdit());

    b.snapshot();
    b.setText(1, "B");
    b.insertLine(0, new Line("top"));
    assertEquals("top", b.text(0));
    assertEquals("B", b.text(2));
    assertEquals(2, b.indexOf(b.line(2)));

    b.undo();
    assertEquals(3, b.size());
    assertEquals("b", b.text(1));
    b.redo();
    assertEquals(4, b.size());
    assertEquals("B", b.text(2));

    s.save(out, StandardCharsets.UTF_8);
    assertEquals(List.of("top", "a", "B", "c"),
        Files.readAllLines(out, StandardCharsets.UTF_8));
    b.closeView();
  }

  @Test void bufferSaveGoesThroughTheAdapter(@TempDir Path dir) throws Exception {
    Path f = source(dir, "one", "two");
    DiskEditSession s = open(f, dir);
    Buffer b = Buffer.disk(s, "data.txt");
    b.setText(0, "ONE");
    b.touch();
    Path out = dir.resolve("saved.txt");
    new mvsedit.io.FreeTextAdapter(StandardCharsets.UTF_8).save(b, out);
    assertEquals(List.of("ONE", "two"), Files.readAllLines(out, StandardCharsets.UTF_8));
    assertFalse(b.isDirty());
    b.closeView();
  }

  @Test void findAndChangeWorkOnDisk(@TempDir Path dir) throws Exception {
    Path f = source(dir, "aaa one", "two", "aaa three");
    try (DiskEditSession s = open(f, dir)) {
      Buffer b = Buffer.disk(s, "data.txt");
      mvsedit.primary.PrimaryEngine e = new mvsedit.primary.PrimaryEngine();
      assertTrue(e.exec(b, "FIND aaa", 20, 72).message.contains("line 1"));
      assertEquals(0, b.getCursorRow());

      mvsedit.primary.PrimaryEngine.Outcome o = e.locateChange(b, "CHANGE ALL aaa xxx", 20);
      assertTrue(o.message.contains("2 occurrences"), o.message);
      assertEquals("aaa one", b.text(0));
      mvsedit.primary.PrimaryEngine.Outcome r = e.exec(b, "RCHANGE", 20, 72);
      assertTrue(r.ok, r.message);
      assertEquals("xxx one", b.text(0));
      assertEquals("two", b.text(1));
      assertEquals("xxx three", b.text(2));

      // undo dell'intero blocco: torna il testo del file originale
      assertTrue(b.undo());
      assertEquals("aaa one", b.text(0));
      assertEquals("aaa three", b.text(2));
    }
  }

  @Test void excludeAllAndHideRemoveRowsOnDisk(@TempDir Path dir) throws Exception {
    Path f = source(dir, "keep", "drop me", "keep too");
    try (DiskEditSession s = open(f, dir)) {
      Buffer b = Buffer.disk(s, "data.txt");
      mvsedit.primary.PrimaryEngine e = new mvsedit.primary.PrimaryEngine();
      e.exec(b, "EXCLUDE ALL drop", 20, 72);
      assertTrue(b.isExcluded(1));
      assertFalse(b.isExcluded(0));

      mvsedit.primary.PrimaryEngine.Outcome d = e.exec(b, "DELETE ALL X", 20, 72);
      assertTrue(d.ok, d.message);
      assertEquals(2, b.size());
      assertEquals("keep", b.text(0));
      assertEquals("keep too", b.text(1));
    }
  }

  @Test void highlighterUsesABoundedWindowNotTheWholeFile(@TempDir Path dir) throws Exception {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 50_000; i++) sb.append("line ").append(i).append('\n');
    Path f = dir.resolve("many.txt");
    Files.write(f, sb.toString().getBytes(StandardCharsets.UTF_8));
    try (DiskEditSession s = open(f, dir)) {
      Buffer b = Buffer.disk(s, "many.txt");
      assertEquals(50_000, b.size());
      HighlightCache cache = new HighlightCache();
      int row = 40_000;
      cache.tokens(b, Language.COBOL, Set.of(row), row);
      // senza la finestra limitata avrebbe lessato 40.001 righe
      assertTrue(cache.lastLexed() <= 10, "lexed " + cache.lastLexed());
      assertTrue(cache.cachedRows() < 10);
    }
  }

  @Test void staleJournalsOfDeadProcessesAreRemoved(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a");
    Path swap = dir.resolve("swap");
    Files.createDirectories(swap);
    Path stale = swap.resolve("edit-999999999-dead.jrnl");
    Files.write(stale, new byte[0]);
    Path live = swap.resolve("edit-" + ProcessHandle.current().pid() + "-mine.jrnl");
    Files.write(live, new byte[0]);
    try (DiskEditSession s = DiskEditSession.openSync(f, StandardCharsets.UTF_8, swap, 64 * MB)) {
      assertFalse(Files.exists(stale));
      assertTrue(Files.exists(live)); // di un processo vivo non si tocca nulla
    }
  }

  @Test void closeDeletesTheJournal(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a");
    Path swap = dir.resolve("swap");
    DiskEditSession s = DiskEditSession.openSync(f, StandardCharsets.UTF_8, swap, 64 * MB);
    s.setText(0, "changed", true);
    s.setTextBudget(0);
    assertNotNull(Files.list(swap).findFirst().orElse(null));
    s.close();
    assertTrue(Files.list(swap).findAny().isEmpty());
  }
}
