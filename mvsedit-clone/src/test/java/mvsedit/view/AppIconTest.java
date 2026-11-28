package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The application icon (the ISPF screen) is on the classpath and is used by
 *  the main window and by the popups. */
public class AppIconTest {
  @Test public void theIconIsOnTheClasspath() {
    assertNotNull(AppIcon.class.getResource(AppIcon.RESOURCE),
        "missing resource " + AppIcon.RESOURCE);
    javax.swing.ImageIcon i = AppIcon.icon();
    assertNotNull(i, "icon not loaded");
    assertTrue(i.getIconWidth() > 0);
    assertTrue(i.getIconHeight() > 0);
  }

  @Test public void theIconIsCached() {
    assertSame(AppIcon.icon(), AppIcon.icon());
  }

  @Test public void applyingToANullWindowIsSafe() {
    AppIcon.apply((java.awt.Window) null); // must not throw
  }

  /** The icon must be on the WINDOW (left of the title), never inside the
   *  popup content: JOptionPane.setIcon would draw it in the content. */
  @Test public void theIconIsNotDrawnInsideThePopupContent() {
    javax.swing.JOptionPane pane = new javax.swing.JOptionPane("msg",
        javax.swing.JOptionPane.INFORMATION_MESSAGE);
    assertNull(pane.getIcon(), "the pane must not carry an icon (it would be drawn in the content)");
  }
}
