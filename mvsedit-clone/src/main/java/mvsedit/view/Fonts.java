package mvsedit.view;

import java.awt.*;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Central readable-monospaced font choice (single control point). */
public final class Fonts {
  private Fonts() {}

  private static final String[] PREFERENCE = {
      "JetBrains Mono", "DejaVu Sans Mono", "Consolas", "Menlo", "Liberation Mono", "IBM Plex Mono", "Courier New"
  };

  /** Logical families (aliases of physical fonts, listed separately). */
  static final java.util.Set<String> LOGICAL = new java.util.HashSet<>(Arrays.asList(
      "Dialog", "DialogInput", "Monospaced", "SansSerif", "Serif"));

  private static volatile java.util.List<String> monoCache = null;

  /** First installed monospaced family, else logical MONOSPACED. Headless-safe. */
  public static String pickMono() {
    try {
      Set<String> avail = new HashSet<>(Arrays.asList(
          GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
      for (String f : PREFERENCE) if (avail.contains(f)) return f;
    } catch (Exception ignored) { /* headless: fall through */ }
    return Font.MONOSPACED;
  }

  /** Installed monospaced candidates (fixed list filtered by availability). Headless-safe. */
  public static java.util.List<String> availableMonos() {
    java.util.List<String> out = new java.util.ArrayList<>();
    try {
      Set<String> avail = new HashSet<>(Arrays.asList(
          GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
      for (String f : PREFERENCE) if (avail.contains(f) && !out.contains(f)) out.add(f);
    } catch (Exception ignored) { /* headless */ }
    if (!out.contains(Font.MONOSPACED)) out.add(Font.MONOSPACED);
    return out;
  }

  /** Pure advance check: same strictly-positive width for every sampled char. */
  public static boolean isMonospaced(int[] advances) {
    if (advances == null || advances.length == 0) return false;
    int w = advances[0];
    if (w <= 0) return false;
    for (int a : advances) if (a != w) return false;
    return true;
  }

  /**
   * Every installed monospaced family (not a Swing-only limit: same system
   * enumeration as SWT/JFace, filtered by measured advance). Cached,
   * headless-safe with fallback to {@link #availableMonos()}.
   */
  public static java.util.List<String> allMonospaced() {
    java.util.List<String> hit = monoCache;
    if (hit != null) return hit;
    try {
      String[] fams = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
      java.awt.image.BufferedImage img =
          new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = img.createGraphics();
      char[] sample = {'i', 'W', 'M', '0', '.', ' ', 'l', 'I', 'm', '@'};
      java.util.List<String> out = new java.util.ArrayList<>();
      for (String f : fams) {
        if (LOGICAL.contains(f)) continue;
        Font font = new Font(f, Font.PLAIN, 14);
        if (font.canDisplayUpTo(new String(sample)) != -1) continue;
        java.awt.FontMetrics fm = g.getFontMetrics(font);
        int[] adv = new int[sample.length];
        for (int i = 0; i < sample.length; i++) adv[i] = fm.charWidth(sample[i]);
        if (isMonospaced(adv)) out.add(f);
      }
      g.dispose();
      java.util.Collections.sort(out);
      if (!out.isEmpty()) { monoCache = out; return out; }
    } catch (Exception ignored) { /* headless/sandbox */ }
    return availableMonos();
  }

  public static Font grid() { return grid(new FontSpec(pickMono(), FontSpec.DEFAULT_SIZE)); }
  public static Font tree() { return tree(new FontSpec(pickMono(), FontSpec.DEFAULT_SIZE)); }
  public static Font header() { return header(new FontSpec(pickMono(), FontSpec.DEFAULT_SIZE)); }
  public static Font headerBold() { return headerBold(new FontSpec(pickMono(), FontSpec.DEFAULT_SIZE)); }
  public static Font command() { return command(new FontSpec(pickMono(), FontSpec.DEFAULT_SIZE)); }
  public static Font status() { return status(new FontSpec(pickMono(), FontSpec.DEFAULT_SIZE)); }

  /** TREE/JTREE: the terminal family at the menu size (never below 10 px). */
  public static Font tree(FontSpec s) { return new Font(s.family(), Font.PLAIN, s.treeSize()); }
  public static Font grid(FontSpec s) { return new Font(s.family(), Font.PLAIN, s.gridSize()); }
  public static Font header(FontSpec s) { return new Font(s.family(), Font.PLAIN, s.headerSize()); }
  public static Font headerBold(FontSpec s) { return new Font(s.family(), Font.BOLD, s.headerSize()); }
  public static Font command(FontSpec s) { return new Font(s.family(), Font.PLAIN, s.commandSize()); }
  public static Font status(FontSpec s) { return new Font(s.family(), Font.PLAIN, s.statusSize()); }

  /**
   * Font dei pannelli di aiuto: la famiglia monospaziata del terminale alla
   * dimensione del font dei popup del look and feel. Non segue il font scelto
   * per la griglia (il pannello di aiuto non deve crescere con quello) ma
   * resta monospaziato, perche' i testi sono impaginati a colonne fisse.
   * Headless-safe.
   */
  public static Font help() {
    int size = 12;
    try {
      java.awt.Font base = javax.swing.UIManager.getFont("OptionPane.messageFont");
      if (base == null) base = javax.swing.UIManager.getFont("Label.font");
      if (base != null) size = base.getSize();
    } catch (Exception ignored) { /* headless: keep 12 */ }
    return new Font(pickMono(), Font.PLAIN, Math.max(9, size));
  }

  /**
   * Font di DEFAULT dell'interfaccia (famiglia e stile del look and feel
   * corrente) alla dimensione indicata. Serve ai componenti che NON fanno parte
   * del terminale 3270 (menu, popup): non devono usare il monospazio scelto per
   * la griglia, ma possono seguirne la dimensione. La chiave e' quella del
   * {@code UIManager} ({@code "Menu.font"}, {@code "Label.font"}, ...) con
   * ripiego su {@code Label.font} e poi sul Dialog di sistema.
   */
  public static Font ui(String key, int size) {
    java.awt.Font base = key == null ? null : javax.swing.UIManager.getFont(key);
    if (base == null) base = javax.swing.UIManager.getFont("Label.font");
    if (base == null) base = new Font(Font.DIALOG, Font.PLAIN, size);
    return base.deriveFont((float) Math.max(1, size));
  }
}
