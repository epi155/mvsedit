package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.sort.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Applicazione al buffer in memoria della permutazione del merge esterno. */
class SortApplyTest {
  private static final long MB = 1024 * 1024;

  private static Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    b.scanLrecl();
    return b;
  }

  private static List<SortSpec.Field> field(int start, int end) {
    return List.of(new SortSpec.Field(start, end, 1));
  }

  private static final class Rows implements ExternalSort.Rows {
    final String[] t;
    Rows(String... t) { this.t = t; }
    @Override public int size() { return t.length; }
    @Override public boolean participates(int local) { return true; }
    @Override public String text(int local) { return t[local]; }
  }

  @Test void appliesAnOrderStoredOnDisk(@TempDir Path dir) throws Exception {
    String[] rows = {"cc ", "b", "a"};
    ExternalSort.Result r = ExternalSort.sort(dir, new Rows(rows), field(1, 3),
        StandardCharsets.ISO_8859_1, 8 * MB, 1024 * MB, 0, ExternalSort.Feedback.NONE);
    assertNull(r.error);
    try (Order order = r.order) {
      assertTrue(order.isStored());
      Buffer b = buf("cc", "b", "a");
      b.snapshot();
      b.setText(0, "cc "); // storia undo da scartare
      SortApply.apply(b, order, 0, b.size(), 1, 3, false);
      assertEquals("a", b.text(0));
      assertEquals("b", b.text(1));
      assertEquals("cc ", b.text(2));
      assertFalse(b.undo(), "la storia undo viene scartata come nel SORT esterno");
      assertTrue(b.isDirty());
    }
  }

  @Test void flagsTravelAndBoundsComposePerSlot() {
    Buffer b = buf("p2xx", "q1yy");
    b.line(0).setLabel("TWO");
    b.line(0).setExcluded(true);
    b.line(1).setLabel("ONE");
    Order order = new Order() {
      @Override public int size() { return 2; }
      @Override public int get(int index) { return index == 0 ? 1 : 0; }
      @Override public int indexOf(int value) { return 1 - value; }
      @Override public long memoryBytes() { return 0; }
      @Override public boolean isStored() { return false; }
      @Override public void close() {}
    };
    SortApply.apply(b, order, 0, 2, 2, 2, false);
    // slot 0: prefisso "p", suffisso "xx"; centro dalla riga 1 ("1")
    assertEquals("p1xx", b.text(0));
    assertEquals("ONE", b.line(0).getLabel());
    assertFalse(b.line(0).isExcluded());
    // slot 1: prefisso "q", suffisso "yy"; centro dalla riga 0 ("2")
    assertEquals("q2yy", b.text(1));
    assertEquals("TWO", b.line(1).getLabel());
    assertTrue(b.line(1).isExcluded());
  }

  @Test void compactedOrderMovesKeptRowsAndRemovesTheTail() {
    // ordine compattato: riga 2 in testa, poi riga 1; la riga 0 sparisce
    Order order = new Order() {
      @Override public int size() { return 2; }
      @Override public int get(int index) { return index == 0 ? 2 : 1; }
      @Override public int indexOf(int value) { return value == 2 ? 0 : value == 1 ? 1 : -1; }
      @Override public long memoryBytes() { return 0; }
      @Override public boolean isStored() { return false; }
      @Override public void close() {}
    };
    Buffer b = buf("drop", "keep1", "keep2");
    b.line(1).setLabel("K1");
    b.line(2).setLabel("K2");
    SortApply.apply(b, order, 0, 3, 1, 5, true);
    assertEquals(2, b.size());
    assertEquals("keep2", b.text(0));
    assertEquals("K2", b.line(0).getLabel());
    assertEquals("keep1", b.text(1));
    assertEquals("K1", b.line(1).getLabel());
  }

  @Test void anInvalidOrderLeavesTheBufferUntouched() {
    Order bad = new Order() {
      @Override public int size() { return 3; }
      @Override public int get(int index) { return index == 0 ? 2 : index == 1 ? 2 : 0; }
      @Override public int indexOf(int value) { return -1; }
      @Override public long memoryBytes() { return 0; }
      @Override public boolean isStored() { return false; }
      @Override public void close() {}
    };
    Buffer b = buf("c", "b", "a");
    b.line(0).setLabel("C");
    assertThrows(IllegalArgumentException.class,
        () -> SortApply.apply(b, bad, 0, 3, 1, 1, false));
    assertEquals("c", b.text(0));
    assertEquals("b", b.text(1));
    assertEquals("a", b.text(2));
    assertEquals("C", b.line(0).getLabel());
    assertFalse(b.isDirty());
    assertFalse(b.undo());
  }
}
