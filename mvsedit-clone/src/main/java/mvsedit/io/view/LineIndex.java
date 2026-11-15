package mvsedit.io.view;

/**
 * Indice sparso di un file di testo: il numero di righe, la larghezza massima,
 * se il file e' ASCII puro e alcune "àncore" (offset di inizio riga + numero di
 * riga) ogni tot byte. Da un'àncora la riga voluta si raggiunge scorrendo al
 * massimo un blocco, quindi il costo di {@code readLine(row)} e' O(blocco) e la
 * memoria dell'indice e' pochi byte per MiB (un file da 1 GiB ne occupa ~12 KB).
 *
 * <p>Immutabile. Costruito da {@link LineIndexer}.
 */
public final class LineIndex {
  private final long fileSize;
  private final int lineCount;
  private final int maxLineBytes;
  private final boolean asciiOnly;
  private final boolean lastLineTerminated;
  private final long[] offsets; // offset di inizio riga delle àncore
  private final int[] rows;     // numero di riga delle àncore (crescente)

  public LineIndex(long fileSize, int lineCount, int maxLineBytes, boolean asciiOnly,
                   boolean lastLineTerminated, long[] offsets, int[] rows) {
    if (offsets.length != rows.length) throw new IllegalArgumentException("offsets/rows");
    this.fileSize = fileSize;
    this.lineCount = lineCount;
    this.maxLineBytes = maxLineBytes;
    this.asciiOnly = asciiOnly;
    this.lastLineTerminated = lastLineTerminated;
    this.offsets = offsets.clone();
    this.rows = rows.clone();
  }

  public long fileSize() { return fileSize; }
  public int lineCount() { return lineCount; }
  public int maxLineBytes() { return maxLineBytes; }
  /** True quando nessun byte del file ha il bit alto: decodifica 1:1 con Latin-1. */
  public boolean asciiOnly() { return asciiOnly; }
  /** True quando l'ultima riga finisce con un terminatore (niente riga "aperta"). */
  public boolean lastLineTerminated() { return lastLineTerminated; }

  /** Numero di àncore salvate. */
  public int anchors() { return rows.length; }
  public long offsetAt(int k) { return offsets[k]; }
  public int rowAt(int k) { return rows[k]; }

  /** L'àncora da cui partire per raggiungere {@code row} (la più vicina prima). */
  public int blockOf(int row) {
    int lo = 0, hi = rows.length - 1;
    if (hi < 0) return -1;
    while (lo < hi) {
      int mid = (lo + hi + 1) >>> 1;
      if (rows[mid] <= row) lo = mid; else hi = mid - 1;
    }
    return lo;
  }

  /** Memoria approssimativa occupata dall'indice. */
  public long approxBytes() { return 64 + 8L * rows.length + 4L * rows.length; }
}
