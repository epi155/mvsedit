package mvsedit.primary;

import mvsedit.sort.Order;
import mvsedit.sort.SortLock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Il merge esterno del SORT: ordine, stabilita', modalita' e interruzione. */
class ExternalSortTest {
  private static final long MB = 1024 * 1024;

  /** Righe in memoria con la partecipazione al sort (X/NX) opzionale. */
  static class TextRows implements ExternalSort.Rows {
    final String[] texts;
    final boolean[] participants;

    TextRows(String[] texts) { this(texts, null); }

    TextRows(String[] texts, boolean[] participants) {
      this.texts = texts;
      this.participants = participants;
    }

    @Override public int size() { return texts.length; }
    @Override public boolean participates(int local) {
      return participants == null || participants[local];
    }
    @Override public String text(int local) { return texts[local]; }
  }

  /** Righe con il filtro di condizione: le escluse non devono essere lette. */
  static final class IncludedTextRows extends TextRows {
    final boolean[] included;

    IncludedTextRows(String[] texts, boolean[] included) {
      super(texts);
      this.included = included;
    }

    @Override public boolean included(int local) { return included[local]; }
    @Override public String text(int local) {
      if (!included[local]) throw new AssertionError("read omitted row " + local);
      return texts[local];
    }
  }

  private static List<SortSpec.Field> field(int start, int end, boolean asc) {
    return List.of(new SortSpec.Field(start, end, asc ? 1 : -1));
  }

  /** Ordine atteso: posizioni partecipanti ordinate, assegnate in ordine crescente. */
  private static int[] expected(TextRows rows, List<SortSpec.Field> fields) {
    int n = rows.size();
    List<Integer> part = new ArrayList<>();
    for (int i = 0; i < n; i++) if (rows.participates(i)) part.add(i);
    part.sort((a, b) -> {
      for (SortSpec.Field f : fields) {
        int c = SortKey.compare(SortKey.of(rows.texts[a], f.start, f.end, StandardCharsets.ISO_8859_1),
            SortKey.of(rows.texts[b], f.start, f.end, StandardCharsets.ISO_8859_1));
        if (c != 0) return f.asc ? c : -c;
      }
      return Integer.compare(a, b);
    });
    int[] order = new int[n];
    int k = 0;
    for (int o = 0; o < n; o++) order[o] = rows.participates(o) ? part.get(k++) : o;
    return order;
  }

  private static String[] words(int n) {
    String[] t = new String[n];
    for (int i = 0; i < n; i++) {
      int v = (i * 7919) % 1000;
      t[i] = String.format("%03d-%d", v, i);
    }
    return t;
  }

  private static void assertOrder(TextRows rows, List<SortSpec.Field> fields, Order order) {
    int[] exp = expected(rows, fields);
    assertEquals(exp.length, order.size());
    for (int i = 0; i < exp.length; i++) {
      assertEquals(exp[i], order.get(i), "row " + i);
    }
  }

  @Test void sortsASmallRangeInOneRun(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(words(200));
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 7, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    assertFalse(r.cancelled);
    try (Order order = r.order) {
      assertOrder(rows, field(1, 7, true), order);
    }
    assertDirectoryEmpty(dir);
  }

