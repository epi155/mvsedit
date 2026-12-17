package mvsedit.primary;

/**
 * Politica del comando SORT: stima la memoria del percorso in memoria e decide
 * se il range puo' essere ordinato cosi' oppure se richiede il merge esterno.
 *
 * <p>Il SORT in memoria costruisce una chiave {@code int[]} per ogni riga e per
 * ogni campo, una riga ordinabile ({@code SortRow}), la lista degli indici e le
 * pre-immagini undo: su un file da milioni di righe e' un OOM. La guardia e'
 * pura e headless-testabile, cosi' le soglie si verificano senza allocare i
 * buffer reali.
 *
 * <p>Il budget e' un quarto dello heap (entro {@link #MIN_BUDGET} e
 * {@link #MAX_BUDGET}): lascia libero il resto per il buffer, il journal e la
 * UI. La stima e' prudente: usa la lunghezza massima del record per le
 * pre-immagini, non la media. Oltre il budget si passa sempre al merge esterno
 * cifrato: in EDIT su disco la piece table applica l'ordine in modo pigro, in
 * memoria lo applica {@link SortApply} senza chiavi ne' pre-immagini per riga.
 */
public final class SortPolicy {
  /** Budget minimo per le strutture del SORT (anche su heap piccoli). */
  public static final long MIN_BUDGET = 16L * 1024 * 1024;
  /** Budget massimo: oltre, conviene comunque il merge esterno. */
  public static final long MAX_BUDGET = 256L * 1024 * 1024;
  /** Oltre questo numero di righe la storia undo non si tiene. */
  public static final int UNDO_MAX_ROWS = 100_000;
  /** Oltre questi byte di pre-immagini la storia undo non si tiene. */
  public static final long UNDO_MAX_BYTES = 64L * 1024 * 1024;

  /** Esito della guardia. */
  public enum Mode {
    /** Il range sta nel budget: si usa l'algoritmo in memoria. */
    IN_MEMORY,
    /** Range troppo grande: serve il merge esterno. */
    EXTERNAL
  }

  /** Decisione della guardia, con i numeri che l'hanno prodotta. */
  public static final class Decision {
    public final Mode mode;
    /** True quando le pre-immagini undo stanno nel loro budget. */
    public final boolean keepUndo;
    public final long estimatedBytes;
    public final long budgetBytes;

    Decision(Mode mode, boolean keepUndo, long estimatedBytes, long budgetBytes) {
      this.mode = mode;
      this.keepUndo = keepUndo;
      this.estimatedBytes = estimatedBytes;
      this.budgetBytes = budgetBytes;
    }
  }

  private SortPolicy() {}

  /** Budget per le strutture del SORT: un quarto dello heap, entro i limiti. */
  public static long budget(long heap) {
    long quarter = heap <= 0 ? 0 : heap / 4;
    return Math.min(MAX_BUDGET, Math.max(MIN_BUDGET, quarter));
  }

  /**
   * Stima dei byte heap del percorso in memoria.
   *
   * @param rows      righe partecipanti
   * @param keyInts   somma delle larghezze dei campi (un {@code int} per colonna)
   * @param textChars lunghezza massima del record (limite superiore prudente)
   * @param diskEdit  true se il buffer e' in EDIT su disco (le {@code Line}
   *                  vengono copiate subito per non perdere i flag)
   */
  public static long estimate(long rows, long keyInts, long textChars, boolean diskEdit) {
    if (rows <= 0) return 0;
    // SORT accetta al massimo cinque campi: 16 byte di header per chiave.
    long keys = rows * (4L * Math.max(0, keyInts) + 80L);
    long rowsAndIdx = rows * 64L;
    long undo = rows * (4L * Math.max(0, textChars) + 192L);
    long clone = diskEdit ? rows * (4L * Math.max(0, textChars) + 96L) : 0L;
    return keys + rowsAndIdx + undo + clone;
  }

  /** True quando la storia undo del SORT sta nel suo budget. */
  public static boolean undoFits(long rows, long textChars) {
    if (rows <= 0) return true;
    if (rows > UNDO_MAX_ROWS) return false;
    return rows * (4L * Math.max(0, textChars) + 192L) <= UNDO_MAX_BYTES;
  }

  /**
   * Decide il percorso per un range di {@code rows} righe.
   *
   * @param diskEdit  true in EDIT su disco
   * @param rows      righe partecipanti al sort
   * @param keyInts   somma delle larghezze dei campi
   * @param textChars lunghezza massima del record
   * @param heap      heap massimo della JVM ({@code Runtime.maxMemory()})
   */
  public static Decision decide(boolean diskEdit, long rows, long keyInts,
                                long textChars, long heap) {
    long budget = budget(heap);
    long estimate = estimate(rows, keyInts, textChars, diskEdit);
    boolean keepUndo = undoFits(rows, textChars);
    Mode mode = estimate <= budget ? Mode.IN_MEMORY : Mode.EXTERNAL;
    return new Decision(mode, keepUndo, estimate, budget);
  }
}
