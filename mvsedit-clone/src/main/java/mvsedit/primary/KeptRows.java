package mvsedit.primary;

import java.util.function.IntPredicate;

/**
 * Insieme compatto delle righe tenute da un filtro di condizione
 * ({@code INCLUDE}/{@code OMIT}) in un range, con il rango 1-based nella
 * sequenza originale.
 *
 * <p>Una bitset (1 bit per riga) piu' un prefisso di conteggi per parola
 * (4 byte ogni 64 righe) basta a {@link #kept(int)} e {@link #rank(int)} in
 * tempo costante, senza materializzare stringhe o liste di indici. Il rango e'
 * quello usato da {@code INREC} per {@code SEQNUM}: le righe omesse dal filtro
 * non sono numerate.
 *
 * <p>Puro e headless-testabile.
 */
public final class KeptRows {
  private final int size;
  private final long[] bits;
  private final int[] before;
  private final int kept;

  private KeptRows(int size, long[] bits, int[] before, int kept) {
    this.size = size;
    this.bits = bits;
    this.before = before;
    this.kept = kept;
  }

  /**
   * Costruisce l'insieme valutando {@code keep} su ogni posizione
   * {@code [0, rows)}.
   */
  public static KeptRows scan(int rows, IntPredicate keep) {
    int n = Math.max(0, rows);
    int words = (n + 63) >>> 6;
    long[] bits = new long[words];
    int count = 0;
    for (int i = 0; i < n; i++) {
      if (keep.test(i)) {
        bits[i >>> 6] |= 1L << (i & 63);
        count++;
      }
    }
    int[] before = new int[words];
    int acc = 0;
    for (int w = 0; w < words; w++) {
      before[w] = acc;
      acc += Long.bitCount(bits[w]);
    }
    return new KeptRows(n, bits, before, count);
  }

  /** Dimensione del range (comprese le righe non tenute). */
  public int size() { return size; }

  /** Numero di righe tenute. */
  public int keptCount() { return kept; }

  /** True quando {@code pos} e' nel range ed e' tenuta. */
  public boolean kept(int pos) {
    return pos >= 0 && pos < size
        && (bits[pos >>> 6] & (1L << (pos & 63))) != 0;
  }

  /**
   * Rango 1-based tra le righe tenute in ordine originale, oppure 0 quando la
   * posizione e' omessa o fuori dal range.
   */
  public int rank(int pos) {
    if (!kept(pos)) return 0;
    int w = pos >>> 6;
    int b = pos & 63;
    long mask = b == 63 ? -1L : ((1L << (b + 1)) - 1L);
    return before[w] + Long.bitCount(bits[w] & mask);
  }
}
