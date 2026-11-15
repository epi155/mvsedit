package mvsedit.view;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.net.URL;
import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.SwingConstants;

/**
 * Le frecce dei bottoni <i>Add</i> e <i>Del</i> del popup <i>Select...</i> dei
 * charset (le stesse icone servono a Charset Hex e a Charset File, che usano lo
 * stesso dialogo).
 *
 * <p>Le due icone sono 24x24 con l'area trasparente attorno alla freccia: qui
 * vengono <b>ritagliate</b> sul disegno vero e scalate all'<b>altezza del testo
 * del bottone</b>, cosi' non lo fanno crescere e restano allineate alla
 * scritta. Il lato corto segue le proporzioni originali.</p>
 *
 * <p>Senza display (o senza la risorsa) il caricamento restituisce
 * {@code null} e il bottone resta col solo testo: nessuna eccezione.</p>
 */
public final class ButtonIcons {
  private ButtonIcons() {}

  /** Freccia verso sinistra: va <b>prima</b> del testo ({@code Del}). */
  public static final String LEFT = "/left-24.png";
  /** Freccia verso destra: va <b>dopo</b> il testo ({@code Add}). */
  public static final String RIGHT = "/right-24.png";

  /** Altezza dell'icona quando il font non si conosce. */
  public static final int DEFAULT = 16;
  /** Limiti dell'altezza: sotto e' illeggibile, sopra allarga il bottone. */
  public static final int MIN = 10;
  public static final int MAX = 24;
  /** Spazio fra icona e testo. */
  public static final int GAP = 6;

  /**
   * Altezza dell'icona per un bottone con questo font: quella del testo
   * (ascesa + discesa), quindi il bottone non cambia altezza.
   */
  public static int height(FontMetrics fm) {
    if (fm == null) return DEFAULT;
    return Math.max(MIN, Math.min(MAX, fm.getHeight()));
  }

  /**
   * Icona a <b>destra</b> del testo (la freccia di {@code Add}): il testo resta
   * dov'e' e la freccia lo segue.
   */
  public static void iconRight(JButton b, String resource) {
    apply(b, resource, SwingConstants.LEFT);
  }

  /**
   * Icona a <b>sinistra</b> del testo (la freccia di {@code Del}): la freccia
   * precede la scritta.
   */
  public static void iconLeft(JButton b, String resource) {
    apply(b, resource, SwingConstants.RIGHT);
  }

  private static void apply(JButton b, String resource, int textPosition) {
    if (b == null) return;
    Font f = b.getFont();
    ImageIcon icon = load(resource, height(f == null ? null : b.getFontMetrics(f)));
    if (icon == null) return; // niente icona: resta il solo testo
    b.setIcon(icon);
    b.setHorizontalTextPosition(textPosition); // dove sta il testo rispetto all'icona
    b.setIconTextGap(GAP);
  }

  /**
   * Carica l'icona, la ritaglia sul disegno (via l'area trasparente) e la scala
   * ad alta qualita' all'altezza chiesta.
   *
   * @return l'icona, o null se la risorsa non c'e' o non si legge
   */
  public static ImageIcon load(String resource, int height) {
    if (resource == null) return null;
    try {
      URL url = ButtonIcons.class.getResource(resource);
      if (url == null) return null;
      BufferedImage src = ImageIO.read(url);
      if (src == null) return null;
      Rectangle box = content(src);
      int h = Math.max(1, height);
      int w = Math.max(1, Math.round(box.width * (float) h / box.height));
      BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
          RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.drawImage(src, 0, 0, w, h, box.x, box.y, box.x + box.width, box.y + box.height, null);
      g.dispose();
      return new ImageIcon(out);
    } catch (Exception e) {
      return null; // risorsa illeggibile: il bottone resta senza icona
    }
  }

  /** Riquadro dei pixel non trasparenti (l'intera immagine se e' tutta vuota). */
  static Rectangle content(BufferedImage img) {
    int x0 = img.getWidth(), y0 = img.getHeight(), x1 = -1, y1 = -1;
    for (int y = 0; y < img.getHeight(); y++)
      for (int x = 0; x < img.getWidth(); x++)
        if ((img.getRGB(x, y) >>> 24) > 8) {
          if (x < x0) x0 = x;
          if (y < y0) y0 = y;
          if (x > x1) x1 = x;
          if (y > y1) y1 = y;
        }
    if (x1 < x0 || y1 < y0) return new Rectangle(0, 0, img.getWidth(), img.getHeight());
    return new Rectangle(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
  }
}
