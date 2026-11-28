package mvsedit.io.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Cache LRU con budget in byte: sfratto, righe giganti, contatori. */
public class RowCacheTest {
  @Test public void storesAndFinds() {
    RowCache c = new RowCache(10_000);
    c.put(3, "tre");
    assertEquals("tre", c.get(3));
    assertEquals(1, c.size());
    assertNull(c.get(4));
    assertEquals(1, c.hits());
    assertEquals(1, c.misses());
  }

  @Test public void evictsTheLeastRecentlyUsed() {
    // ogni riga costa 10 + 40 = 50 byte: ne stanno 4
    RowCache c = new RowCache(200);
    c.put(0, "0123456789");
    c.put(1, "0123456789");
    c.put(2, "0123456789");
    c.put(3, "0123456789");
    assertEquals(4, c.size());
    c.get(0);                      // 0 diventa la più recente
    c.put(4, "0123456789");        // deve uscire 1
    assertNotNull(c.peek(0));
    assertNull(c.peek(1));
    assertNotNull(c.peek(4));
    assertEquals(4, c.size());
    assertTrue(c.bytes() <= 200);
  }

  @Test public void aLineBiggerThanTheWholeBudgetIsNotCached() {
    RowCache c = new RowCache(100);
    c.put(0, "x".repeat(500));
    assertEquals(0, c.size());
    assertEquals(0, c.bytes());
    assertNull(c.peek(0));
  }

  @Test public void replacingARowDoesNotDoubleCount() {
    RowCache c = new RowCache(10_000);
    c.put(0, "aaaa");
    long first = c.bytes();
    c.put(0, "bbbb");
    assertEquals(first, c.bytes());
    c.put(0, "bb");
    assertEquals(2 + RowCache.STRING_OVERHEAD, c.bytes());
  }

  @Test public void removeAndClear() {
    RowCache c = new RowCache(10_000);
    c.put(0, "a");
    c.put(1, "b");
    c.remove(0);
    assertNull(c.peek(0));
    assertEquals(1 + RowCache.STRING_OVERHEAD, c.bytes());
    c.clear();
    assertEquals(0, c.bytes());
    assertEquals(0, c.size());
    assertEquals(0, c.hits());
  }

  @Test public void zeroBudgetStillWorks() {
    RowCache c = new RowCache(0);
    c.put(0, "a");
    assertEquals(0, c.size());
  }
}
