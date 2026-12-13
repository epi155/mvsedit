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
}
