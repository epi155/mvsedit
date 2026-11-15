package mvsedit.view;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.SwingConstants;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Le frecce di Add/Del: ritagliate sul disegno e scalate all'altezza del testo
 * del bottone. Headless: immagini e bottoni senza display.
 */
public class ButtonIconsTest {
  private static FontMetrics metrics(int size) {
    BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    return g.getFontMetrics(new Font(Font.DIALOG, Font.PLAIN, size));
  }

  @Test public void theIconsAreOnTheClasspath() {
    assertNotNull(ButtonIcons.class.getResource(ButtonIcons.LEFT), ButtonIcons.LEFT);
    assertNotNull(ButtonIcons.class.getResource(ButtonIcons.RIGHT), ButtonIcons.RIGHT);
  }

  @Test public void theHeightFollowsTheTextAndStaysWithinTheLimits() {
    int small = ButtonIcons.height(metrics(9));
    int normal = ButtonIcons.height(metrics(12));
    int big = ButtonIcons.height(metrics(40));
    assertTrue(small > 0);
    assertTrue(normal >= small, "un font piu' grande chiede un'icona piu' alta");
    assertEquals(ButtonIcons.MAX, big, "oltre il tetto l'icona non cresce piu'");
    assertEquals(ButtonIcons.DEFAULT, ButtonIcons.height(null));
    assertTrue(ButtonIcons.height(metrics(1)) >= ButtonIcons.MIN);
  }

  @Test public void theArrowIsCutOutOfTheTransparentCanvasAndKeepsItsShape() {
    ImageIcon left = ButtonIcons.load(ButtonIcons.LEFT, 16);
    ImageIcon right = ButtonIcons.load(ButtonIcons.RIGHT, 16);
    assertNotNull(left);
    assertNotNull(right);
    // altezza quella chiesta, larghezza dalle proporzioni della freccia (piu'
    // alta che larga), non piu' il quadrato 24x24 con i margini vuoti
    assertEquals(16, left.getIconHeight());
    assertEquals(16, right.getIconHeight());
    assertTrue(left.getIconWidth() > 0 && left.getIconWidth() < 16,
        "larghezza " + left.getIconWidth());
    assertTrue(right.getIconWidth() > 0 && right.getIconWidth() < 16,
        "larghezza " + right.getIconWidth());
    // si disegna senza errori e conserva le misure
    BufferedImage drawn = bitmap(left);
    assertEquals(left.getIconWidth(), drawn.getWidth());
    assertEquals(left.getIconHeight(), drawn.getHeight());
  }

  @Test public void aMissingOrBrokenResourceGivesNoIcon() {
    assertNull(ButtonIcons.load("/non-esiste.png", 16));
    assertNull(ButtonIcons.load(null, 16));
    assertNull(ButtonIcons.load("/help.txt", 16)); // non e' un'immagine
  }

  @Test public void theCropIgnoresTheTransparentBorder() {
    BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
    img.setRGB(3, 2, 0xFF000000);
    img.setRGB(5, 6, 0xFF000000);
    Rectangle box = ButtonIcons.content(img);
    assertEquals(3, box.x);
    assertEquals(2, box.y);
    assertEquals(3, box.width);
    assertEquals(5, box.height);
    // tutta trasparente: si tiene l'immagine intera, senza riquadri vuoti
    Rectangle all = ButtonIcons.content(new BufferedImage(4, 7, BufferedImage.TYPE_INT_ARGB));
    assertEquals(new Rectangle(0, 0, 4, 7), all);
  }

  @Test public void addHasTheArrowAfterTheTextAndDelBeforeIt() {
    JButton add = new JButton("Add");
    JButton del = new JButton("Del");
    ButtonIcons.iconRight(add, ButtonIcons.RIGHT);
    ButtonIcons.iconLeft(del, ButtonIcons.LEFT);
    assertNotNull(add.getIcon(), "Add senza icona");
    assertNotNull(del.getIcon(), "Del senza icona");
    // LEFT = il testo sta a sinistra dell'icona (freccia dopo "Add")
    assertEquals(SwingConstants.LEFT, add.getHorizontalTextPosition());
    // RIGHT = il testo sta a destra dell'icona (freccia prima di "Del")
    assertEquals(SwingConstants.RIGHT, del.getHorizontalTextPosition());
    assertEquals(ButtonIcons.GAP, add.getIconTextGap());
    assertEquals("Add", add.getText());
    assertEquals("Del", del.getText());
  }

  @Test public void aNullButtonIsIgnored() {
    ButtonIcons.iconRight(null, ButtonIcons.RIGHT); // non deve lanciare
    ButtonIcons.iconLeft(null, ButtonIcons.LEFT);
  }

  private static BufferedImage bitmap(ImageIcon icon) {
    BufferedImage out = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(),
        BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = out.createGraphics();
    icon.paintIcon(new javax.swing.JLabel(), g, 0, 0);
    g.dispose();
    return out;
  }
}
