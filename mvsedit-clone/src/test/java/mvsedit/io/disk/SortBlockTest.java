package mvsedit.io.disk;

import mvsedit.model.Line;
import mvsedit.sort.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Il SORT pigro sulla piece table: permutazione, BOUNDS, flag e rilascio. */
class SortBlockTest {
  private static final long MB = 1024 * 1024;

  private Path source(Path dir, String... lines) throws Exception {
    Path p = dir.resolve("data.txt");
    Files.write(p, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
    return p;
  }

  private DiskEditSession open(Path file, Path dir) throws Exception {
    return DiskEditSession.openSync(file, StandardCharsets.UTF_8, dir.resolve("swap"), 64 * MB);
  }

  private Order order(Path dir, int... values) throws IOException {
    Order.Writer w = Order.writer(dir, values.length, 0); // sempre su disco
    for (int i = 0; i < values.length; i++) w.set(i, values[i]);
    return w.finish();
  }

  private Order identity(Path dir, int n) throws IOException {
    int[] v = new int[n];
    for (int i = 0; i < n; i++) v[i] = i;
    return order(dir, v);
  }

  private static List<String> lines(Path p) throws IOException {
    List<String> out = new ArrayList<>(Files.readAllLines(p, StandardCharsets.UTF_8));
    if (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) out.remove(out.size() - 1);
    return out;
  }

  @Test void identityOrderLeavesTheTextAndTheIdsAlone(@TempDir Path dir) throws Exception {
    Path f = source(dir, "ALPHA", "BETA", "GAMMA");
    try (DiskEditSession s = open(f, dir)) {
      long[] ids = {s.idAt(0), s.idAt(1), s.idAt(2)};
      s.installSort(0, 3, identity(dir, 3), 1, 80);
      assertEquals(3, s.size());
      assertEquals("ALPHA", s.text(0));
      assertEquals("BETA", s.text(1));
      assertEquals("GAMMA", s.text(2));
      assertArrayEquals(ids, new long[] {s.idAt(0), s.idAt(1), s.idAt(2)});
      assertFalse(s.isChanged(0));
      assertFalse(s.isChanged(1));
    }
  }

  @Test void permutationReordersTheRowsAndTheFlagsFollowTheText(@TempDir Path dir) throws Exception {
    Path f = source(dir, "C", "A", "B");
    try (DiskEditSession s = open(f, dir)) {
      s.setLabel(2, "LAST"); // la riga "B"
      s.setExcluded(0, true); // la riga "C"
      long idA = s.idAt(1), idB = s.idAt(2), idC = s.idAt(0);
      // A, B, C
      s.installSort(0, 3, order(dir, 1, 2, 0), 1, 80);
      assertEquals("A", s.text(0));
      assertEquals("B", s.text(1));
      assertEquals("C", s.text(2));
      assertEquals(idA, s.idAt(0));
      assertEquals(idB, s.idAt(1));
      assertEquals(idC, s.idAt(2));
      assertEquals("LAST", s.label(1));
      assertTrue(s.isExcluded(2));
      assertFalse(s.isExcluded(0));
      assertTrue(s.isChanged(0)); // riga spostata
      assertTrue(s.isChanged(1)); // "B" spostato: changed
    }
  }

  @Test void onlyTheBoundedMiddleIsPermuted(@TempDir Path dir) throws Exception {
    Path f = source(dir, "p1=CCC,s1", "p2=AAA,s2", "p3=BBB,s3");
    try (DiskEditSession s = open(f, dir)) {
      // BOUNDS 4-6: solo il tratto "CCC"/"AAA"/"BBB" si sposta
      s.installSort(0, 3, order(dir, 1, 2, 0), 4, 6);
      assertEquals("p1=AAA,s1", s.text(0));
      assertEquals("p2=BBB,s2", s.text(1));
      assertEquals("p3=CCC,s3", s.text(2));
    }
  }

  @Test void nonParticipatingRowsKeepTheirPosition(@TempDir Path dir) throws Exception {
    Path f = source(dir, "c", "b", "a", "d");
    try (DiskEditSession s = open(f, dir)) {
      // solo 0 e 2 partecipano (come X): a, b, c, d negli slot 0 e 2
      s.installSort(0, 4, order(dir, 2, 1, 0, 3), 1, 80);
      assertEquals("a", s.text(0));
      assertEquals("b", s.text(1));
      assertEquals("c", s.text(2));
      assertEquals("d", s.text(3));
    }
  }

  @Test void savingWritesTheComposedText(@TempDir Path dir) throws Exception {
    Path f = source(dir, "c", "a", "b");
    try (DiskEditSession s = open(f, dir)) {
      s.installSort(0, 3, order(dir, 1, 2, 0), 1, 80);
      Path out = dir.resolve("sorted.txt");
      s.save(out, StandardCharsets.UTF_8);
      assertEquals(List.of("a", "b", "c"), lines(out));
      // il buffer resta ordinato (SAVE non ricostruisce la baseline su un altro file)
      assertEquals("a", s.text(0));
    }
  }

  @Test void materializingOneRowKeepsTheOthersComposed(@TempDir Path dir) throws Exception {
    Path f = source(dir, "c", "a", "b");
    try (DiskEditSession s = open(f, dir)) {
      s.installSort(0, 3, order(dir, 1, 2, 0), 1, 80);
      s.setText(1, "X", true);
      assertEquals("a", s.text(0));
      assertEquals("X", s.text(1));
      assertEquals("c", s.text(2));
      assertEquals(3, s.size());
      assertTrue(s.isChanged(1));
    }
  }

  @Test void removingAllTheSortedRowsClosesTheOrder(@TempDir Path dir) throws Exception {
    Path f = source(dir, "c", "a", "b");
    Path swap = null;
    try (DiskEditSession s = open(f, dir)) {
      swap = s.swapDir();
      s.installSort(0, 3, order(swap, 1, 2, 0), 1, 80);
      assertTrue(countOrders(swap) > 0);
      s.removeRange(0, 3);
      assertEquals(0, s.size());
      assertEquals(0, countOrders(swap), "l'ordine su disco non e' stato cancellato");
    }
    assertEquals(0, countOrders(swap));
  }

  @Test void closingTheSessionDeletesTheOrderFiles(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    Path swap;
    try (DiskEditSession s = open(f, dir)) {
      swap = s.swapDir();
      s.installSort(0, 3, order(swap, 2, 1, 0), 1, 80);
      assertTrue(countOrders(swap) > 0);
    }
    assertEquals(0, countOrders(swap));
  }

  @Test void aSortOverAnAlreadySortedRangeComposesRecursively(@TempDir Path dir) throws Exception {
    Path f = source(dir, "d", "c", "b", "a");
    try (DiskEditSession s = open(f, dir)) {
      // primo SORT su 0-1: c, d, b, a
      s.installSort(0, 2, order(dir, 1, 0), 1, 80);
      assertEquals("c", s.text(0));
      assertEquals("d", s.text(1));
      // secondo SORT sull'intero file: a, b, c, d
      s.installSort(0, 4, order(dir, 3, 2, 0, 1), 1, 80);
      assertEquals("a", s.text(0));
      assertEquals("b", s.text(1));
      assertEquals("c", s.text(2));
      assertEquals("d", s.text(3));
    }
  }

  @Test void materializedRowsKeepTheirIdWhenTheSourceIsReleased(@TempDir Path dir) throws Exception {
    Path f = source(dir, "c", "a", "b");
    try (DiskEditSession s = open(f, dir)) {
      s.setLabel(0, "C"); // riga "c", che finisce in fondo
      s.installSort(0, 3, order(dir, 1, 2, 0), 1, 80);
      assertEquals("c", s.text(2));
      assertEquals("C", s.label(2));
      // materializza proprio la riga con l'etichetta: diventa una cella vera
      s.setText(2, "c2", true);
      assertEquals("c2", s.text(2));
      assertEquals("C", s.label(2), "l'etichetta e' stata persa con il rilascio");
    }
  }

  @Test void memoryBytesIncludesTheStoredOrder(@TempDir Path dir) throws Exception {
    Path f = source(dir, "b", "a");
    try (DiskEditSession s = open(f, dir)) {
      long before = s.memoryBytes();
      s.installSort(0, 2, order(dir, 1, 0), 1, 80);
      assertTrue(s.memoryBytes() >= before);
    }
  }

  @Test void fixedRecordsAreSavedInTheNewOrder(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("fixed.dat");
    byte[] data = new byte[12];
    String[] rows = {"CCCC", "AAAA", "BBBB"};
    for (int i = 0; i < 3; i++) {
      byte[] b = rows[i].getBytes(StandardCharsets.ISO_8859_1);
      System.arraycopy(b, 0, data, i * 4, 4);
    }
    Files.write(f, data);
    try (DiskEditSession s = DiskEditSession.openFixed(
        f, StandardCharsets.ISO_8859_1, 4, dir.resolve("swap"), 64 * MB)) {
      s.installSort(0, 3, order(dir, 1, 2, 0), 1, 4);
      assertEquals("AAAA", s.text(0));
      Path out = dir.resolve("fixed.out");
      s.saveFixed(out, null);
      byte[] saved = Files.readAllBytes(out);
      assertEquals(12, saved.length);
      assertEquals("AAAABBBBCCCC", new String(saved, StandardCharsets.ISO_8859_1));
    }
  }

  @Test void anOrderWithTheWrongSizeIsRejected(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    try (DiskEditSession s = open(f, dir)) {
      assertThrows(IllegalArgumentException.class,
          () -> s.installSort(0, 3, identity(dir, 2), 1, 80));
    }
  }

  /** Ordine che restituisce un valore fuori intervallo a un certo indice. */
  private static Order broken(int... values) {
    return new Order() {
      @Override public int size() { return values.length; }
      @Override public int get(int index) { return values[index]; }
      @Override public int indexOf(int value) {
        for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
        return -1;
      }
      @Override public long memoryBytes() { return 0; }
      @Override public boolean isStored() { return false; }
      @Override public void close() { }
    };
  }

  @Test void aDamagedOrderBlocksTheSaveAndLeavesTheTargetUntouched(@TempDir Path dir) throws Exception {
    Path f = source(dir, "a", "b", "c");
    try (DiskEditSession s = open(f, dir)) {
      s.installSort(0, 3, broken(1, 2, -1), 1, 80);
      Path out = dir.resolve("out.txt");
      Files.writeString(out, "keep me");
      IOException ex = assertThrows(IOException.class,
          () -> s.save(out, StandardCharsets.UTF_8));
      assertTrue(ex.getMessage().contains("not written"), ex.getMessage());
      assertEquals("keep me", Files.readString(out));
      assertFalse(s.canSave());
      assertTrue(s.saveBlockedReason().contains("sort order is damaged"),
          s.saveBlockedReason());
    }
    assertEquals("a\nb\nc\n", Files.readString(f), "il file originale non va toccato");
  }

  @Test void aDamagedFixedOrderBlocksTheSave(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("fixed.dat");
    byte[] data = "CCCCAAAABBBB".getBytes(StandardCharsets.ISO_8859_1);
    Files.write(f, data);
    try (DiskEditSession s = DiskEditSession.openFixed(
        f, StandardCharsets.ISO_8859_1, 4, dir.resolve("swap"), 64 * MB)) {
      s.installSort(0, 3, broken(1, 2, 99), 1, 4);
      Path out = dir.resolve("fixed.out");
      Files.writeString(out, "keep");
      assertThrows(IOException.class, () -> s.saveFixed(out, null));
      assertEquals("keep", Files.readString(out));
      assertFalse(s.canSave());
    }
    assertEquals("CCCCAAAABBBB", new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1));
  }

  private static long countOrders(Path dir) throws IOException {
    if (dir == null || !Files.isDirectory(dir)) return 0;
    try (var files = Files.list(dir)) {
      return files.filter(p -> p.getFileName().toString().endsWith(".ord")).count();
    }
  }
}
