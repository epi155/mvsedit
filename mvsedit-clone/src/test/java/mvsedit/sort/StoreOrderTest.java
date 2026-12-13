package mvsedit.sort;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** L'ordine su disco cifrato: scrittura sequenziale, lettura casuale, pulizia. */
class StoreOrderTest {
  @Test void writesAndReadsPages(@TempDir Path dir) throws Exception {
    int n = 5000; // 5 pagine, l'ultima parziale
    Order.Writer w = Order.writer(dir, n, 0); // budget 0: forza il disco
    for (int i = 0; i < n; i++) w.set(i, (i * 7) % n);
    try (Order order = w.finish()) {
      assertTrue(order.isStored());
      assertEquals(n, order.size());
      for (int i = 0; i < n; i++) assertEquals((i * 7) % n, order.get(i));
      assertEquals(3, order.indexOf((3 * 7) % n)); // i=3
      assertEquals(-1, order.get(n));
    }
  }

  @Test void aValueCanBeFoundAcrossPages(@TempDir Path dir) throws Exception {
    int n = 3000;
    Order.Writer w = Order.writer(dir, n, 0);
    for (int i = 0; i < n; i++) w.set(i, -i - 1);
    try (Order order = w.finish()) {
      assertEquals(2200, order.indexOf(-2201));
      assertEquals(-1, order.indexOf(1));
    }
  }

  @Test void closingDeletesTheFile(@TempDir Path dir) throws Exception {
    Order.Writer w = Order.writer(dir, 10, 0);
    for (int i = 0; i < 10; i++) w.set(i, 9 - i);
    Order order = w.finish();
    try (var files = Files.list(dir)) {
      assertEquals(1, files.count());
    }
    order.close();
    try (var files = Files.list(dir)) {
      assertEquals(0, files.count());
    }
  }

  @Test void anAbortedWriterLeavesNoFile(@TempDir Path dir) throws Exception {
    Order.Writer w = Order.writer(dir, 10, 0);
    w.set(0, 0);
    w.abort();
    try (var files = Files.list(dir)) {
      assertEquals(0, files.count());
    }
  }

  @Test void aSmallOrderStaysInMemory(@TempDir Path dir) throws Exception {
    Order.Writer w = Order.writer(dir, 100, 1000);
    for (int i = 0; i < 100; i++) w.set(i, i);
    try (Order order = w.finish()) {
      assertFalse(order.isStored());
      assertEquals(400, order.memoryBytes());
      assertEquals(42, order.indexOf(42));
    }
  }

  @Test void writingOutOfOrderIsRejected(@TempDir Path dir) throws Exception {
    Order.Writer w = Order.writer(dir, 10, 0);
    w.set(0, 0);
    assertThrows(IllegalStateException.class, () -> w.set(2, 2));
    w.abort();
  }

  @Test void thePermutationIsNotInClearOnDisk(@TempDir Path dir) throws Exception {
    int n = 4096; // quattro pagine piene
    Order.Writer w = Order.writer(dir, n, 0); // budget 0: forza il disco
    for (int i = 0; i < n; i++) w.set(i, 0x41424344); // "ABCD" ripetuto
    try (Order order = w.finish()) {
      assertTrue(order.isStored());
      Path file = onlyFile(dir);
      byte[] disk = Files.readAllBytes(file);
      byte[] needle = new byte[256]; // 64 interi consecutivi in chiaro
      for (int i = 0; i < needle.length; i += 4) {
        needle[i] = 0x41;
        needle[i + 1] = 0x42;
        needle[i + 2] = 0x43;
        needle[i + 3] = 0x44;
      }
      assertFalse(contains(disk, needle), "la permutazione e' in chiaro su disco");
      assertEquals(0x41424344, order.get(0));
    }
  }

  @Test void aTamperedPageReadsAsMissing(@TempDir Path dir) throws Exception {
    int n = 10;
    Order.Writer w = Order.writer(dir, n, 0);
    for (int i = 0; i < n; i++) w.set(i, i);
    try (Order order = w.finish()) {
      Path file = onlyFile(dir);
      byte[] data = Files.readAllBytes(file);
      data[5] ^= 0x01; // rompe il tag GCM della pagina
      Files.write(file, data);
      assertEquals(-1, order.get(0));
    }
  }

  @Test void aShorterOrderCanBePublished(@TempDir Path dir) throws Exception {
    // capienza 10, ma il filtro ne tiene solo 3
    Order.Writer w = Order.writer(dir, 10, 0);
    for (int i = 0; i < 3; i++) w.set(i, i * 2);
    try (Order order = w.finish(3)) {
      assertTrue(order.isStored());
      assertEquals(3, order.size());
      assertEquals(0, order.get(0));
      assertEquals(2, order.get(1));
      assertEquals(4, order.get(2));
      assertEquals(-1, order.get(3));
    }
    try (var files = Files.list(dir)) {
      assertEquals(0, files.count());
    }
  }

  @Test void anEmptyShorterOrderIsAllowed(@TempDir Path dir) throws Exception {
    // NODUPS con tutte le chiavi duplicate: l'ordine e' vuoto, il chiamante lo rifiuta
    Order.Writer w = Order.writer(dir, 10, 0);
    try (Order order = w.finish(0)) {
      assertEquals(0, order.size());
    }
  }

  @Test void aWrongShorterSizeIsRejected(@TempDir Path dir) throws Exception {
    Order.Writer w = Order.writer(dir, 10, 0);
    w.set(0, 0);
    w.set(1, 1);
    assertThrows(java.io.IOException.class, () -> w.finish(3));
    w.abort();
  }

  @Test void anInMemoryOrderCanBePublishedShorter(@TempDir Path dir) throws Exception {
    Order.Writer w = Order.writer(dir, 10, 1000);
    for (int i = 0; i < 4; i++) w.set(i, 9 - i);
    try (Order order = w.finish(4)) {
      assertFalse(order.isStored());
      assertEquals(4, order.size());
      assertEquals(9, order.get(0));
      assertEquals(6, order.get(3));
      assertEquals(16, order.memoryBytes()); // 4 int, non 10
    }
  }

  private static Path onlyFile(Path dir) throws Exception {
    try (var files = Files.list(dir)) {
      return files.findFirst().orElseThrow();
    }
  }

  private static boolean contains(byte[] hay, byte[] needle) {
    outer:
    for (int i = 0; i + needle.length <= hay.length; i++) {
      for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer;
      return true;
    }
    return false;
  }
}
