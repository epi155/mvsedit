package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SORT esterno automatico su un buffer in memoria: un range oltre il budget
 * non viene piu' rifiutato, ma ordinato con il merge esterno cifrato e
 * applicato sul posto.
 */
class SortInMemoryTest {
  private static final int N = 50_000;

  private static Buffer buf(String[] rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    b.scanLrecl();
    return b;
  }

  private static String[] manyRows(int n) {
    String[] out = new String[n];
    for (int i = 0; i < n; i++) out[i] = String.format("%05d-%05d", (i * 7919) % n, i);
    return out;
  }

  private static String[] duplicatedKeys(int n, int keys) {
    String[] out = new String[n];
    for (int i = 0; i < n; i++) out[i] = String.format("%03d-%05d", i % keys, i);
    return out;
  }

  private static PrimaryEngine engine(Path swap) {
    PrimaryEngine e = new PrimaryEngine();
    e.heap = () -> 0; // budget minimo: il range esce dal percorso in memoria
    e.sortSwapDir = () -> swap;
    return e;
  }

  private static void assertNoTempFiles(Path swap) throws Exception {
    if (!Files.exists(swap)) return;
    try (var files = Files.list(swap)) {
      assertEquals(0, files.filter(p -> {
        String n = p.getFileName().toString();
        return n.endsWith(".run") || n.endsWith(".ord");
      }).count());
    }
  }

