package mvsedit.primary;

import mvsedit.sort.SortFiles;
import mvsedit.sort.StoreOrder;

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
 * <p>Il piano conta solo le righe che partecipano al sort ({@code X}/{@code NX})
 * e, quando la permutazione finale vivra' su disco, anche i byte del suo file:
 * prima contava tutte le righe del range e ignorava l'ordine.
 *
 * <p>Puro e headless-testabile.
 */
public final class SortSpace {
  /** Margine lasciato libero nella cartella di swap. */
  public static final long RESERVE = 64L * 1024 * 1024;
  /** Fattore prudente: il merge multi-passo puo' tenere due generazioni di run. */
  public static final double FACTOR = 2.5;

  /** Messaggio del piano: lo spazio stimato non basta. */
  public static final String NO_SPACE = "SORT: not enough swap space";
  /** Messaggio di una scrittura fallita quando il disco e' davvero pieno. */
  public static final String DISK_FULL = "SORT: not enough swap space (disk full)";
  /** Messaggio quando un altro SORT tiene gia' lo spazio di swap. */
  public static final String BUSY =
      "SORT: swap space busy (another SORT is running) - try again later";
  /** Messaggio di una scrittura fallita per un motivo diverso dallo spazio. */
  public static final String TEMP_ERROR = "SORT: temporary file error";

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
   * Byte di un ordine su disco: pagine di {@link StoreOrder#PAGE_INTS} interi,
   * ciascuna cifrata con il tag GCM di {@link SortFiles#TAG}.
   */
  public static long orderBytes(long rows) {
    long n = Math.max(0, rows);
    if (n == 0) return 0;
    long pages = (n + StoreOrder.PAGE_INTS - 1) / StoreOrder.PAGE_INTS;
    return pages * (4L * StoreOrder.PAGE_INTS + SortFiles.TAG);
  }

  /**
   * Decide se i run possono conservare le chiavi, solo i pos o se lo spazio e'
   * insufficiente. Variante storica: nessun byte per l'ordine (in memoria).
   *
   * @param freeBytes spazio libero nella cartella di swap
   * @param rows      righe del range
   * @param keyWidth  somma delle larghezze dei campi
   */
  public static Plan plan(long freeBytes, long rows, int keyWidth) {
    return plan(freeBytes, rows, 0, keyWidth);
  }

  /**
   * Decide se i run possono conservare le chiavi, solo i pos o se lo spazio e'
   * insufficiente.
   *
   * @param freeBytes spazio libero nella cartella di swap
   * @param runRows   righe che partecipano al sort (finiscono nei run)
   * @param orderRows righe dell'ordine su disco, {@code 0} se resta in memoria
   * @param keyWidth  somma delle larghezze dei campi
   */
  public static Plan plan(long freeBytes, long runRows, long orderRows, int keyWidth) {
    long runs = Math.max(0, runRows);
    long order = orderBytes(orderRows);
    if (runs == 0 && order == 0) return new Plan(Mode.KEYS, 0, 0);
    long keys = (long) (runs * keysPerRow(keyWidth) * FACTOR) + order + RESERVE;
    long positions = (long) (runs * positionsPerRow() * FACTOR) + order + RESERVE;
    if (freeBytes >= keys) return new Plan(Mode.KEYS, keys, keys);
    if (freeBytes >= positions) return new Plan(Mode.POSITIONS, positions, positions);
    return new Plan(Mode.REFUSE, keys, positions);
  }

  /**
   * Messaggio per una scrittura fallita: "disco pieno" solo quando lo spazio
   * residuo e' davvero sotto il margine, altrimenti l'errore generico. Va
   * chiamato <b>prima</b> di cancellare i run gia' scritti, che libererebbero
   * spazio e nasconderebbero la causa.
   */
  public static String writeError(long freeNow) {
    return freeNow < RESERVE ? DISK_FULL : TEMP_ERROR;
  }
}
