package mvsedit.primary;

/**
 * Avanzamento di una ricerca/cambio su un file enorme, da mostrare nella barra
 * di stato: un'animazione ASCII ({@code | / - \}) che cambia ogni 250 ms e la
 * percentuale di righe gia' lette. Per {@code FIND ALL} / {@code CHANGE ALL}
 * mostra anche quanti elementi sono stati trovati (e cambiati) finora.
 *
 * <p>La scansione gira sull'EDT, quindi un {@code javax.swing.Timer} non
 * scatterebbe: e' il ciclo di scansione a chiedere {@link #due(long)} e a
 * ridisegnare la barra di stato quando e' ora. Per questo l'orologio arriva
 * dall'esterno (nanoTime del chiamante) e la classe resta testabile senza
 * attese.</p>
 */
public final class ScanProgress {
  /** Intervallo fra due aggiornamenti della barra di stato (ms). */
  public static final long INTERVAL_MS = 250;
  private static final char[] SPIN = { '|', '/', '-', '\\' };

  /** Contatori da mostrare oltre alla percentuale. */
  public enum Counters { NONE, FOUND, FOUND_CHANGED }

  private final String verb;
  private final long total;
  private final long intervalNanos;
  private final Counters counters;
  private long next;   // nanoTime del prossimo aggiornamento dovuto
  private int frame;

  public ScanProgress(String verb, long total, Counters counters) {
    this(verb, total, counters, System.nanoTime());
  }

  /**
   * @param verb     etichetta del comando ("FIND", "CHANGE", "FIND ALL", ...)
   * @param total    righe da scandire
   * @param startNanos istante d'inizio: il primo aggiornamento e' fra 250 ms
   */
  public ScanProgress(String verb, long total, Counters counters, long startNanos) {
    this.verb = verb == null || verb.isEmpty() ? "SCAN" : verb;
    this.total = Math.max(0, total);
    this.counters = counters == null ? Counters.NONE : counters;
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

  /**
   * Testo per la barra di stato, es.
   * {@code FIND ALL: / 45% (1234/2700 lines) - 12 found}.
   * La percentuale si ferma a 99 durante la scansione: il 100 lo annuncia il
   * messaggio finale del comando.
   */
  public String message(long done, int found, int changed) {
    long read = Math.max(0, Math.min(done, total));
    long pct = total == 0 ? 100 : Math.min(99, read * 100 / total);
    StringBuilder sb = new StringBuilder();
    sb.append(verb).append(": ").append(frame()).append(' ')
      .append(pct).append("% (").append(read).append('/').append(total).append(" lines)");
    if (counters != Counters.NONE) sb.append(" - ").append(found).append(" found");
    if (counters == Counters.FOUND_CHANGED) sb.append(", ").append(changed).append(" changed");
    return sb.toString();
  }
}
