package mvsedit.primary;

/**
 * Spazio su disco richiesto dal merge esterno del SORT.
 *
 * <p>I run contengono le chiavi (compatte, un varint per valore) per non
 * rileggere il testo a ogni passo del merge. Se non c'e' spazio sufficiente si
 * ripiega sui soli {@code pos}: i run diventano molto piu' piccoli, ma il merge
 * ricalcola le chiavi dal buffer. Sotto anche questa soglia il SORT viene
 * rifiutato con un messaggio esplicito, mai con un errore di scrittura a meta'
 * strada.
 *
 * <p>Puro e headless-testabile.
 */
public final class SortSpace {
  /** Margine lasciato libero nella cartella di swap. */
  public static final long RESERVE = 64L * 1024 * 1024;
  /** Fattore prudente: il merge multi-passo puo' tenere due generazioni di run. */
  public static final double FACTOR = 2.5;

  public enum Mode {
    /** Run con chiavi. */
    KEYS,
    /** Run con i soli {@code pos}; chiavi ricalcolate nel merge. */
    POSITIONS,
    /** Spazio insufficiente. */
    REFUSE
  }

  public static final class Plan {
    public final Mode mode;
    public final long estimatedBytes;
    public final long neededBytes;

    Plan(Mode mode, long estimatedBytes, long neededBytes) {
      this.mode = mode;
      this.estimatedBytes = estimatedBytes;
      this.neededBytes = neededBytes;
    }
  }

  private SortSpace() {}

  /** Byte stimati di un run con chiavi per riga. */
  public static long keysPerRow(int keyWidth) {
    return 4L * Math.max(0, keyWidth) + 40L;
  }

  /** Byte stimati di un run con i soli pos per riga. */
  public static long positionsPerRow() {
    return 20L;
  }

  /**
   * Decide se i run possono conservare le chiavi, solo i pos o se lo spazio e'
   * insufficiente.
   *
   * @param freeBytes spazio libero nella cartella di swap
   * @param rows      righe del range
   * @param keyWidth  somma delle larghezze dei campi
   */
  public static Plan plan(long freeBytes, long rows, int keyWidth) {
    long n = Math.max(0, rows);
    if (n == 0) return new Plan(Mode.KEYS, 0, 0);
    long keys = (long) (n * keysPerRow(keyWidth) * FACTOR) + RESERVE;
    long positions = (long) (n * positionsPerRow() * FACTOR) + RESERVE;
    if (freeBytes >= keys) return new Plan(Mode.KEYS, keys, keys);
    if (freeBytes >= positions) return new Plan(Mode.POSITIONS, positions, positions);
    return new Plan(Mode.REFUSE, keys, positions);
  }
}
