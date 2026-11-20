package mvsedit.view;

/**
 * Riscontro di salvataggio per la barra di stato: un'animazione ASCII
 * ({@code | / - \}) che cambia ogni 250 ms e la percentuale di righe scritte,
 * es. {@code | Saving data.txt 42%}.
 *
 * <p>Come per la scansione di FIND/CHANGE, il salvataggio gira sull'EDT:
 * un {@code javax.swing.Timer} non scatterebbe, quindi e' il ciclo di
 * scrittura a chiedere {@link #due(long)} e a ridisegnare la barra quando e'
 * ora. L'orologio arriva dall'esterno ({@code nanoTime} del chiamante), cosi'
 * la classe e' pura e testabile senza attese.
 */
public final class SaveProgress {
  /** Intervallo fra due aggiornamenti della barra di stato (ms). */
  public static final long INTERVAL_MS = 250;
  private static final char[] SPIN = { '|', '/', '-', '\\' };

  private final String name;
  private final long total;
  private final long intervalNanos;
  private long next;   // nanoTime del prossimo aggiornamento dovuto
  private int frame;

  public SaveProgress(String name, long total) {
    this(name, total, System.nanoTime());
  }

  /**
   * @param name       nome del file da mostrare (null/vuoto: "file")
   * @param total      righe totali del buffer (0 = sconosciute)
   * @param startNanos istante d'inizio: il primo aggiornamento e' fra 250 ms
   */
  public SaveProgress(String name, long total, long startNanos) {
    this.name = name == null || name.isEmpty() ? "file" : name;
    this.total = Math.max(0, total);
    this.intervalNanos = INTERVAL_MS * 1_000_000L;
    this.next = startNanos + intervalNanos;
  }

  /** True quando e' passato l'intervallo: consuma il frame successivo. */
  public boolean due(long nowNanos) {
    if (nowNanos < next) return false;
    next = nowNanos + intervalNanos;
    frame++;
    return true;
  }

  /** Carattere dell'animazione corrente ({@code |}, {@code /}, {@code -}, {@code \}). */
  public char frame() { return SPIN[Math.floorMod(frame, SPIN.length)]; }

  /** Percentuale di righe scritte, ferma a 99 durante il salvataggio. */
  public int percent(long done) {
    if (total <= 0) return 0;
    long read = Math.max(0, Math.min(done, total));
    return (int) Math.min(99, read * 100 / total);
  }

  /** Testo per la barra di stato, es. {@code | Saving data.txt 42%}. */
  public String message(long done) {
    return frame() + " Saving " + name + " " + percent(done) + "%";
  }
}
