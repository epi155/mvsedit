package mvsedit.view;

import javax.swing.*;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;

/**
 * Icone della barra tab: chiusura del tab e cella virtuale {@code +}. Sono
 * risorse PNG del jar, caricate e scalate all'altezza del testo come fa
 * {@link ButtonIcons} per i bottoni dei charset.
 *
 * <p>Senza display (o senza la risorsa) {@link #get(String, FontMetrics)}
 * restituisce {@code null} e la barra disegna solo il testo: nessuna
 * eccezione. Le icone scalate restano in cache per (risorsa, altezza), cosi'
 * il repaint non rilegge il PNG.
 */
public final class TabIcons {
  private TabIcons() {}

  /** Chiude il tab (a destra del nome). */
  public static final String CLOSE = "/em-close.png";
  /** Cella virtuale che apre un tab vuoto. */
  public static final String NEW_TAB = "/em-new.png";

  private static final Map<String, ImageIcon> CACHE = new HashMap<>();

  /**
   * L'icona alla risorsa indicata, alta come il testo (clamp
   * {@link ButtonIcons#MIN}..{@link ButtonIcons#MAX}), oppure {@code null}
   * quando la risorsa non c'e' o non si legge.
   */
  public static ImageIcon get(String resource, FontMetrics fm) {
    return get(resource, ButtonIcons.height(fm));
  }

  /**
   * Come {@link #get(String, FontMetrics)} ma con l'altezza gia' decisa dalla
   * barra: le icone vengono scalate per stare <b>dentro</b> il tab.
   */
  public static ImageIcon get(String resource, int height) {
    if (resource == null) return null;
    int h = Math.max(1, Math.min(ButtonIcons.MAX, height));
    String key = resource + '@' + h;
    if (CACHE.containsKey(key)) return CACHE.get(key);
    ImageIcon icon = ButtonIcons.load(resource, h);
    CACHE.put(key, icon);
    return icon;
  }
}
