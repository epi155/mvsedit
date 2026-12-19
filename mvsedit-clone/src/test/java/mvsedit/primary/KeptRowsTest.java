package mvsedit.primary;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Compact kept-row set and 1-based rank of the condition filter. */
class KeptRowsTest {

  @Test void emptyRangeHasNoKeptRows() {
    KeptRows k = KeptRows.scan(0, pos -> true);
    assertEquals(0, k.size());
    assertEquals(0, k.keptCount());
    assertFalse(k.kept(0));
    assertEquals(0, k.rank(0));
    KeptRows neg = KeptRows.scan(-5, pos -> true);
    assertEquals(0, neg.size());
    assertEquals(0, neg.keptCount());
  }

  @Test void allOrNothing() {
    KeptRows none = KeptRows.scan(10, pos -> false);
    assertEquals(10, none.size());
    assertEquals(0, none.keptCount());
    for (int i = 0; i < 10; i++) {
      assertFalse(none.kept(i));
      assertEquals(0, none.rank(i));
    }
    KeptRows all = KeptRows.scan(10, pos -> true);
    assertEquals(10, all.keptCount());
    for (int i = 0; i < 10; i++) {
      assertTrue(all.kept(i));
      assertEquals(i + 1, all.rank(i));
    }
  }

  @Test void keptAndRankAcrossWordBoundaries() {
    int n = 200;
    int[] want = new int[n];
    int count = 0;
    for (int i = 0; i < n; i++) {
      if (i % 3 == 0) want[i] = ++count;
    }
    KeptRows k = KeptRows.scan(n, pos -> pos % 3 == 0);
    assertEquals(n, k.size());
    assertEquals(count, k.keptCount());
    for (int i = 0; i < n; i++) {
      assertEquals(want[i] > 0, k.kept(i), "kept " + i);
      assertEquals(want[i], k.rank(i), "rank " + i);
    }
    assertFalse(k.kept(-1));
    assertFalse(k.kept(n));
    assertEquals(0, k.rank(-1));
    assertEquals(0, k.rank(n));
  }

  @Test void theLastBitOfAWordAndTheFirstOfTheNext() {
    KeptRows k = KeptRows.scan(130, pos -> pos == 63 || pos == 64 || pos == 127 || pos == 128);
    assertEquals(4, k.keptCount());
    assertTrue(k.kept(63));
    assertTrue(k.kept(64));
    assertTrue(k.kept(127));
    assertTrue(k.kept(128));
    assertEquals(1, k.rank(63));
    assertEquals(2, k.rank(64));
    assertEquals(3, k.rank(127));
    assertEquals(4, k.rank(128));
    assertEquals(0, k.rank(62));
    assertEquals(0, k.rank(65));
    assertEquals(0, k.rank(129));
  }
}
