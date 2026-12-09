package mvsedit.edit;

/**
 * Una selezione attiva sul testo del file, in coordinate (riga, colonna)
 * del buffer. Due implementazioni:
 *
 * <ul>
 *   <li>{@link RectMark} - il rettangolo del mainframe: le stesse colonne su
 *       tutte le righe selezionate;</li>
 *   <li>{@link FlowMark} - la selezione "di flusso" dei text editor: dalla
 *       posizione dell'ancora a quella del cursore, con la prima e l'ultima
 *       riga parziali e le righe intermedie intere.</li>
 * </ul>
 *
 * <p>Ancora e cursore sono <b>confini</b> di inserimento, come in un text
 * editor: il cursore non è la cella selezionata ma il punto in cui finisce la
 * selezione. Per questo {@code Shift+Right} sul primo carattere di una parola
 * ne seleziona uno solo, e il caret resta sulla cella successiva. I metodi
 * {@link #span} e {@link #bounds} continuano però a parlare di celle
 * <b>incluse</b>, così pittura, copia e taglio non cambiano.
 *
 * La selezione porta con sé il proprio tipo, così estenderla con Shift+frecce
 * continua nello stesso modello. Cambiare modalità in
 * {@code Settings > Selection} converte però la selezione attiva nell'altro
 * modello (stessi estremi e stessa ancora), perciò dopo il cambio le frecce
 * proseguono nel tipo nuovo.
 */
public interface Selection {
  /** Prima riga del buffer toccata dalla selezione (inclusa). */
  int firstRow();

  /** Ultima riga del buffer toccata dalla selezione (inclusa). */
  int lastRow();

  /**
   * Colonne selezionate di una riga, {@code [from, to]} inclusivi, oppure
   * {@code null} quando la riga non fa parte della selezione o non ha celle
   * selezionate. {@code text} è il testo della riga (può essere vuoto).
   */
  int[] span(int row, String text);

  /** Estremi normalizzati (celle incluse), usati dai messaggi e dai test. */
  int[] bounds();

  /** Estremi normalizzati (per il rettangolo è lo stesso di {@link #bounds()}). */
  int[] normalized();

  /** True quando l'estremo "caret" è ancora su questa cella. */
  boolean caretAt(int row, int col);

  /** Copia immutabile con il caret spostato (l'ancora resta ferma). */
  Selection withCaret(int row, int col);

  /** True per il rettangolo, false per la selezione di flusso. */
  boolean isBlock();

  /**
   * True quando ancora e cursore sono lo stesso confine: nessuna cella
   * selezionata (il "seme" di una selezione appena iniziata). Un cursore
   * normale non è una selezione e DELETE deve cancellare un carattere.
   */
  boolean isEmpty();

  /**
   * True quando la selezione copre al massimo una cella (un click senza
   * drag): serve al rilascio del mouse per scartare il clic.
   */
  boolean isSingleCell();
}
