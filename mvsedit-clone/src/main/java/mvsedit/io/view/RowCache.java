package mvsedit.io.view;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Cache LRU di righe decodificate, con budget in <b>byte stimati</b> (non in
 * numero di righe): un file con record da 20.000 byte non può occupare la stessa
 * memoria di uno con record da 80. La stima di una {@code String} è
 * {@code length + 40} (header + array), conservativa per Latin-1 e per l'ASCII.
 *
 * <p>Una riga più grande del budget intero non viene messa in cache (evita di
 * svuotarla per niente). Headless-testabile.
 */
public final class RowCache {
  /** Costo fisso stimato per {@code String} (header + array). */
  public static final int STRING_OVERHEAD = 40;

  private final long maxBytes;
  private final LinkedHashMap<Integer, String> map =
      new LinkedHashMap<>(64, 0.75f, true); // accessOrder = true
  private long bytes;
  private int hits, misses;

  public RowCache(long maxBytes) {
    this.maxBytes = Math.max(0, maxBytes);
  }

  public long maxBytes() { return maxBytes; }
  public long bytes() { return bytes; }
  public int size() { return map.size(); }
  public int hits() { return hits; }
  public int misses() { return misses; }

  /** La riga in cache, oppure null (conta hit/miss). */
  public String get(int row) {
    String s = map.get(row); // accessOrder: tocca l'ordine
    if (s == null) misses++; else hits++;
    return s;
  }

  /** Versione senza contatori (per il repaint: non falsa le statistiche). */
  public String peek(int row) { return map.get(row); }

  public void put(int row, String text) {
    if (text == null) { remove(row); return; }
    long cost = cost(text);
    if (cost > maxBytes) { remove(row); return; }
    String old = map.put(row, text);
    if (old != null) bytes -= cost(old);
    bytes += cost;
    evict();
  }

  public void remove(int row) {
    String old = map.remove(row);
    if (old != null) bytes -= cost(old);
  }

  public void clear() {
    map.clear();
    bytes = 0;
    hits = 0;
    misses = 0;
  }

  /** Byte stimati di una stringa. */
  public static long cost(String s) { return s.length() + STRING_OVERHEAD; }

  private void evict() {
    Iterator<Map.Entry<Integer, String>> it = map.entrySet().iterator();
    while (bytes > maxBytes && it.hasNext()) {
      Map.Entry<Integer, String> e = it.next();
      bytes -= cost(e.getValue());
      it.remove();
    }
  }
}
