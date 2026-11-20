package mvsedit.io;

/**
 * Avanzamento di un salvataggio, per la barra di stato: il chiamante riceve
 * ({@code done}, {@code total}) a ogni riga scritta. Un file grande impiega
 * abbastanza da meritare un riscontro, e il salvataggio gira sull'EDT come la
 * scansione di FIND/CHANGE: chi aggiorna la UI deve ridisegnare subito
 * ({@code EditFrame.flushStatus}) e limitare gli aggiornamenti a un intervallo
 * (vedi {@code mvsedit.view.SaveProgress}).
 *
 * <p>Headless: nessun accesso alla UI, {@link #NONE} per chi non vuole
 * riscontro.
 */
public interface SaveListener {
  /**
   * @param done  righe scritte finora
   * @param total righe totali del buffer (0 se sconosciute)
   */
  void progress(long done, long total);

  /** Nessun riscontro (chiamate non interattive, test). */
  SaveListener NONE = (done, total) -> { };
}
