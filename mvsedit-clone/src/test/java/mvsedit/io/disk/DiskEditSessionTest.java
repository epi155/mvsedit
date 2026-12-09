package mvsedit.io.disk;

import mvsedit.highlight.Language;
import mvsedit.io.SaveListener;
import mvsedit.io.view.FileLineReader;
import mvsedit.io.view.FixedLineReader;
import mvsedit.io.view.LineReader;
import mvsedit.io.view.RawLine;
import mvsedit.io.view.ViewSession;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.view.HighlightCache;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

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

  @Test void removeRangeDropsAWholeIntervalAtOnce(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c", "d", "e", "f");
    try (DiskEditSession s = open(f, dir)) {
      s.removeRange(1, 3);
      assertEquals(3, s.size());
      assertEquals("a", s.text(0));
      assertEquals("e", s.text(1));
      assertEquals("f", s.text(2));
      // boundaries shared with inserted cells and a range past the end
      s.insert(1, new Line("new"));
      s.removeRange(0, 2);
      assertEquals(2, s.size());
      assertEquals("e", s.text(0));
      assertEquals("f", s.text(1));
      s.removeRange(1, 100);
      assertEquals(1, s.size());
      assertEquals("e", s.text(0));
      s.removeRange(5, 1); // out of range: no-op
      assertEquals(1, s.size());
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

  @Test void saveRefusesARowWithAnEmbeddedLineBreak(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b");
    Path out = dir.resolve("bad.txt");
    try (DiskEditSession s = open(f, dir)) {
      s.setText(1, "due\nrighe", true);
      IOException e = assertThrows(IOException.class,
          () -> s.save(out, StandardCharsets.UTF_8));
      assertTrue(e.getMessage().contains("line 2"), e.getMessage());
      assertTrue(e.getMessage().contains("embedded line break"), e.getMessage());
      assertFalse(Files.exists(out), "nothing may be written");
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

  @Test void aCorruptJournalNeverDestroysTheFileOnSave(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b");
    Path out = dir.resolve("out.txt");
    try (DiskEditSession s = open(f, dir)) {
      s.setText(0, "FIRST", true);
      s.setTextBudget(0); // il testo finisce nel journal
      assertEquals(0, s.memoryBytes());
      Path j;
      try (Stream<Path> st = Files.list(dir.resolve("swap"))) {
        j = st.findFirst().orElseThrow();
      }
      // altera il payload cifrato del primo record: il tag GCM non torna piu'
      try (java.nio.channels.FileChannel ch =
               java.nio.channels.FileChannel.open(j, java.nio.file.StandardOpenOption.WRITE)) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(new byte[] {(byte) 0xFF});
        ch.write(b, 14);
      }
      // la riga si legge vuota, senza eccezioni, ma il testo e' segnalato perso
      assertEquals("", s.text(0));
      assertTrue(s.textLost());
      // ... e il salvataggio si rifiuta: il file originale resta intatto
      IOException ex = assertThrows(IOException.class,
          () -> s.save(out, StandardCharsets.UTF_8));
      assertTrue(ex.getMessage().contains("journal"));
      assertFalse(Files.exists(out));
      assertEquals(List.of("a", "b"), Files.readAllLines(f, StandardCharsets.UTF_8));
    }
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

  /** I temporanei rimasti nella cartella (un salvataggio fallito deve pulirli). */
  private static List<Path> tempFiles(Path dir) throws IOException {
    try (Stream<Path> stream = Files.list(dir)) {
      return stream.filter(p -> p.getFileName().toString().endsWith(".tmp"))
          .collect(Collectors.toList());
    }
  }

  @Test void aFailedRenameKeepsTheTextReadableAndTheOriginalIntact(@TempDir Path dir)
      throws Exception {
    Path f = source(dir, "a", "b", "c");
    try (DiskEditSession s = open(f, dir)) {
      s.setText(1, "B", true);
      s.setMoverForTest((tmp, target) -> { throw new IOException("file busy"); });
      IOException e = assertThrows(IOException.class, () -> s.save(f, StandardCharsets.UTF_8));
      assertEquals("file busy", e.getMessage());
      // il lettore e' stato riaperto: nessuna riga del file appare vuota
      assertEquals("a", s.text(0));
      assertEquals("B", s.text(1));
      assertEquals("c", s.text(2));
      assertTrue(s.hasChangedRows());
      assertEquals(List.of("a", "b", "c"), Files.readAllLines(f, StandardCharsets.UTF_8));
      assertTrue(tempFiles(dir).isEmpty(), "temporanei rimasti: " + tempFiles(dir));
    }
  }

  @Test void aRenameRetriedWithTheReaderClosedRebasesAndKeepsTheState(@TempDir Path dir)
      throws Exception {
    Path f = source(dir, "a", "b", "c");
    Assumptions.assumeTrue(f.getFileSystem().supportedFileAttributeViews().contains("posix"));
    Files.setPosixFilePermissions(f, PosixFilePermissions.fromString("rw-------"));
    try (DiskEditSession s = open(f, dir)) {
      s.setText(1, "B", true);
      s.insert(3, new Line("d"));
      s.setHex(0, true);
      s.setExcluded(2, true);
      s.setLabel(2, "END");
      s.setRulerAbove(1, true);
      s.setPendingInsert(3, true);

      AtomicInteger calls = new AtomicInteger();
      s.setMoverForTest((tmp, target) -> {
        if (calls.getAndIncrement() == 0) throw new IOException("busy");
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      });
      s.save(f, StandardCharsets.UTF_8);

      assertEquals(2, calls.get());
      assertEquals(List.of("a", "B", "c", "d"), Files.readAllLines(f, StandardCharsets.UTF_8));
      // dopo il rebase: righe leggibili e flag migrate sulla riga giusta
      assertEquals("a", s.text(0));
      assertEquals("B", s.text(1));
      assertEquals("c", s.text(2));
      assertEquals("d", s.text(3));
      assertTrue(s.isHex(0));
      assertTrue(s.isRulerAbove(1));
      assertTrue(s.isExcluded(2));
      assertEquals("END", s.label(2));
      assertTrue(s.isPendingInsert(3));
      assertFalse(s.hasChangedRows());
      // gli attributi del file sostituito sono rimasti quelli di prima
      assertEquals(PosixFilePermissions.fromString("rw-------"),
          Files.getPosixFilePermissions(f));

      // gli id positivi delle celle salvate non devono tornare su un nuovo insert
      s.insert(4, new Line("e"));
      assertFalse(s.isHex(4));
      assertFalse(s.isRulerAbove(4));
      assertFalse(s.isExcluded(4));
      assertNull(s.label(4));
      assertFalse(s.isPendingInsert(4));
      assertFalse(s.hasChangedRows());
    }
  }

  @Test void aFailedRenameToAnotherPathNeverRebasesOnIt(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b");
    Path out = dir.resolve("out.txt");
    try (DiskEditSession s = open(f, dir)) {
      s.setText(0, "A", true);
      s.setMoverForTest((tmp, target) -> { throw new IOException("no"); });
      assertThrows(IOException.class, () -> s.save(out, StandardCharsets.UTF_8));
      // il lettore non e' stato chiuso e la sessione legge ancora il file suo
      assertEquals("A", s.text(0));
      assertEquals("b", s.text(1));
      assertTrue(s.hasChangedRows());
      assertFalse(Files.exists(out));
      assertEquals(List.of("a", "b"), Files.readAllLines(f, StandardCharsets.UTF_8));
      assertTrue(tempFiles(dir).isEmpty(), "temporanei rimasti: " + tempFiles(dir));
    }
  }

  @Test void aFailedRenameReportsBothAttempts(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b");
    try (DiskEditSession s = open(f, dir)) {
      s.setText(0, "A", true);
      AtomicInteger calls = new AtomicInteger();
      s.setMoverForTest((tmp, target) -> {
        throw new IOException("busy " + (calls.getAndIncrement() + 1));
      });
      IOException e = assertThrows(IOException.class, () -> s.save(f, StandardCharsets.UTF_8));
      assertEquals(2, calls.get()); // chiuso il lettore, un solo nuovo tentativo
      assertEquals("busy 2", e.getMessage()); // l'eccezione vera, non la prima
      assertEquals(1, e.getSuppressed().length);
      assertEquals("busy 1", e.getSuppressed()[0].getMessage());
      assertEquals("A", s.text(0)); // lettore riaperto
      assertEquals("b", s.text(1));
      assertTrue(s.hasChangedRows());
      assertEquals(List.of("a", "b"), Files.readAllLines(f, StandardCharsets.UTF_8));
      assertTrue(tempFiles(dir).isEmpty(), "temporanei rimasti: " + tempFiles(dir));
    }
  }

  @Test void aFailedOpenSessionRefusesToSave(@TempDir Path dir) throws Exception {
    Path missing = dir.resolve("missing.txt");
    Path out = dir.resolve("out.txt");
    Files.writeString(out, "keep\n", StandardCharsets.UTF_8);
    try (DiskEditSession s = DiskEditSession.openSync(missing, StandardCharsets.UTF_8,
        dir.resolve("swap"), 64 * MB)) {
      assertTrue(s.isFailed());
      assertFalse(s.canSave());
      assertNotNull(s.saveBlockedReason());
      assertThrows(IOException.class, () -> s.save(out, StandardCharsets.UTF_8));
      assertThrows(IOException.class, () -> s.saveFixed(out, SaveListener.NONE));
      assertEquals("keep\n", Files.readString(out, StandardCharsets.UTF_8));
    }
    assertTrue(tempFiles(dir).isEmpty(), "temporanei rimasti: " + tempFiles(dir));
  }

  @Test void aReadFailureDuringSaveRefusesToWrite(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    Path out = dir.resolve("out.txt");
    Files.writeString(out, "keep\n", StandardCharsets.UTF_8);
    LineReader base = FileLineReader.open(f, StandardCharsets.UTF_8);
    ViewSession view = ViewSession.startWithReader(f, StandardCharsets.UTF_8, 0,
        new FailingReader(base, 1));
    try (DiskEditSession s = DiskEditSession.forTest(f, StandardCharsets.UTF_8, 0, view,
        dir.resolve("swap"))) {
      assertEquals("a", s.text(0)); // la riga 1 non e' ancora stata letta
      IOException e = assertThrows(IOException.class,
          () -> s.save(out, StandardCharsets.UTF_8));
      assertTrue(e.getMessage().contains("could not be read"), e.getMessage());
      // il target non e' stato toccato e la sessione non e' piu' salvabile
      assertEquals("keep\n", Files.readString(out, StandardCharsets.UTF_8));
      assertFalse(s.canSave());
      assertTrue(s.saveBlockedReason().contains("could not be read"));
    }
    assertTrue(tempFiles(dir).isEmpty(), "temporanei rimasti: " + tempFiles(dir));
  }

  @Test void aFixedRecordReadFailureNeverBecomesZeros(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("rec.dat");
    byte[] data = new byte[160]; // due record da 80
    Arrays.fill(data, (byte) 'X');
    Files.write(f, data);
    Path out = dir.resolve("out.dat");
    Files.writeString(out, "keep", StandardCharsets.ISO_8859_1);
    Charset latin = StandardCharsets.ISO_8859_1;
    LineReader base = FixedLineReader.open(f, latin, 80);
    ViewSession view = ViewSession.startWithReader(f, latin, 80,
        new FailingReader(base, 1));
    try (DiskEditSession s = DiskEditSession.forTest(f, latin, 80, view,
        dir.resolve("swap"))) {
      assertTrue(s.isFixed());
      assertEquals(80, s.lrecl());
      IOException e = assertThrows(IOException.class,
          () -> s.saveFixed(out, SaveListener.NONE));
      assertTrue(e.getMessage().contains("could not be read"), e.getMessage());
      assertEquals("keep", Files.readString(out, StandardCharsets.ISO_8859_1));
      assertFalse(s.canSave());
    }
    assertTrue(tempFiles(dir).isEmpty(), "temporanei rimasti: " + tempFiles(dir));
  }

  /** Lettore che delega tutto tranne una riga, che fallisce come un I/O rotto. */
  private static final class FailingReader implements LineReader {
    private final LineReader base;
    private final int failRow;

    FailingReader(LineReader base, int failRow) {
      this.base = base;
      this.failRow = failRow;
    }

    private void check(int row) throws IOException {
      if (row == failRow) throw new IOException("simulated read failure");
    }

    @Override public long size() { return base.size(); }
    @Override public Charset charset() { return base.charset(); }
    @Override public int lineCount() { return base.lineCount(); }
    @Override public int maxLineBytes() { return base.maxLineBytes(); }
    @Override public RawLine readLine(int row) throws IOException {
      check(row);
      return base.readLine(row);
    }
    @Override public byte[] readLinePrefix(int row, int maxBytes) throws IOException {
      check(row);
      return base.readLinePrefix(row, maxBytes);
    }
    @Override public String readText(int row, int maxBytes) throws IOException {
      check(row);
      return base.readText(row, maxBytes);
    }
    @Override public long lineStart(int row) throws IOException {
      check(row);
      return base.lineStart(row);
    }
    @Override public RawLine readNextLine(long pos) throws IOException {
      return base.readNextLine(pos);
    }
    @Override public RawLine readPrevLine(long pos) throws IOException {
      return base.readPrevLine(pos);
    }
    @Override public void close() throws IOException { base.close(); }
  }
}
