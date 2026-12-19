package mvsedit.edit;

import mvsedit.model.Buffer;

/**
 * Testo da pubblicare nella selezione PRIMARY di X11 quando la selezione
 * dell'editor cambia. Puro e testabile headless: la scrittura effettiva negli
 * appunti resta a {@link SysClip}.
 */
public final class PrimarySelection {
  private PrimarySelection() {}

  /**
   * Testo della selezione attiva da mettere in PRIMARY, oppure null quando non
   * c'è nulla da pubblicare: selezione assente/vuota, testo vuoto o oltre il
   * limite degli appunti interni ({@link RectBlock#MAX_SELECTION_BYTES}).
   *
   * @param excludeFormal true con NULLS ON: le celle formali oltre il testo non
   *                      entrano nella copia, come in Ctrl+C
   */
  public static String text(Buffer b, Selection sel, boolean excludeFormal) {
    if (b == null || sel == null || sel.isEmpty()) return null;
    if (SelectionBlock.selectionBytes(b, sel, excludeFormal) > RectBlock.MAX_SELECTION_BYTES) return null;
    String text = RectBlock.toText(SelectionBlock.copy(b, sel, excludeFormal));
    return text.isEmpty() ? null : text;
  }
}
