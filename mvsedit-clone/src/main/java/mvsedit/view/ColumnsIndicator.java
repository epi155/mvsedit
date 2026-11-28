package mvsedit.view;

/**
 * Indicatore {@code Columns} della barra tab: puro e headless-testabile.
 *
 * <p>E' lo stesso gruppo della riga titolo 3270, {@code Columns 00001 00072}:
 * due campi a cinque cifre con zeri in testa, la prima e l'ultima colonna
 * visibile del record. Oltre 99999 si mostrano solo le cinque cifre meno
 * significative ({@code col mod 100000}), come i campi numerici a larghezza
 * fissa del 3270 (un file minimizzato puo' avere righe da milioni di colonne).
 *
 * <p>La barra tab lo disegna allineato a destra, fuori dallo scroll dei tab;
 * qui vive solo la formattazione, nessun componente Swing.
 */
public final class ColumnsIndicator {
  private ColumnsIndicator() {}

  /** Prefisso del gruppo, come sulla riga titolo. */
  public static final String PREFIX = "Columns";

  /** Cifre di ciascuno dei due campi. */
  public static final int DIGITS = 5;

  /** Larghezza del testo senza spazi di riempimento: 7 + 1 + 5 + 1 + 5. */
  public static final int LENGTH = PREFIX.length() + 1 + DIGITS + 1 + DIGITS;

  /**
   * Un campo a cinque cifre: zeri in testa e, oltre 99999, solo le cinque
   * cifre meno significative ({@code 100000 -> 00000}).
   */
  public static String field(int col) {
    return String.format("%05d", Math.floorMod(col, 100000));
  }

  /**
   * Ultima colonna visibile del record: la larghezza del record, limitata
   * dalla finestra a partire dalla colonna sinistra mostrata. Con
   * {@code leftCol = 0}, {@code dataWidth = 72}, {@code visibleCols = 72}
   * vale 72 (il record 1..72 tutto in vista).
   */
  public static int lastVisibleColumn(int leftCol, int dataWidth, int visibleCols) {
    return (int) Math.min((long) Math.max(0, dataWidth),
        (long) leftCol + Math.max(1, visibleCols));
  }

  /** Il gruppo completo, es. {@code "Columns 00001 00072"}. */
  public static String text(int leftCol, int dataWidth, int visibleCols) {
    return PREFIX + ' ' + field(leftCol + 1) + ' '
        + field(lastVisibleColumn(leftCol, dataWidth, visibleCols));
  }

  /**
   * Il gruppo tagliato alla larghezza disponibile (geometrie molto strette):
   * non supera mai {@code width} caratteri.
   */
  public static String text(int leftCol, int dataWidth, int visibleCols, int width) {
    if (width <= 0) return "";
    String t = text(leftCol, dataWidth, visibleCols);
    return t.length() <= width ? t : t.substring(0, width);
  }
}