  @Test void aLargeInMemoryRangeUsesTheExternalMerge(@TempDir Path dir) throws Exception {
    String[] rows = manyRows(N);
    Buffer b = buf(rows);
    Path swap = dir.resolve("swap");
    PrimaryEngine e = engine(swap);
    PrimaryEngine.Outcome out = e.exec(b, "SORT", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals("Sorted - too large for UNDO", out.message);
    assertEquals(rows.length, b.size());
    assertEquals("00000-00000", b.text(0));
    String max = rows[0];
    for (String row : rows) if (row.compareTo(max) > 0) max = row;
    assertTrue(b.text(0).compareTo(b.text(1)) <= 0);
    assertTrue(b.text(N - 2).compareTo(b.text(N - 1)) <= 0);
    assertEquals(max, b.text(N - 1));
    assertTrue(b.isDirty());
    assertFalse(b.undo(), "la storia undo viene scartata");
    assertNoTempFiles(swap);
  }

  @Test void flagsTravelWithTheData(@TempDir Path dir) throws Exception {
    String[] rows = manyRows(N);
    Buffer b = buf(rows);
    int source = 123;
    b.line(source).setLabel("MARK");
    b.line(source).setExcluded(true);
    b.line(source).setChangeFlag("==CHG>");
    PrimaryEngine e = engine(dir.resolve("swap"));
    PrimaryEngine.Outcome out = e.exec(b, "SORT", 20, 72);
    assertTrue(out.ok, out.message);
    boolean found = false;
    for (int i = 0; i < b.size(); i++) {
      if (rows[source].equals(b.text(i))) {
        assertEquals("MARK", b.line(i).getLabel());
        assertTrue(b.line(i).isExcluded());
        assertEquals("==CHG>", b.line(i).getChangeFlag());
        found = true;
        break;
      }
    }
    assertTrue(found);
  }

  @Test void partialBoundsMoveOnlyTheBoundedPart(@TempDir Path dir) throws Exception {
    String[] rows = new String[N];
    for (int i = 0; i < N; i++) {
      int v = (i * 7919) % N;
      rows[i] = "xx" + String.format("%05d", v) + "yy";
    }
    Buffer b = buf(rows);
    assertTrue(new PrimaryEngine().exec(b, "BOUNDS 3 7", 20, 72).ok);
    PrimaryEngine e = engine(dir.resolve("swap"));
    PrimaryEngine.Outcome out = e.exec(b, "SORT", 20, 72);
    assertTrue(out.ok, out.message);
    // ordinamento del tratto 3-7: 00000..49999 in ordine crescente
    assertEquals("xx00000yy", b.text(0));
    assertEquals("xx49999yy", b.text(N - 1));
    // prefisso/suffisso degli slot restano quelli originali
    for (int i = 0; i < N; i++) {
      String got = b.text(i);
      assertEquals(rows[i].substring(0, 2), got.substring(0, 2));
      assertEquals("yy", got.substring(7));
    }
  }

  @Test void exclusionKeepsNonParticipatingRowsInPlace(@TempDir Path dir) throws Exception {
    String[] rows = new String[N];
    for (int i = 0; i < N; i++) rows[i] = "p" + String.format("%05d", (i * 7919) % N) + "z";
    Buffer b = buf(rows);
    for (int i = 0; i < b.size(); i++) if (i % 20 != 0) b.line(i).setExcluded(true);
    PrimaryEngine e = engine(dir.resolve("swap"));
    PrimaryEngine.Outcome out = e.exec(b, "SORT X", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals("Sorted - too large for UNDO", out.message);
    // le righe non escluse (i % 20 == 0) non partecipano e restano ferme
    assertEquals(rows[0], b.text(0));
    assertEquals(rows[20], b.text(20));
    assertFalse(b.line(0).isExcluded());
    assertTrue(b.line(1).isExcluded());
    assertTrue(b.text(1).compareTo(b.text(2)) <= 0);
  }

  @Test void filteredSortCompactsTheRangeAndRemovesTheTail(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(N, 500);
    Buffer b = buf(rows);
    PrimaryEngine e = engine(dir.resolve("swap"));
    PrimaryEngine.Outcome out = e.exec(b, "SORT UNIQUE 1 3", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals("Sorted - " + (N - 500) + " duplicates removed - too large for UNDO",
        out.message);
    assertEquals(500, b.size());
    assertEquals("000-00000", b.text(0));
    assertEquals("001-00001", b.text(1));
    assertEquals("499-00499", b.text(499));
    assertTrue(b.isDirty());
    assertFalse(b.undo());
    assertNoTempFiles(dir.resolve("swap"));
  }

  @Test void anInterruptedInMemoryExternalSortLeavesTheBufferAlone(@TempDir Path dir)
      throws Exception {
    String[] rows = manyRows(N);
    Buffer b = buf(rows);
    PrimaryEngine e = engine(dir.resolve("swap"));
    e.setPump(() -> true);
    PrimaryEngine.Outcome out = e.exec(b, "SORT", 20, 72);
    assertFalse(out.ok);
    assertEquals("Sort interrupted", out.message);
    assertEquals(rows[0], b.text(0));
    assertEquals(rows[1], b.text(1));
    assertFalse(b.isDirty());
  }

  @Test void fixedRecordsSortExternallyInMemory(@TempDir Path dir) throws Exception {
    String[] rows = new String[N];
    for (int i = 0; i < N; i++) {
      rows[i] = String.format("%03d-%04d", (i * 7919) % 1000, i % 10_000);
    }
    Buffer b = new Buffer();
    b.setFixedLrecl(8);
    for (String r : rows) b.getLines().add(new Line(r));
    PrimaryEngine e = engine(dir.resolve("swap"));
    PrimaryEngine.Outcome out = e.exec(b, "SORT 1 3", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals("000-0000", b.text(0));
    assertEquals("999-", b.text(N - 1).substring(0, 4));
    for (int i = 1; i < b.size(); i++) {
      assertTrue(b.text(i - 1).substring(0, 3).compareTo(b.text(i).substring(0, 3)) <= 0);
    }
  }

  @Test void aLargeInMemoryRangeAppliesInrecAndOutrec(@TempDir Path dir) throws Exception {
    String[] rows = manyRows(N);
    Buffer b = buf(rows);
    Path swap = dir.resolve("swap");
    PrimaryEngine e = engine(swap);
    PrimaryEngine.Outcome out = e.exec(b,
        "SORT D 1 5 INREC(7,5,SEQNUM,5) OUTREC(SEQNUM,5,1,10)", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals("Sorted - too large for UNDO", out.message);
    assertEquals(N, b.size());
    assertEquals(15, b.getLrecl());
    // D 1 5 ordina per il secondo campo originale (i) decrescente: in testa
    // c'e' i = N-1, la cui sequenza INREC e' N (posizione originale) e che
    // OUTREC numera 1 nell'ordine finale.
    assertEquals("000014999950000", b.text(0));
    assertEquals("500000000000001", b.text(N - 1));
    assertTrue(b.isDirty());
    assertFalse(b.undo());
    assertNoTempFiles(swap);
  }

  @Test void aLargeInMemoryFilteredTransformSequencesTheKeptRows(@TempDir Path dir) throws Exception {
    String[] rows = duplicatedKeys(N, 500);
    Buffer b = buf(rows);
    PrimaryEngine e = engine(dir.resolve("swap"));
    PrimaryEngine.Outcome out = e.exec(b,
        "SORT UNIQUE 1 3 INREC(1,3,SEQNUM,5) OUTREC(SEQNUM,5,1,8)", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals("Sorted - " + (N - 500) + " duplicates removed - too large for UNDO",
        out.message);
    assertEquals(500, b.size());
    assertEquals(13, b.getLrecl());
    // ogni chiave tiene la prima riga (i = chiave): INREC numera i+1, OUTREC
    // numera la posizione finale 1..500.
    assertEquals("0000100000001", b.text(0));
    assertEquals("0050049900500", b.text(499));
    assertFalse(b.undo());
  }

  @Test void outrecSequenceOverflowInTheExternalMergeChangesNothing(@TempDir Path dir)
      throws Exception {
    String[] rows = manyRows(N);
    Buffer b = buf(rows);
    Path swap = dir.resolve("swap");
    PrimaryEngine e = engine(swap);
    PrimaryEngine.Outcome out = e.exec(b, "SORT OUTREC(SEQNUM,4)", 20, 72);
    assertFalse(out.ok);
    assertTrue(out.message.contains("SEQNUM 4 allows at most 9999 rows"), out.message);
    assertEquals(rows[0], b.text(0));
    assertEquals(rows[1], b.text(1));
    assertFalse(b.isDirty());
    assertNoTempFiles(swap);
  }

  @Test void fixedRecordsTransformExternallyInMemory(@TempDir Path dir) throws Exception {
    String[] rows = new String[N];
    for (int i = 0; i < N; i++) rows[i] = String.format("%03d-%04d", i % 500, i % 10_000);
    Buffer b = new Buffer();
    b.setFixedLrecl(8);
    for (String r : rows) b.getLines().add(new Line(r));
    PrimaryEngine e = engine(dir.resolve("swap"));
    PrimaryEngine.Outcome out = e.exec(b, "SORT 1 3 OUTREC(1,3,SEQNUM,5)", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals(N, b.size());
    assertEquals(8, b.getLrecl());
    assertEquals("00000001", b.text(0));
    assertEquals("49950000", b.text(N - 1));
  }

  // ---- INCLUDE / OMIT ------------------------------------------------------

  @Test void conditionFiltersBeforeInrecAndOutrecInTheExternalMerge(@TempDir Path dir)
      throws Exception {
    int n = 100_000;
    String[] rows = new String[n];
    for (int i = 0; i < n; i++) {
      int value = i % 2 == 0 ? n / 2 - i / 2 : i;
      rows[i] = (i % 2 == 0 ? "A" : "B") + String.format("%05d", value);
    }
    Buffer b = buf(rows);
    Path swap = dir.resolve("swap");
    PrimaryEngine e = engine(swap);
    PrimaryEngine.Outcome out = e.exec(b,
        "SORT INCLUDE(1,1,EQ,'A') INREC(1,6,SEQNUM,5) OUTREC(SEQNUM,5,1,11)", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals("Sorted - 50000 rows removed (INCLUDE) - too large for UNDO", out.message);
    assertEquals(50_000, b.size());
    assertEquals(16, b.getLrecl());
    // le righe tenute sono le i pari: valore 50000-i/2, rango fra le tenute
    // i/2+1. Il valore minimo 1 e' all'ultima riga tenuta (rango 50000):
    // INREC lo numera 50000, OUTREC numera 1 nell'ordine finale.
    assertEquals("00001A0000150000", b.text(0));
    assertEquals("50000A5000000001", b.text(49_999));
    assertTrue(b.isDirty());
    assertFalse(b.undo());
    assertNoTempFiles(swap);
  }

  @Test void conditionAndDuplicateFilterCombineOnTheExternalPath(@TempDir Path dir)
      throws Exception {
    String[] rows = new String[N];
    for (int i = 0; i < rows.length; i++) {
      rows[i] = (i == N - 1 ? "Z" : "A") + String.format("%05d", i % 500);
    }
    Buffer b = buf(rows);
    Path swap = dir.resolve("swap");
    PrimaryEngine e = engine(swap);
    PrimaryEngine.Outcome out = e.exec(b,
        "SORT INCLUDE(1,1,LT,'Z') UNIQUE 1 1", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals("Sorted - 1 row removed (INCLUDE) - 49998 duplicates removed"
        + " - too large for UNDO", out.message);
    assertEquals(1, b.size());
    assertEquals("A00000", b.text(0));
    assertFalse(b.undo());
    assertNoTempFiles(swap);
  }

  @Test void fixedRecordsConditionKeepsLreclOnTheExternalPath(@TempDir Path dir)
      throws Exception {
    int n = 100_000;
    String[] rows = new String[n];
    for (int i = 0; i < n; i++) {
      rows[i] = (i % 2 == 0 ? "A" : "B") + String.format("%04d", (i * 7919) % 10_000);
    }
    Buffer b = new Buffer();
    b.setFixedLrecl(5);
    for (String r : rows) b.getLines().add(new Line(r));
    Path swap = dir.resolve("swap");
    PrimaryEngine e = engine(swap);
    PrimaryEngine.Outcome out = e.exec(b, "SORT INCLUDE(1,1,EQ,'A') 2 5", 20, 72);
    assertTrue(out.ok, out.message);
    assertEquals("Sorted - 50000 rows removed (INCLUDE) - too large for UNDO", out.message);
    assertEquals(50_000, b.size());
    assertEquals(5, b.getLrecl());
    assertTrue(b.isFixedLrecl());
    for (int i = 1; i < b.size(); i++) {
      assertTrue(b.text(i - 1).compareTo(b.text(i)) <= 0, "row " + i);
    }
    assertNoTempFiles(swap);
  }
}
