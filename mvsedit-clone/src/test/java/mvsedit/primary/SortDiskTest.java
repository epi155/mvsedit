package mvsedit.primary;

import mvsedit.io.disk.DiskEditSession;
import mvsedit.model.Buffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SORT su un buffer in EDIT su disco (piece table + journal): l'ordine, i flag
 * che viaggiano con il dato, l'undo e il salvataggio.
 */
class SortDiskTest {
  private static final long MB = 1024 * 1024;

  private Path source(Path dir, String... lines) throws Exception {
    Path p = dir.resolve("data.txt");
    Files.write(p, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
    return p;
  }

  private DiskEditSession open(Path file, Path dir) throws Exception {
    return DiskEditSession.openSync(file, StandardCharsets.UTF_8, dir.resolve("swap"), 64 * MB);
  }

  private PrimaryEngine.Outcome sort(Buffer b, String cmd) {
    return new PrimaryEngine().exec(b, cmd, 20, 72);
  }

  @Test void sortsADiskEditBuffer(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "c", "a", "b"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      assertTrue(sort(b, "SORT").ok);
      assertEquals("a", b.text(0));
      assertEquals("b", b.text(1));
      assertEquals("c", b.text(2));
      assertTrue(b.isDirty());
    }
  }

  @Test void flagsTravelWithTheDataAcrossASwap(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "b", "a"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      b.line(0).setLabel("BB");
      b.line(0).setExcluded(true);
      b.line(1).setLabel("AA");
      b.line(1).setChangeFlag("==CHG>");

      assertTrue(sort(b, "SORT").ok);

      assertEquals("a", b.text(0));
      assertEquals("AA", b.line(0).getLabel());
      assertFalse(b.line(0).isExcluded());
      assertEquals("==CHG>", b.line(0).getChangeFlag());

      assertEquals("b", b.text(1));
      assertEquals("BB", b.line(1).getLabel());
      assertTrue(b.line(1).isExcluded());
      assertNull(b.line(1).getChangeFlag());
    }
  }

  @Test void aFixedPointKeepsItsFlags(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "a", "b", "c"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      b.line(1).setLabel("KEEP");
      b.line(1).setExcluded(true);
      b.line(1).setChangeFlag("==CHG>");

      assertTrue(sort(b, "SORT").ok); // gia' ordinato: ogni riga resta al suo posto
      assertEquals("b", b.text(1));
      assertEquals("KEEP", b.line(1).getLabel());
      assertTrue(b.line(1).isExcluded());
      assertEquals("==CHG>", b.line(1).getChangeFlag());
    }
  }

  @Test void xSortsOnlyTheExcludedLines(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "c", "a", "b"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      b.line(0).setExcluded(true);
      b.line(2).setExcluded(true);

      assertTrue(sort(b, "SORT X").ok);
      assertEquals("b", b.text(0));
      assertEquals("a", b.text(1));
      assertEquals("c", b.text(2));
      assertTrue(b.line(0).isExcluded());
      assertFalse(b.line(1).isExcluded());
      assertTrue(b.line(2).isExcluded());
    }
  }

  @Test void onlyTheBoundedColumnsMove(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "2bbb9", "1aaa9"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      assertTrue(new PrimaryEngine().exec(b, "BOUNDS 2 4", 20, 72).ok);

      assertTrue(sort(b, "SORT").ok);
      assertEquals("2aaa9", b.text(0));
      assertEquals("1bbb9", b.text(1));
    }
  }

  @Test void theDiskSortCanBeUndone(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "c", "a", "b"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      assertTrue(sort(b, "SORT").ok);
      assertTrue(b.undo());
      assertEquals("c", b.text(0));
      assertEquals("a", b.text(1));
      assertEquals("b", b.text(2));
      assertFalse(b.isDirty());
    }
  }

  @Test void aSmallFilteredSortOnDiskUsesTheInMemoryPath(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "b", "a", "b", "a", "c"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine.Outcome out = sort(b, "SORT UNIQUE"); // piccolo: percorso in memoria
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - 2 duplicates removed", out.message);
      assertEquals(3, b.size());
      assertEquals("a", b.text(0));
      assertEquals("b", b.text(1));
      assertEquals("c", b.text(2));

      assertTrue(b.undo());
      assertEquals(5, b.size());
      assertEquals("b", b.text(0));

      assertTrue(b.redo());
      Path saved = dir.resolve("filtered.txt");
      s.save(saved, StandardCharsets.UTF_8);
      assertEquals("a\nb\nc\n", new String(Files.readAllBytes(saved), StandardCharsets.UTF_8));
    }
  }

  @Test void theSortSurvivesSpillsToTheJournal(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "c", "a", "b"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      s.setTextBudget(32); // tutto il testo modificato va nel journal cifrato

      assertTrue(sort(b, "SORT").ok);
      assertEquals("a", b.text(0));
      assertEquals("b", b.text(1));
      assertEquals("c", b.text(2));
      assertTrue(s.journalBytes() > 0);
    }
  }

  @Test void savesTheSortedFile(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "c", "a", "b"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      assertTrue(sort(b, "SORT").ok);

      Path out = dir.resolve("sorted.txt");
      s.save(out, StandardCharsets.UTF_8);
      assertEquals("a\nb\nc\n", new String(Files.readAllBytes(out), StandardCharsets.UTF_8));
    }
  }

  /** Righe pseudo-casuali ma con confronto lessicografico noto. */
  private String[] manyRows(int n) {
    String[] out = new String[n];
    for (int i = 0; i < n; i++) out[i] = String.format("%05d-%05d", (i * 7919) % n, i);
    return out;
  }

  @Test void aRangeOverTheMemoryBudgetUsesTheExternalMerge(@TempDir Path dir) throws Exception {
    String[] rows = manyRows(40_000);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0; // budget minimo: il range supera la guardia in memoria
      PrimaryEngine.Outcome out = e.exec(b, "SORT", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - too large for UNDO", out.message);
      assertTrue(b.text(0).compareTo(b.text(1)) <= 0);
      assertTrue(b.text(39_998).compareTo(b.text(39_999)) <= 0);
      assertEquals("00000-00000", b.text(0));
      // la storia undo e' stata scartata, il buffer resta modificato
      assertFalse(b.undo());
      assertTrue(b.isDirty());
    }
  }

  @Test void theExternalMergeHonoursTheDirectionOfEachField(@TempDir Path dir) throws Exception {
    String[] rows = new String[40_000];
    for (int i = 0; i < rows.length; i++) rows[i] = String.format("%05d-%05d", i % 500, i);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT A 1 5 D 7 11", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals("00000-39500", b.text(0));
      assertEquals("00000-39000", b.text(1));
      assertEquals("00000-00000", b.text(79));
      assertEquals("00499-39999", b.text(39_920));
    }
  }

  @Test void theExternalMergeHonoursExclusionAndBounds(@TempDir Path dir) throws Exception {
    String[] rows = new String[40_000];
    for (int i = 0; i < rows.length; i++) rows[i] = "p" + String.format("%05d", (i * 7919) % rows.length);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      for (int i = 0; i < b.size(); i++) if (i % 20 != 0) b.line(i).setExcluded(true);
      assertTrue(new PrimaryEngine().exec(b, "BOUNDS 2 6", 20, 72).ok);
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      // X: partecipano solo le righe escluse (la maggior parte), il tratto 2-6 si sposta
      PrimaryEngine.Outcome out = e.exec(b, "SORT X", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - too large for UNDO", out.message);
      assertFalse(b.line(0).isExcluded());
      assertTrue(b.line(1).isExcluded());
      // le righe non partecipanti restano al loro posto, testo compreso
      assertEquals(rows[0], b.text(0));
      assertEquals(rows[20], b.text(20));
      assertTrue(b.text(1).startsWith("p"));
      assertEquals(6, b.text(1).length());
    }
  }

  @Test void anInterruptedExternalSortLeavesTheBufferAlone(@TempDir Path dir) throws Exception {
    String[] rows = manyRows(40_000);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      e.setPump(() -> true); // Esc premuto subito
      PrimaryEngine.Outcome out = e.exec(b, "SORT", 20, 72);
      assertFalse(out.ok);
      assertEquals("Sort interrupted", out.message);
      assertEquals(rows[0], b.text(0));
      assertEquals(rows[1], b.text(1));
      assertFalse(b.isDirty());
    }
  }

  @Test void theExternalSortSavesAndClosesItsOrderFiles(@TempDir Path dir) throws Exception {
    String[] rows = manyRows(40_000);
    Path swap = dir.resolve("swap");
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      assertTrue(e.exec(b, "SORT", 20, 72).ok);
      Path out = dir.resolve("sorted.txt");
      s.save(out, StandardCharsets.UTF_8);
      String[] saved = new String(Files.readAllBytes(out), StandardCharsets.UTF_8)
          .split("\n");
      assertEquals(40_000, saved.length);
      assertEquals("00000-00000", saved[0]);
      assertTrue(saved[0].compareTo(saved[1]) <= 0);
    }
    try (var files = Files.list(swap)) {
      assertEquals(0, files.filter(p -> p.getFileName().toString().endsWith(".ord")).count());
    }
  }

  // ---- UNIQUE / duplicate options on the external path ---------------------

  /** 40000 righe su 500 chiavi (colonne 1-3), 80 righe per chiave. */
  private String[] duplicatedKeys(int n, int keys) {
    String[] out = new String[n];
    for (int i = 0; i < n; i++) out[i] = String.format("%03d-%05d", i % keys, i);
    return out;
  }

  @Test void theExternalUniqueCompactsTheRange(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(40_000, 500);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0; // merge esterno
      PrimaryEngine.Outcome out = e.exec(b, "SORT UNIQUE 1 3", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - 39500 duplicates removed - too large for UNDO", out.message);
      assertEquals(500, b.size());
      // stabile: la prima riga di ogni chiave e' quella con l'indice piu' basso
      assertEquals("000-00000", b.text(0));
      assertEquals("001-00001", b.text(1));
      assertEquals("499-00499", b.text(499));
      assertTrue(b.isDirty());
      assertFalse(b.undo()); // la storia undo e' stata scartata

      Path saved = dir.resolve("unique.txt");
      s.save(saved, StandardCharsets.UTF_8);
      String[] lines = new String(Files.readAllBytes(saved), StandardCharsets.UTF_8).split("\n");
      assertEquals(500, lines.length);
      assertEquals("000-00000", lines[0]);
    }
  }

  @Test void theExternalUniqueLastKeepsTheLastOfEachKey(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(40_000, 500);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT UNIQUE LAST 1 3", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals(500, b.size());
      // l'ultima riga con chiave 000 e' i = 39500 (il piu' grande < 40000
      // con i % 500 == 0); la chiave 499 finisce con i = 39999.
      assertEquals("000-39500", b.text(0));
      assertEquals("499-39999", b.text(499));
    }
  }

  @Test void theExternalAllDupsKeepsTheWholeBlocks(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(40_000, 500);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT ALLDUPS 1 3", 20, 72);
      assertTrue(out.ok, out.message);
      // tutte le chiavi sono duplicate: nessuna riga sparisce
      assertEquals(40_000, b.size());
      assertEquals("Sorted - 0 rows removed (ALLDUPS) - too large for UNDO", out.message);
      assertEquals("000-00000", b.text(0));
      assertEquals("499-39999", b.text(39_999));
    }
  }

  @Test void theExternalFirstDupKeepsOneRowPerDuplicatedKey(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(40_000, 500);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT FIRSTDUP 1 3", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals(500, b.size());
      assertEquals("000-00000", b.text(0));
    }
  }

  @Test void theExternalFirstDupWithNoDuplicateLeavesTheFileAlone(@TempDir Path dir) throws Exception {
    String[] rows = manyRows(40_000); // chiave = record intero, tutte diverse
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT FIRSTDUP", 20, 72);
      assertFalse(out.ok);
      assertEquals(SortSpec.noDuplicates("FIRSTDUP"), out.message);
      assertEquals(rows[0], b.text(0));
      assertEquals(rows[39_999], b.text(39_999));
      assertFalse(b.isDirty());
    }
  }

  @Test void theExternalFilterRefusesANarrowBounds(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(40_000, 500);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      assertTrue(new PrimaryEngine().exec(b, "BOUNDS 2 6", 20, 72).ok);
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT UNIQUE 2 6", 20, 72);
      assertFalse(out.ok);
      assertEquals(SortSpec.boundsRefusal("UNIQUE"), out.message);
      assertFalse(b.isDirty());
    }
  }

  @Test void theExternalFilterWorksOnFixedRecords(@TempDir Path dir) throws Exception {
    int n = 40_000, lrecl = 8;
    byte[] data = new byte[n * lrecl];
    for (int i = 0; i < n; i++) {
      byte[] row = String.format("%03d-%04d", i % 500, i).getBytes(StandardCharsets.ISO_8859_1);
      System.arraycopy(row, 0, data, i * lrecl, lrecl);
    }
    Path file = dir.resolve("fixed.dat");
    Files.write(file, data);
    try (DiskEditSession s = DiskEditSession.openFixed(file, StandardCharsets.ISO_8859_1, lrecl,
        dir.resolve("swap"), 64 * MB)) {
      Buffer b = Buffer.disk(s, "FIXED");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT UNIQUE 1 3", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals(500, b.size());
      assertEquals("000-0000", b.text(0));
      assertEquals("499-0499", b.text(499));

      Path saved = dir.resolve("unique.dat");
      s.saveFixed(saved, null);
      byte[] got = Files.readAllBytes(saved);
      assertEquals(500 * lrecl, got.length);
      assertEquals("000-0000", new String(got, 0, lrecl, StandardCharsets.ISO_8859_1));
      assertEquals("499-0499", new String(got, 499 * lrecl, lrecl, StandardCharsets.ISO_8859_1));
    }
  }

  // ---- NODUPS on the external path ------------------------------------------

  /** Righe con le prime {@code duplicated} chiavi ripetute e le altre uniche. */
  private String[] someUniqueKeys(int n, int duplicated, int keys) {
    String[] out = new String[n];
    for (int i = 0; i < n; i++) {
      int k = i < duplicated ? i % keys : i;
      out[i] = String.format("%05d-%05d", k, i);
    }
    return out;
  }

  @Test void theExternalNodupsKeepsOnlyTheUniqueKeys(@TempDir Path dir) throws Exception {
    String[] rows = someUniqueKeys(40_000, 39_000, 390);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT NODUPS 1 5", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals(1_000, b.size());
      assertEquals("Sorted - 39000 rows removed (NODUPS) - too large for UNDO", out.message);
      assertEquals("39000-39000", b.text(0));
      assertEquals("39999-39999", b.text(999));
      assertTrue(b.isDirty());

      Path saved = dir.resolve("nodups.txt");
      s.save(saved, StandardCharsets.UTF_8);
      String[] lines = new String(Files.readAllBytes(saved), StandardCharsets.UTF_8).split("\n");
      assertEquals(1_000, lines.length);
      assertEquals("39000-39000", lines[0]);
    }
  }

  @Test void theExternalNodupsWithAllKeysDuplicatedRefuses(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(40_000, 500);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT NODUPS 1 3", 20, 72);
      assertFalse(out.ok);
      assertEquals(SortSpec.allDuplicates("NODUPS"), out.message);
      assertEquals(rows[0], b.text(0));
      assertEquals(rows[39_999], b.text(39_999));
      assertFalse(b.isDirty());
    }
  }

  @Test void theExternalNodupsWorksOnFixedRecords(@TempDir Path dir) throws Exception {
    int n = 40_000, lrecl = 11;
    byte[] data = new byte[n * lrecl];
    String[] rows = someUniqueKeys(n, 39_000, 390);
    for (int i = 0; i < n; i++) {
      byte[] row = rows[i].getBytes(StandardCharsets.ISO_8859_1);
      System.arraycopy(row, 0, data, i * lrecl, lrecl);
    }
    Path file = dir.resolve("fixed.dat");
    Files.write(file, data);
    try (DiskEditSession s = DiskEditSession.openFixed(file, StandardCharsets.ISO_8859_1, lrecl,
        dir.resolve("swap"), 64 * MB)) {
      Buffer b = Buffer.disk(s, "FIXED");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT NODUPS 1 5", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals(1_000, b.size());
      assertEquals("39000-39000", b.text(0));

      Path saved = dir.resolve("nodups.dat");
      s.saveFixed(saved, null);
      byte[] got = Files.readAllBytes(saved);
      assertEquals(1_000 * lrecl, got.length);
      assertEquals("39000-39000", new String(got, 0, lrecl, StandardCharsets.ISO_8859_1));
    }
  }

  // ---- INREC / OUTREC -----------------------------------------------------

  @Test void aSmallDiskSortAppliesInrecAndCanBeUndone(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "CCCC3333", "AAAA1111", "BBBB2222"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      b.line(1).setLabel("A1"); // "AAAA1111"
      PrimaryEngine.Outcome out = sort(b, "SORT INREC(1,4,5,4,SEQNUM,3) 1 4");
      assertTrue(out.ok, out.message);
      assertEquals("AAAA1111002", b.text(0));
      assertEquals("BBBB2222003", b.text(1));
      assertEquals("CCCC3333001", b.text(2));
      assertEquals(11, b.getLrecl());
      assertEquals("A1", b.line(0).getLabel());
      Path saved = dir.resolve("inrec.txt");
      s.save(saved, StandardCharsets.UTF_8);
      assertEquals("AAAA1111002\nBBBB2222003\nCCCC3333001\n", Files.readString(saved));
      assertTrue(b.undo());
      assertEquals("CCCC3333", b.text(0));
      assertEquals("AAAA1111", b.text(1));
      assertEquals("BBBB2222", b.text(2));
      assertEquals("A1", b.line(1).getLabel());
    }
  }

  @Test void aSmallDiskFilteredOutrecNumbersTheKeptRows(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "b1", "a2", "b3", "a4"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine.Outcome out = sort(b, "SORT UNIQUE 1 1 OUTREC(SEQNUM,2,1,2)");
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - 2 duplicates removed", out.message);
      assertEquals(2, b.size());
      assertEquals("01a2", b.text(0));
      assertEquals("02b1", b.text(1));
      assertEquals(4, b.getLrecl());
      Path saved = dir.resolve("outrec.txt");
      s.save(saved, StandardCharsets.UTF_8);
      assertEquals("01a2\n02b1\n", Files.readString(saved));
      assertTrue(b.undo());
      assertEquals(4, b.size());
      assertEquals("b1", b.text(0));
    }
  }

  @Test void aSmallFixedDiskTransformIsRefusedWhenTheOutputIsTooWide(@TempDir Path dir)
      throws Exception {
    Path f = dir.resolve("fixed.dat");
    Files.write(f, "CCCC3333AAAA1111BBBB2222".getBytes(StandardCharsets.ISO_8859_1));
    try (DiskEditSession s = DiskEditSession.openFixed(
        f, StandardCharsets.ISO_8859_1, 8, dir.resolve("swap"), 64 * MB)) {
      Buffer b = Buffer.disk(s, "FIXED");
      PrimaryEngine.Outcome out = sort(b, "SORT INREC(1,4,5,4,SEQNUM,2) 1 1");
      assertFalse(out.ok);
      assertTrue(out.message.contains("exceeds FIXED record of 8 bytes"), out.message);
      assertEquals("CCCC3333", b.text(0));
      assertEquals("AAAA1111", b.text(1));
      assertEquals("BBBB2222", b.text(2));
      assertEquals(8, b.getLrecl());
      assertFalse(b.isDirty());
    }
  }

  @Test void aSmallFixedDiskTransformIsSavedZeroPadded(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("fixed.dat");
    Files.write(f, "CCCC3333AAAA1111BBBB2222".getBytes(StandardCharsets.ISO_8859_1));
    try (DiskEditSession s = DiskEditSession.openFixed(
        f, StandardCharsets.ISO_8859_1, 8, dir.resolve("swap"), 64 * MB)) {
      Buffer b = Buffer.disk(s, "FIXED");
      PrimaryEngine.Outcome out = sort(b, "SORT 1 4 OUTREC(SEQNUM,2,1,4)");
      assertTrue(out.ok, out.message);
      assertEquals("01AAAA", b.text(0));
      assertEquals("02BBBB", b.text(1));
      assertEquals("03CCCC", b.text(2));
      assertEquals(8, b.getLrecl());
      Path saved = dir.resolve("out.dat");
      s.saveFixed(saved, null);
      byte[] got = Files.readAllBytes(saved);
      assertEquals(24, got.length);
      assertEquals("01AAAA\0\0", new String(got, 0, 8, StandardCharsets.ISO_8859_1));
      assertEquals("03CCCC\0\0", new String(got, 16, 8, StandardCharsets.ISO_8859_1));
    }
  }

  @Test void theExternalDiskMergeAppliesInrecAndOutrecLazily(@TempDir Path dir) throws Exception {
    String[] rows = manyRows(40_000);
    Path swap = dir.resolve("swap");
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b,
          "SORT D 1 5 INREC(7,5,SEQNUM,5) OUTREC(SEQNUM,5,1,10)", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - too large for UNDO", out.message);
      assertEquals(40_000, b.size());
      assertEquals(15, b.getLrecl());
      assertEquals("000013999940000", b.text(0));
      assertEquals("400000000000001", b.text(39_999));
      assertFalse(b.undo());
      assertTrue(b.isDirty());
      Path saved = dir.resolve("transformed.txt");
      s.save(saved, StandardCharsets.UTF_8);
      String[] lines = Files.readString(saved).split("\n");
      assertEquals(40_000, lines.length);
      assertEquals("000013999940000", lines[0]);
      assertEquals("400000000000001", lines[39_999]);
    }
    try (var files = Files.list(swap)) {
      assertEquals(0, files.filter(p -> p.getFileName().toString().endsWith(".ord")).count());
    }
  }

  @Test void theExternalDiskUniqueWithOutrecNumbersTheKeptRows(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(40_000, 500);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT UNIQUE 1 3 OUTREC(SEQNUM,4,1,3)", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - 39500 duplicates removed - too large for UNDO", out.message);
      assertEquals(500, b.size());
      assertEquals(7, b.getLrecl());
      assertEquals("0001000", b.text(0));
      assertEquals("0500499", b.text(499));
      Path saved = dir.resolve("unique-out.txt");
      s.save(saved, StandardCharsets.UTF_8);
      String[] lines = Files.readString(saved).split("\n");
      assertEquals(500, lines.length);
      assertEquals("0001000", lines[0]);
      assertEquals("0500499", lines[499]);
    }
  }

  @Test void externalDiskOutrecOverflowLeavesTheBufferAlone(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(40_000, 500);
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT UNIQUE 1 3 OUTREC(SEQNUM,2,1,3)", 20, 72);
      assertFalse(out.ok);
      assertTrue(out.message.contains("SEQNUM 2 allows at most 99 rows"), out.message);
      assertEquals(40_000, b.size());
      assertEquals(rows[0], b.text(0));
      assertEquals(rows[1], b.text(1));
      assertEquals(9, b.getLrecl());
      assertFalse(b.isDirty());
    }
  }

  @Test void theExternalDiskFixedTransformIsSavedZeroPadded(@TempDir Path dir) throws Exception {
    int n = 40_000, lrecl = 10;
    byte[] data = new byte[n * lrecl];
    for (int i = 0; i < n; i++) {
      byte[] row = String.format("%03d-%04d", i % 500, i % 10_000)
          .getBytes(StandardCharsets.ISO_8859_1);
      System.arraycopy(row, 0, data, i * lrecl, row.length);
    }
    Path file = dir.resolve("fixed.dat");
    Files.write(file, data);
    try (DiskEditSession s = DiskEditSession.openFixed(file, StandardCharsets.ISO_8859_1, lrecl,
        dir.resolve("swap"), 64 * MB)) {
      Buffer b = Buffer.disk(s, "FIXED");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT 1 3 OUTREC(SEQNUM,5,5,4)", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals(n, b.size());
      assertEquals(10, b.getLrecl());
      assertEquals("000010000", b.text(0));
      assertEquals("400009999", b.text(n - 1));
      Path saved = dir.resolve("fixed-out.dat");
      s.saveFixed(saved, null);
      byte[] got = Files.readAllBytes(saved);
      assertEquals(n * lrecl, got.length);
      assertEquals("000010000\0", new String(got, 0, lrecl, StandardCharsets.ISO_8859_1));
      int last = (n - 1) * lrecl;
      assertEquals("400009999\0", new String(got, last, lrecl, StandardCharsets.ISO_8859_1));
    }
  }

  @Test void theExternalDiskFixedTransformRefusesAnOutputOverLrecl(@TempDir Path dir)
      throws Exception {
    int n = 40_000, lrecl = 10;
    byte[] data = new byte[n * lrecl];
    for (int i = 0; i < n; i++) {
      byte[] row = String.format("%03d-%04d", i % 500, i % 10_000)
          .getBytes(StandardCharsets.ISO_8859_1);
      System.arraycopy(row, 0, data, i * lrecl, row.length);
    }
    Path file = dir.resolve("fixed.dat");
    Files.write(file, data);
    try (DiskEditSession s = DiskEditSession.openFixed(file, StandardCharsets.ISO_8859_1, lrecl,
        dir.resolve("swap"), 64 * MB)) {
      Buffer b = Buffer.disk(s, "FIXED");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b, "SORT INREC(1,3,5,4,SEQNUM,5) 1 3", 20, 72);
      assertFalse(out.ok);
      assertTrue(out.message.contains("exceeds FIXED record of 10 bytes"), out.message);
      assertEquals("000-0000", b.text(0));
      assertEquals(lrecl, b.getLrecl());
      assertFalse(b.isDirty());
    }
  }

  // ---- INCLUDE / OMIT ------------------------------------------------------

  @Test void aSmallDiskConditionSortCanBeUndone(@TempDir Path dir) throws Exception {
    try (DiskEditSession s = open(source(dir, "c", "a", "b"), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      b.line(0).setLabel("DROP");
      b.line(1).setLabel("AA");
      b.line(2).setLabel("BB");
      PrimaryEngine.Outcome out = sort(b, "SORT INCLUDE(1,1,NE,'c')");
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - 1 row removed (INCLUDE)", out.message);
      assertEquals(2, b.size());
      assertEquals("a", b.text(0));
      assertEquals("b", b.text(1));
      assertEquals("AA", b.line(0).getLabel());
      assertEquals("BB", b.line(1).getLabel());

      Path saved = dir.resolve("cond.txt");
      s.save(saved, StandardCharsets.UTF_8);
      assertEquals("a\nb\n", Files.readString(saved));

      assertTrue(b.undo());
      assertEquals(3, b.size());
      assertEquals("c", b.text(0));
      assertEquals("DROP", b.line(0).getLabel());
      assertEquals("a", b.text(1));
      assertEquals("AA", b.line(1).getLabel());
      assertEquals("b", b.text(2));
      assertEquals("BB", b.line(2).getLabel());
      assertTrue(b.redo());
      assertEquals(2, b.size());
    }
  }

  @Test void theExternalDiskConditionAppliesInrecAndOutrecLazily(@TempDir Path dir)
      throws Exception {
    int n = 60_000;
    String[] rows = new String[n];
    for (int i = 0; i < n; i++) {
      int value = i % 2 == 0 ? n / 2 - i / 2 : i;
      rows[i] = (i % 2 == 0 ? "A" : "B") + String.format("%05d", value);
    }
    Path swap = dir.resolve("swap");
    try (DiskEditSession s = open(source(dir, rows), dir)) {
      Buffer b = Buffer.disk(s, "DATA");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b,
          "SORT INCLUDE(1,1,EQ,'A') INREC(1,6,SEQNUM,5) OUTREC(SEQNUM,5,1,11)", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - 30000 rows removed (INCLUDE) - too large for UNDO", out.message);
      assertEquals(30_000, b.size());
      assertEquals(16, b.getLrecl());
      assertEquals("00001A0000130000", b.text(0));
      assertEquals("30000A3000000001", b.text(29_999));
      assertFalse(b.undo());
      assertTrue(b.isDirty());

      Path saved = dir.resolve("condition-out.txt");
      s.save(saved, StandardCharsets.UTF_8);
      String[] lines = Files.readString(saved).split("\n");
      assertEquals(30_000, lines.length);
      assertEquals("00001A0000130000", lines[0]);
      assertEquals("30000A3000000001", lines[29_999]);
    }
    try (var files = Files.list(swap)) {
      assertEquals(0, files.filter(p -> p.getFileName().toString().endsWith(".ord")).count());
    }
  }

  @Test void theExternalDiskFixedConditionIsSavedZeroPadded(@TempDir Path dir)
      throws Exception {
    int n = 60_000, lrecl = 13;
    byte[] data = new byte[n * lrecl];
    for (int i = 0; i < n; i++) {
      String row = (i % 2 == 0 ? "A" : "B") + String.format("%05d", n - i);
      byte[] bytes = row.getBytes(StandardCharsets.ISO_8859_1);
      System.arraycopy(bytes, 0, data, i * lrecl, bytes.length);
    }
    Path file = dir.resolve("fixed.dat");
    Files.write(file, data);
    try (DiskEditSession s = DiskEditSession.openFixed(file, StandardCharsets.ISO_8859_1, lrecl,
        dir.resolve("swap"), 64 * MB)) {
      Buffer b = Buffer.disk(s, "FIXED");
      PrimaryEngine e = new PrimaryEngine();
      e.heap = () -> 0;
      PrimaryEngine.Outcome out = e.exec(b,
          "SORT INCLUDE(1,1,EQ,'A') INREC(1,6,SEQNUM,5)", 20, 72);
      assertTrue(out.ok, out.message);
      assertEquals("Sorted - 30000 rows removed (INCLUDE) - too large for UNDO", out.message);
      assertEquals(30_000, b.size());
      assertEquals(lrecl, b.getLrecl());
      assertEquals("A0000230000", b.text(0));
      assertEquals("A6000000001", b.text(29_999));

      Path saved = dir.resolve("fixed-condition.dat");
      s.saveFixed(saved, null);
      byte[] got = Files.readAllBytes(saved);
      assertEquals(30_000L * lrecl, got.length);
      assertEquals("A0000230000\0\0", new String(got, 0, lrecl, StandardCharsets.ISO_8859_1));
      int last = 29_999 * lrecl;
      assertEquals("A6000000001\0\0",
          new String(got, last, lrecl, StandardCharsets.ISO_8859_1));
    }
  }
}
