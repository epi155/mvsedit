package mvsedit.view;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Disposizione pura dello strip dei tab: quali tab si vedono, con quale
 * scroll e dove finisce la cella virtuale {@code +}. Headless-testabile:
 * nessun componente, nessun {@code FontMetrics}; le larghezze arrivano gia'
 * misurate.
 *
 * <p>Regola (decisa con l'utente):
 * <ul>
 *   <li>se tutti i tab ci stanno ({@code somma + larghezza + <= viewport}) non
 *       c'e' riserva: il {@code +} e' subito dopo l'ultimo tab;</li>
 *   <li>altrimenti lo strip trabocca: la zona utile dei tab e'
 *       {@code viewport - larghezza +}, il {@code +} occupa la fascia destra e
 *       i tab restano confinati a sinistra, mai sopra la cella;</li>
 *   <li>il tab che finisce sul confine viene tagliato (clip) a meta', come in
 *       ogni barra tab.</li>
 * </ul>
 *
 * <p>La larghezza della cella {@code +} la decide il chiamante: e' fissa e
 * quadrata (lato = altezza di una cella di griglia).
 */
public final class TabStripLayout {
  private TabStripLayout() {}

  /** Un tab visibile: indice logico e rettangolo gia' scrollato. */
  public static final class Slot {
    public final int index;
    public final int x;
    public final int width;

    private Slot(int index, int x, int width) {
      this.index = index;
      this.x = x;
      this.width = width;
    }

    @Override public String toString() { return "[" + index + " @" + x + "w" + width + "]"; }
  }

  /** Risultato completo di una disposizione. */
  public static final class Layout {
    /** Vero quando i tab non ci stanno tutti e lo strip scorre. */
    public final boolean overflow;
    /** Zona in cui possono stare i tab (viewport, meno il {@code +} in overflow). */
    public final int tabsWidth;
    /** Scroll applicato, gia' limitato a {@code [0, maxOffset]}. */
    public final int offset;
    /** Larghezza di tutti i tab. */
    public final int totalWidth;
    /** Ascissa della cella {@code +} (0-based, nel viewport). */
    public final int plusX;
    /** Larghezza della cella {@code +}. */
    public final int plusWidth;
    /** Tab visibili, in ordine di indice (i totalmente fuori vista mancano). */
    public final List<Slot> visible;

    private Layout(boolean overflow, int tabsWidth, int offset, int totalWidth,
        int plusX, int plusWidth, List<Slot> visible) {
      this.overflow = overflow;
      this.tabsWidth = tabsWidth;
      this.offset = offset;
      this.totalWidth = totalWidth;
      this.plusX = plusX;
      this.plusWidth = plusWidth;
      this.visible = Collections.unmodifiableList(visible);
    }
  }

  /** Somma delle larghezze; null/negativi valgono zero. */
  public static int totalWidth(int[] widths) {
    if (widths == null) return 0;
    long sum = 0;
    for (int w : widths) sum += Math.max(0, w);
    return (int) Math.min(Integer.MAX_VALUE, sum);
  }

  /** Vero quando {@code somma + +} supera il viewport. */
  public static boolean overflow(int[] widths, int viewportWidth, int plusWidth) {
    return (long) totalWidth(widths) + Math.max(0, plusWidth) > Math.max(0, viewportWidth);
  }

  /** Zona utile dei tab: tutto il viewport, meno la cella {@code +} in overflow. */
  public static int tabsWidth(int[] widths, int viewportWidth, int plusWidth) {
    int vp = Math.max(0, viewportWidth);
    return overflow(widths, vp, plusWidth) ? Math.max(0, vp - Math.max(0, plusWidth)) : vp;
  }

  /** Scroll massimo: quanto contenuto resta fuori dalla zona utile. */
  public static int maxOffset(int[] widths, int viewportWidth, int plusWidth) {
    return Math.max(0, totalWidth(widths) - tabsWidth(widths, viewportWidth, plusWidth));
  }

  /**
   * Scroll che porta il tab attivo in vista senza muovere il resto piu' del
   * necessario: uno scroll gia' valido resta, se il tab e' a sinistra si
   * allinea al bordo sinistro, se e' a destra al bordo destro della zona
   * utile (mai sotto il {@code +}).
   */
  public static int offsetToReveal(int[] widths, int viewportWidth, int plusWidth,
      int offset, int active) {
    int tabsW = tabsWidth(widths, viewportWidth, plusWidth);
    int max = maxOffset(widths, viewportWidth, plusWidth);
    int off = clamp(offset, 0, max);
    if (widths == null || active < 0 || active >= widths.length) return off;
    int x = 0;
    for (int i = 0; i < active; i++) x += Math.max(0, widths[i]);
    int w = Math.max(0, widths[active]);
    if (x < off) off = x;
    else if (x + w > off + tabsW) off = x + w - tabsW;
    return clamp(off, 0, max);
  }

  /**
   * Disposizione completa con lo scroll richiesto (viene limitato): i tab
   * visibili con il loro rettangolo, la posizione del {@code +} e i flag.
   */
  public static Layout compute(int[] widths, int viewportWidth, int plusWidth, int offset) {
    int vp = Math.max(0, viewportWidth);
    int plus = Math.max(0, plusWidth);
    int total = totalWidth(widths);
    boolean over = (long) total + plus > vp;
    int tabsW = over ? Math.max(0, vp - plus) : vp;
    int max = Math.max(0, total - tabsW);
    int off = clamp(offset, 0, max);
    int plusX = over ? Math.max(0, vp - plus) : total;

    List<Slot> visible = new ArrayList<>();
    if (widths != null) {
      int x = 0;
      for (int i = 0; i < widths.length; i++) {
        int w = Math.max(0, widths[i]);
        int left = Math.max(x, off);
        int right = Math.min(x + w, off + tabsW);
        if (right > left) visible.add(new Slot(i, left - off, right - left));
        x += w;
      }
    }
    return new Layout(over, tabsW, off, total, plusX, plus, visible);
  }

  private static int clamp(int v, int lo, int hi) {
    return v < lo ? lo : (v > hi ? hi : v);
  }
}
