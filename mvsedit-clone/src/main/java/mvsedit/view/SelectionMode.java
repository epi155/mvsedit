package mvsedit.view;

import mvsedit.edit.FlowMark;
import mvsedit.edit.RectMark;
import mvsedit.edit.Selection;

import java.util.prefs.Preferences;

/**
 * Modalità di selezione del testo ({@code Settings > Selection}):
 *
 * <ul>
 *   <li>{@link #BLOCK} - rettangolo mainframe: le stesse colonne su ogni riga
 *       (default, comportamento storico);</li>
 *   <li>{@link #TEXT} - flusso dei text editor: dall'ancora al cursore, con la
 *       prima e l'ultima riga parziali.</li>
 * </ul>
 *
 * La scelta è persistita come le altre preferenze della finestra; cambiare
 * modalità converte la selezione attiva (stessi estremi e stessa ancora), così
 * il rettangolo diventa subito un flusso e viceversa.
 */
public enum SelectionMode {
  BLOCK("Block"), TEXT("Text");

  private final String label;

  SelectionMode(String label) { this.label = label; }

  public String label() { return label; }

  public boolean isText() { return this == TEXT; }

  /** Nuova selezione che parte da una cella (drag del mouse, Shift+frecce). */
  public Selection start(int row, int col) {
    return this == TEXT ? FlowMark.start(row, col) : RectMark.start(row, col);
  }

  /** Selezione di una singola riga da estremi inclusivi (doppio clic sulla parola). */
  public Selection row(int row, int from, int to) {
    return cells(row, from, row, to);
  }

  /**
   * Selezione dalle celle inclusive {@code (anchorRow, anchorCol)} ..
   * {@code (caretRow, caretCol)}: l'ancora resta sul primo estremo, il caret
   * sul confine che segue il secondo. Il drag del mouse la usa con l'ancora
   * del press e la cella sotto il mouse, così la cella del mouse è sempre
   * selezionata (in avanti il caret va alla cella successiva, all'indietro
   * resta sulla cella del mouse).
   */
  public Selection cells(int anchorRow, int anchorCol, int caretRow, int caretCol) {
    return this == TEXT
        ? FlowMark.cells(anchorRow, anchorCol, caretRow, caretCol)
        : RectMark.cells(anchorRow, anchorCol, caretRow, caretCol);
  }

  /**
   * Converte una selezione attiva in questa modalità conservando ancora,
   * caret, verso e l'eventuale trim di Ctrl+A. Una selezione già del tipo
   * giusto viene restituita così com'è.
   */
  public Selection convert(Selection s) {
    if (s == null) return null;
    if (this == TEXT) {
      if (s instanceof FlowMark) return s;
      if (s instanceof RectMark) return ((RectMark) s).asText();
      return s;
    }
    if (s instanceof RectMark) return s;
    if (s instanceof FlowMark) return ((FlowMark) s).asBlock();
    return s;
  }

  public static SelectionMode fromLabel(String s) {
    if (s != null && s.trim().equalsIgnoreCase("TEXT")) return TEXT;
    return BLOCK;
  }

  private static final String NODE = "mvsedit/clone";
  private static final String KEY = "selection.mode";

  public static SelectionMode load() {
    return load(Preferences.userRoot().node(NODE));
  }

  static SelectionMode load(Preferences prefs) {
    try { return fromLabel(prefs.get(KEY, BLOCK.label())); }
    catch (Exception e) { return BLOCK; }
  }

  public static void save(SelectionMode m) {
    save(Preferences.userRoot().node(NODE), m);
  }

  static void save(Preferences prefs, SelectionMode m) {
    try {
      prefs.put(KEY, (m == null ? BLOCK : m).label());
      prefs.flush(); // cross-process visibility, like the other chrome prefs
    } catch (Exception ignored) { /* sandbox: keep default */ }
  }
}
