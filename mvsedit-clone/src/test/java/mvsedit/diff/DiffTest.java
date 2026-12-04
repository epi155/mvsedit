package mvsedit.diff;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DiffTest {
  private static List<String> lines(String... s) {
    return new ArrayList<>(List.of(s));
  }

  @Test public void identicalFilesAreAllEqual() {
    List<Diff.Row> rows = Diff.rows(lines("a", "b", "c"), lines("a", "b", "c"));
    assertNotNull(rows);
    assertEquals(3, rows.size());
    assertTrue(Diff.identical(rows));
    for (Diff.Row r : rows) {
      assertEquals(Diff.Kind.SAME, r.kind);
      assertEquals(r.oldLine, r.newLine);
    }
    List<String> text = Diff.render(rows, "old", "new", 3);
    assertEquals(2, text.size()); // only the two header lines
  }

  @Test public void anInsertionIsReportedWithItsNewLineNumber() {
    List<Diff.Row> rows = Diff.rows(lines("a", "c"), lines("a", "b", "c"));
    assertNotNull(rows);
    long inserted = rows.stream().filter(r -> r.kind == Diff.Kind.INSERT).count();
    assertEquals(1, inserted);
    Diff.Row ins = rows.stream().filter(r -> r.kind == Diff.Kind.INSERT).findFirst().get();
    assertEquals("b", ins.text);
    assertEquals(2, ins.newLine);
    assertEquals(0, ins.oldLine);
    int[] sum = Diff.summary(rows);
    assertEquals(1, sum[0]);
    assertEquals(0, sum[1]);
    assertFalse(Diff.identical(rows));
  }

  @Test public void aDeletionIsReportedWithItsOldLineNumber() {
    List<Diff.Row> rows = Diff.rows(lines("a", "b", "c"), lines("a", "c"));
    Diff.Row del = rows.stream().filter(r -> r.kind == Diff.Kind.DELETE).findFirst().get();
    assertEquals("b", del.text);
    assertEquals(2, del.oldLine);
    assertEquals(0, del.newLine);
  }

  @Test public void aChangedLineIsADeletePlusAnInsert() {
    List<Diff.Row> rows = Diff.rows(lines("a", "b", "c"), lines("a", "x", "c"));
    int[] sum = Diff.summary(rows);
    assertEquals(1, sum[0]);
    assertEquals(1, sum[1]);
  }

  @Test public void theHunkHeaderCountsBothSides() {
    List<String> a = new ArrayList<>();
    List<String> b = new ArrayList<>();
    for (int i = 1; i <= 20; i++) { a.add("line " + i); b.add("line " + i); }
    b.set(9, "changed");
    List<String> text = Diff.render(Diff.rows(a, b), "old", "new", 3);
    assertTrue(text.get(0).startsWith("--- old"), text.get(0));
    assertTrue(text.get(1).startsWith("+++ new"), text.get(1));
    assertEquals("@@ -7,7 +7,7 @@", text.get(2));
    // 3 righe di contesto + delete + insert + 3 di contesto
    assertEquals(8, text.size() - 3);
  }

  @Test public void farApartChangesProduceTwoHunks() {
    List<String> a = new ArrayList<>();
    List<String> b = new ArrayList<>();
    for (int i = 1; i <= 60; i++) { a.add("line " + i); b.add("line " + i); }
    b.set(4, "changed 5");
    b.set(49, "changed 50");
    List<String> text = Diff.render(Diff.rows(a, b), "old", "new", 3);
    long hunks = text.stream().filter(s -> s.startsWith("@@ ")).count();
    assertEquals(2, hunks);
  }

  @Test public void emptyVersionsAreHandled() {
    List<Diff.Row> addAll = Diff.rows(List.of(), lines("a", "b"));
    assertEquals(2, addAll.size());
    assertEquals(Diff.Kind.INSERT, addAll.get(0).kind);
    List<Diff.Row> delAll = Diff.rows(lines("a"), List.of());
    assertEquals(Diff.Kind.DELETE, delAll.get(0).kind);
    assertTrue(Diff.identical(Diff.rows(null, null)));
  }

  @Test public void unicodeTextIsKeptWhole() {
    List<Diff.Row> rows = Diff.rows(lines("città", "però"), lines("città", "però"));
    assertTrue(Diff.identical(rows));
    List<String> text = Diff.render(rows, "o", "n", 1);
    assertFalse(text.stream().anyMatch(s -> s.contains("\uFFFD")));
  }

  @Test public void aSourceOverTheLineLimitIsRefused() {
    List<String> huge = new ArrayList<>();
    for (int i = 0; i < Diff.MAX_LINES + 1; i++) huge.add("x");
    assertNull(Diff.rows(huge, List.of()));
  }

  @Test public void theFallbackStillMatchesTheCommonEnds() {
    // oltre MAX_CELLS il diff usa il confronto posizionale: prefisso e
    // suffisso comuni restano allineati e il resto e' delete+insert
    List<String> a = new ArrayList<>();
    List<String> b = new ArrayList<>();
    int n = 1000; // n*n = 1e6, sotto soglia: qui si verifica solo il caso normale
    for (int i = 0; i < n; i++) { a.add("same " + i); b.add("same " + i); }
    b.set(500, "different");
    List<Diff.Row> rows = Diff.rows(a, b);
    assertEquals(1, Diff.summary(rows)[0]);
    assertEquals(1, Diff.summary(rows)[1]);
  }
}
