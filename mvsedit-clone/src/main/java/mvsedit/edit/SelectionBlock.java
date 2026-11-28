package mvsedit.edit;

import mvsedit.model.Buffer;

import java.util.List;

/**
 * Unico ingresso di copy/cut/select-all per una {@link Selection}: smista al
 * rettangolo ({@link RectBlock}) o al flusso ({@link FlowBlock}). Il resto del
 * programma non deve conoscere il tipo concreto.
 */
public final class SelectionBlock {
  private SelectionBlock() {}

  public static List<String> copy(Buffer b, Selection sel, boolean excludeFormal) {
    if (sel instanceof FlowMark) return FlowBlock.copy(b, (FlowMark) sel);
    return RectBlock.copy(b, (RectMark) sel, excludeFormal);
  }

  public static void cut(Buffer b, Selection sel, boolean excludeFormal) {
    if (sel instanceof FlowMark) { FlowBlock.cut(b, (FlowMark) sel); return; }
    RectBlock.cut(b, (RectMark) sel, excludeFormal);
  }

  /**
   * Eliminazione vera della selezione ({@code DELETE}/{@code Backspace}): il
   * rettangolo fa scorrere a sinistra la coda di ogni riga, il flusso unisce le
   * righe. Non tocca mai gli appunti.
   */
  public static DeleteResult delete(Buffer b, Selection sel) {
    if (sel instanceof FlowMark) return FlowBlock.delete(b, (FlowMark) sel);
    if (sel instanceof RectMark) return RectBlock.delete(b, (RectMark) sel);
    return DeleteResult.nothing();
  }

  public static long selectionBytes(Buffer b, Selection sel, boolean excludeFormal) {
    if (sel instanceof FlowMark) return FlowBlock.selectionBytes(b, (FlowMark) sel);
    return RectBlock.selectionBytes(b, (RectMark) sel, excludeFormal);
  }

  /**
   * Tutto il file nella modalità richiesta. I record fissi restano sempre un
   * rettangolo pieno fino a LRECL (il padding è dato reale).
   *
   * @param textMode true per la selezione di flusso
   * @return la selezione, o null se vuota o oltre il limite
   */
  public static Selection selectAll(Buffer b, boolean textMode) {
    if (b == null || b.size() == 0) return null;
    if (textMode && !b.isFixedLrecl()) return FlowBlock.selectAll(b);
    return RectBlock.selectAll(b);
  }
}
