package mvsedit.edit;

/**
 * Esito di un'eliminazione vera della selezione ({@code DELETE}/{@code Backspace}
 * su una selezione). A differenza del taglio ({@code Ctrl+X}, che svuota le
 * celle), questa operazione rimuove il testo: la selezione Block fa scorrere a
 * sinistra la coda di ogni riga, la selezione Text attacca la coda dell'ultima
 * riga alla prima e toglie le righe intermedie.
 *
 * <p>Valore immutabile, headless-testabile.
 */
public final class DeleteResult {
  /** True quando l'operazione (anche un no-op) e' andata a buon fine. */
  public final boolean ok;
  /** Riga del cursore dopo l'eliminazione, -1 quando non e' cambiato nulla. */
  public final int row;
  /** Colonna del cursore dopo l'eliminazione. */
  public final int col;
  /** Messaggio d'errore (solo quando {@link #ok} e' false). */
  public final String message;

  private DeleteResult(boolean ok, int row, int col, String message) {
    this.ok = ok;
    this.row = row;
    this.col = col;
    this.message = message == null ? "" : message;
  }

  /** Eliminazione eseguita: il cursore va su (row, col). */
  public static DeleteResult done(int row, int col) {
    return new DeleteResult(true, Math.max(0, row), Math.max(0, col), "");
  }

  /** Niente da eliminare (nessuna cella selezionata): il tasto e' consumato. */
  public static DeleteResult nothing() {
    return new DeleteResult(true, -1, 0, "");
  }

  /** Rifiutata senza modificare il buffer (es. unione oltre LRECL). */
  public static DeleteResult refused(String message) {
    return new DeleteResult(false, -1, 0, message);
  }
}
