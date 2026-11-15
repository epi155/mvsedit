package mvsedit.view;

import java.awt.FontMetrics;
import java.util.List;

/**
 * Geometria del popup <i>Select...</i> dei charset: larghezza delle tre colonne
 * calcolata sui testi e minimi entro cui il ridimensionamento si ferma.
 *
 * <p>Il popup non usa piu' larghezze fisse: l'albero e la lista crescono e si
 * stringono con la finestra (come la colonna centrale dei bottoni) e si fermano
 * ai minimi qui sotto. Il conto sta qui perche' e' puro: prende le metriche del
 * font e i testi, non i widget, quindi si prova senza display.</p>
 */
public final class SelectDialogLayout {
  /** Righe visibili all'apertura (albero e lista). */
  public static final int ROWS = 18;
  /** Peso delle due colonne quando la finestra si allarga. */
  public static final int TREE_WEIGHT = 3;
  public static final int LIST_WEIGHT = 1;
  /** Larghezza minima delle due colonne: sotto non si stringono piu'. */
  public static final int TREE_MIN = 190;
  public static final int LIST_MIN = 120;
  /**
   * Tetto della colonna albero all'apertura: oltre si scorre in orizzontale e la
   * finestra si allarga a mano. Senza tetto una descrizione lunga (il catalogo
   * ne ha di lunghe) porterebbe il popup a meta' schermo.
   */
  public static final int TREE_MAX = 380;
  /** Respiro ai lati del testo dentro le celle. */
  public static final int CELL_PAD = 18;
  /** Spazio fra una colonna e l'altra. */
  public static final int COLUMN_GAP = 8;

  private SelectDialogLayout() {}

  /**
   * Larghezza della colonna albero: la riga piu' larga che ci puo' comparire.
   * La radice non si vede, ma conta comunque un livello: le famiglie stanno al
   * primo rientro e i charset al secondo. Il testo di un charset e' il nodo
   * completo (<i>codice</i> e, nella colonna di destra, la descrizione), quindi
   * la descrizione conta: senza di essa, espandendo una famiglia comparirebbe la
   * barra orizzontale.
   */
  public static int treeWidth(FontMetrics fm, List<String> families, List<String> entries,
                              int indentPerLevel, int chrome) {
    int step = Math.max(0, indentPerLevel);
    int names = Math.max(longest(fm, families) + step, longest(fm, entries) + 2 * step);
    int w = names + Math.max(0, chrome) + CELL_PAD;
    return Math.min(TREE_MAX, Math.max(TREE_MIN, w));
  }

  /** Larghezza della colonna lista: nome piu' lungo piu' la barra di scorrimento. */
  public static int listWidth(FontMetrics fm, List<String> names, int scrollbar) {
    return Math.max(LIST_MIN, longest(fm, names) + Math.max(0, scrollbar) + CELL_PAD);
  }

  /** Larghezza del testo piu' largo (0 quando la lista e' vuota). */
  public static int longest(FontMetrics fm, List<String> texts) {
    if (fm == null || texts == null) return 0;
    int w = 0;
    for (String t : texts) if (t != null) w = Math.max(w, fm.stringWidth(t));
    return w;
  }

  /** Larghezza minima della finestra: le tre colonne ai minimi, gap compresi. */
  public static int minimumWidth(int middleWidth, int chrome) {
    return TREE_MIN + Math.max(0, middleWidth) + LIST_MIN
        + 2 * COLUMN_GAP + Math.max(0, chrome);
  }
}