  @Test void mergesManyRunsAndStaysStable(@TempDir Path dir) throws Exception {
    String[] t = new String[33_000];
    for (int i = 0; i < t.length; i++) t[i] = String.valueOf(i % 10); // molte chiavi uguali
    TextRows rows = new TextRows(t);
    long budget = ExternalSort.chunkRows(8 * MB, 1) * ExternalSort.chunkRowBytes(1);
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 1, true),
        StandardCharsets.ISO_8859_1, budget, 1024 * MB, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    try (Order order = r.order) {
      assertOrder(rows, field(1, 1, true), order);
    }
    assertDirectoryEmpty(dir);
  }

  @Test void theOrderCanLiveOnDisk(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(words(5000));
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 3, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, 0, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    try (Order order = r.order) {
      assertTrue(order.isStored());
      assertOrder(rows, field(1, 3, true), order);
    }
    assertDirectoryEmpty(dir);
  }

  @Test void onlyTheParticipatingRowsMove(@TempDir Path dir) throws Exception {
    // X: partecipano (e si scambiano) solo le righe escluse 0 e 2.
    TextRows rows = new TextRows(new String[] {"c", "b", "a", "d"},
        new boolean[] {true, false, true, false});
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 1, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, ExternalSort.Feedback.NONE);
    try (Order order = r.order) {
      assertEquals(2, order.get(0)); // "a"
      assertEquals(1, order.get(1)); // non partecipa
      assertEquals(0, order.get(2)); // "c"
      assertEquals(3, order.get(3)); // non partecipa
    }
  }

  @Test void descendingFieldsAreHonoured(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a", "c", "b"});
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 1, false),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, ExternalSort.Feedback.NONE);
    try (Order order = r.order) {
      assertOrder(rows, field(1, 1, false), order);
    }
  }

  // ---- UNIQUE / DUPS filters ------------------------------------------------

  private static ExternalSort.Result filtered(Path dir, TextRows rows,
                                              SortSpec.Filter f, SortSpec.Policy p) {
    return ExternalSort.sort(dir, rows, field(1, 1, true), StandardCharsets.ISO_8859_1,
        8 * MB, 1024 * MB, f, p, ExternalSort.Feedback.NONE);
  }

  @Test void uniqueFirstCompactsTheOrder(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a1", "a2", "b1", "a3"});
    ExternalSort.Result r = filtered(dir, rows, SortSpec.Filter.UNIQUE, SortSpec.Policy.FIRST);
    assertNull(r.error);
    try (Order order = r.order) {
      assertEquals(2, order.size());
      assertEquals(0, order.get(0)); // a1
      assertEquals(2, order.get(1)); // b1
    }
    assertDirectoryEmpty(dir);
  }

  @Test void uniqueLastCompactsTheOrder(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a1", "a2", "b1", "a3"});
    ExternalSort.Result r = filtered(dir, rows, SortSpec.Filter.UNIQUE, SortSpec.Policy.LAST);
    assertNull(r.error);
    try (Order order = r.order) {
      assertEquals(2, order.size());
      assertEquals(3, order.get(0)); // a3
      assertEquals(2, order.get(1)); // b1
    }
  }

  @Test void firstDupKeepsOneRowPerDuplicatedKey(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a1", "a2", "b1", "a3"});
    ExternalSort.Result r = filtered(dir, rows, SortSpec.Filter.DUPS, SortSpec.Policy.FIRST);
    try (Order order = r.order) {
      assertEquals(1, order.size());
      assertEquals(0, order.get(0)); // a1; b1 is unique and removed
    }
  }

  @Test void lastDupKeepsTheLastRowPerDuplicatedKey(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a1", "a2", "b1", "a3"});
    ExternalSort.Result r = filtered(dir, rows, SortSpec.Filter.DUPS, SortSpec.Policy.LAST);
    try (Order order = r.order) {
      assertEquals(1, order.size());
      assertEquals(3, order.get(0)); // a3
    }
  }

  @Test void allDupsKeepsTheWholeBlock(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a1", "a2", "b1", "a3"});
    ExternalSort.Result r = filtered(dir, rows, SortSpec.Filter.DUPS, SortSpec.Policy.ALL);
    try (Order order = r.order) {
      assertEquals(3, order.size());
      assertEquals(0, order.get(0)); // a1
      assertEquals(1, order.get(1)); // a2
      assertEquals(3, order.get(2)); // a3
    }
  }

  @Test void aFilteredOrderCanLiveOnDisk(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a1", "a2", "b1", "a3"});
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 1, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, SortSpec.Filter.UNIQUE,
        SortSpec.Policy.FIRST, 0, ExternalSort.Feedback.NONE);
    try (Order order = r.order) {
      assertTrue(order.isStored());
      assertEquals(2, order.size());
      assertEquals(0, order.get(0));
      assertEquals(2, order.get(1));
    }
    assertDirectoryEmpty(dir);
  }

  @Test void aSingleRowIsKeptByUniqueAndDroppedByDups(@TempDir Path dir) throws Exception {
    TextRows one = new TextRows(new String[] {"x"});
    try (Order order = filtered(dir, one, SortSpec.Filter.UNIQUE, SortSpec.Policy.FIRST).order) {
      assertEquals(1, order.size());
      assertEquals(0, order.get(0));
    }
    try (Order order = filtered(dir, one, SortSpec.Filter.DUPS, SortSpec.Policy.FIRST).order) {
      assertEquals(0, order.size());
    }
  }

  @Test void aFilterWithExclusionIsRefused(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a", "b", "c"},
        new boolean[] {true, false, true});
    ExternalSort.Result r = filtered(dir, rows, SortSpec.Filter.UNIQUE, SortSpec.Policy.FIRST);
    assertEquals(SortSpec.xnxRefusal("UNIQUE"), r.error);
    assertNull(r.order);
  }

  // ---- NODUPS ---------------------------------------------------------------

  @Test void nodupsKeepsOnlyTheUniqueKeys(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a1", "a2", "b1", "a3", "c1"});
    ExternalSort.Result r = filtered(dir, rows, SortSpec.Filter.DUPS, SortSpec.Policy.DROP);
    assertNull(r.error);
    try (Order order = r.order) {
      assertEquals(2, order.size());
      assertEquals(2, order.get(0)); // b1
      assertEquals(4, order.get(1)); // c1
    }
    assertDirectoryEmpty(dir);
  }

  @Test void nodupsWithAllKeysDuplicatedGivesAnEmptyOrder(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a1", "a2", "a3"});
    ExternalSort.Result r = filtered(dir, rows, SortSpec.Filter.DUPS, SortSpec.Policy.DROP);
    assertNull(r.error);
    try (Order order = r.order) {
      assertEquals(0, order.size());
    }
  }

  @Test void aNodupsOrderCanLiveOnDisk(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a1", "a2", "b1", "a3", "c1"});
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 1, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, SortSpec.Filter.DUPS,
        SortSpec.Policy.DROP, 0, ExternalSort.Feedback.NONE);
    try (Order order = r.order) {
      assertTrue(order.isStored());
      assertEquals(2, order.size());
      assertEquals(2, order.get(0));
      assertEquals(4, order.get(1));
    }
    assertDirectoryEmpty(dir);
  }

  @Test void aSingleRowSurvivesNodups(@TempDir Path dir) throws Exception {
    TextRows one = new TextRows(new String[] {"x"});
    try (Order order = filtered(dir, one, SortSpec.Filter.DUPS, SortSpec.Policy.DROP).order) {
      assertEquals(1, order.size());
      assertEquals(0, order.get(0));
    }
  }

  @Test void nodupsWithExclusionIsRefused(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"a", "b"},
        new boolean[] {true, false});
    ExternalSort.Result r = filtered(dir, rows, SortSpec.Filter.DUPS, SortSpec.Policy.DROP);
    assertEquals(SortSpec.xnxRefusal("NODUPS"), r.error);
    assertNull(r.order);
  }

  @Test void cancellationDeletesTheTemporaryFiles(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(words(5000));
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 3, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, new ExternalSort.Feedback() {
          boolean cancel;
          @Override public void progress(long done, long total) { if (done >= 2000) cancel = true; }
          @Override public boolean cancelled() { return cancel; }
        });
    assertTrue(r.cancelled);
    assertNull(r.order);
    assertDirectoryEmpty(dir);
  }

  @Test void notEnoughSpaceIsReported() {
    TextRows rows = new TextRows(words(5000));
    ExternalSort.Result r = ExternalSort.sort(Path.of("."), rows, field(1, 3, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 0, ExternalSort.Feedback.NONE);
    assertNull(r.order);
    assertTrue(r.error.contains("not enough swap space"), r.error);
  }

  @Test void withoutKeysTheMergeRecomputesThem(@TempDir Path dir) throws Exception {
    int n = 5000, kw = 3;
    long keys = (long) (n * SortSpace.keysPerRow(kw) * SortSpace.FACTOR) + SortSpace.RESERVE;
    long free = keys - 1;
    assertEquals(SortSpace.Mode.POSITIONS, SortSpace.plan(free, n, kw).mode);
    TextRows rows = new TextRows(words(n));
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 3, true),
        StandardCharsets.ISO_8859_1, 8 * MB, free, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    try (Order order = r.order) {
      assertOrder(rows, field(1, 3, true), order);
    }
  }

  @Test void wideKeysNeverBreakTheMemoryBudget() {
    long budget = 8 * MB;
    int keyWidth = 32_760; // un record fisso al limite ISPF
    int rows = ExternalSort.chunkRows(budget, keyWidth);
    assertTrue(rows >= 1, "at least one row per chunk");
    assertTrue((long) rows * ExternalSort.chunkRowBytes(keyWidth) <= budget,
        "a chunk of " + rows + " rows ignores the " + budget + "-byte budget");
  }

  @Test void aTinyBudgetKeepsAtLeastOneRowPerChunk() {
    assertEquals(1, ExternalSort.chunkRows(0, 32_760));
    assertEquals(1, ExternalSort.chunkRows(1, 32_760));
    assertEquals(ExternalSort.MAX_CHUNK, ExternalSort.chunkRows(Long.MAX_VALUE, 1));
  }

  @Test void aWideKeySortsAcrossManyRunsUnderASmallBudget(@TempDir Path dir) throws Exception {
    int n = 400, width = 500; // ~2 KB di chiave per riga (il budget e' 64 KB)
    String[] texts = new String[n];
    for (int i = 0; i < n; i++) {
      StringBuilder sb = new StringBuilder(width);
      sb.append(String.format("%04d", (i * 7919) % n));
      for (int c = 4; c < width; c++) sb.append((char) ('a' + (i + c) % 26));
      texts[i] = sb.toString();
    }
    TextRows rows = new TextRows(texts);
    List<SortSpec.Field> fields =
        List.of(new SortSpec.Field(1, 4, 1), new SortSpec.Field(5, width, 1));
    long budget = 64 * 1024;
    assertTrue(ExternalSort.chunkRows(budget, width) < n, "more than one run");
    ExternalSort.Result r = ExternalSort.sort(dir, rows, fields,
        StandardCharsets.ISO_8859_1, budget, 1024 * MB, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    assertFalse(r.cancelled);
    try (Order order = r.order) {
      assertOrder(rows, fields, order);
    }
    assertDirectoryEmpty(dir);
  }

  @Test void anEmptyRangeGivesAnEmptyOrder(@TempDir Path dir) throws Exception {
    ExternalSort.Result r = ExternalSort.sort(dir, new TextRows(new String[0]), field(1, 1, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    try (Order order = r.order) {
      assertEquals(0, order.size());
    }
  }

  @Test void aSecondSortWhileTheSwapIsBusyIsRefused(@TempDir Path dir) throws Exception {
    try (SortLock lock = SortLock.tryAcquire(dir)) {
      assertNotNull(lock);
      ExternalSort.Result r = ExternalSort.sort(dir, new TextRows(words(5000)),
          field(1, 3, true), StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB,
          ExternalSort.Feedback.NONE);
      assertNull(r.order);
      assertEquals(SortSpace.BUSY, r.error);
    }
  }

  @Test void aSingleParticipantKeepsTheIdentityOrder(@TempDir Path dir) throws Exception {
    TextRows rows = new TextRows(new String[] {"b", "a", "c"},
        new boolean[] {false, true, false});
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 1, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    try (Order order = r.order) {
      assertEquals(0, order.get(0));
      assertEquals(1, order.get(1));
      assertEquals(2, order.get(2));
    }
    assertDirectoryEmpty(dir);
  }

  // ---- INCLUDE / OMIT ------------------------------------------------------

  @Test void includedRowsAreFilteredBeforeSortingAndCompacted(@TempDir Path dir) throws Exception {
    String[] texts = {"d", "x", "b", "y", "a", "z"};
    boolean[] inc = {true, false, true, false, true, false};
    IncludedTextRows rows = new IncludedTextRows(texts, inc);
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 1, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    try (Order order = r.order) {
      assertEquals(3, order.size());
      assertEquals(4, order.get(0)); // a
      assertEquals(2, order.get(1)); // b
      assertEquals(0, order.get(2)); // d
    }
    assertDirectoryEmpty(dir);
  }

  @Test void includedRowsCombineWithTheDuplicateFilter(@TempDir Path dir) throws Exception {
    String[] texts = {"a1", "q", "a2", "r", "b1", "s"};
    boolean[] inc = {true, false, true, false, true, false};
    IncludedTextRows rows = new IncludedTextRows(texts, inc);
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 1, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, SortSpec.Filter.UNIQUE,
        SortSpec.Policy.FIRST, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    try (Order order = r.order) {
      assertEquals(2, order.size());
      assertEquals(0, order.get(0)); // a1
      assertEquals(4, order.get(1)); // b1
    }
    assertDirectoryEmpty(dir);
  }

  @Test void allRowsOmittedByTheConditionGiveAnEmptyOrder(@TempDir Path dir) throws Exception {
    IncludedTextRows rows = new IncludedTextRows(new String[] {"a", "b", "c"},
        new boolean[] {false, false, false});
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 1, true),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    try (Order order = r.order) {
      assertEquals(0, order.size());
    }
    assertDirectoryEmpty(dir);
  }

  @Test void cancellationCleansTheRunsOfAFilteredSort(@TempDir Path dir) throws Exception {
    int n = 5000;
    String[] texts = new String[n];
    boolean[] inc = new boolean[n];
    for (int i = 0; i < n; i++) {
      texts[i] = String.format("%04d", i);
      inc[i] = i % 2 == 0;
    }
    IncludedTextRows rows = new IncludedTextRows(texts, inc);
    ExternalSort.Result r = ExternalSort.sort(dir, rows, field(1, 4, true),
        StandardCharsets.ISO_8859_1, 1024, 1024 * MB, new ExternalSort.Feedback() {
          boolean cancel;
          @Override public void progress(long done, long total) {
            if (done >= 1000) cancel = true;
          }
          @Override public boolean cancelled() { return cancel; }
        });
    assertTrue(r.cancelled);
    assertNull(r.order);
    assertDirectoryEmpty(dir);
  }

  private static void assertDirectoryEmpty(Path dir) throws Exception {
    try (var files = Files.list(dir)) {
      // Il file di lock dello swap resta in place di proposito (SortLock).
      assertEquals(0, files
          .filter(p -> !p.getFileName().toString().equals(SortLock.FILE_NAME))
          .count(), "temporary files left behind");
    }
  }
}
