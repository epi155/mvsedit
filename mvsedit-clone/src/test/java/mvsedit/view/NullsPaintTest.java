package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.HexMode;
import mvsedit.model.Line;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code NULLS ON} paints the formal padding without touching the file: the
 * text row, the hex rows and the cursor still come from the model.
 */
public class NullsPaintTest {
  private static EditPanel panel(Buffer b) {
    EditPanel p = new EditPanel(b);
    p.setSize(1200, 600);
    p.doLayout();
    return p;
  }

  private static Buffer buffer() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("HELLO  ")); // two real trailing spaces
    b.getLines().add(new Line(""));
    b.setLrecl(20);
    b.getProfile().rightBound = 20;
    return b;
  }

  private static BufferedImage render(EditPanel p) {
    BufferedImage img = new BufferedImage(600, 200, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    p.paint(g);
    g.dispose();
    return img;
  }

  @Test public void theFormalPaddingIsPaintOnly() {
    Buffer b = buffer();
    b.getProfile().nulls = true;
    EditPanel p = panel(b);
    try {
      assertNotNull(render(p));
      assertEquals("HELLO  ", b.text(0)); // the file never sees the bullets
      assertEquals("", b.text(1));
      assertFalse(b.isDirty());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void theHexRowsPaintWithNullsAndVert() {
    Buffer b = buffer();
    b.getProfile().nulls = true;
    b.getProfile().hexMode = HexMode.VERT;
    EditPanel p = panel(b);
    try {
      assertNotNull(render(p));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void theHexRowsPaintWithNullsAndData() {
    Buffer b = buffer();
    b.getProfile().nulls = true;
    b.getProfile().hexMode = HexMode.DATA;
    EditPanel p = panel(b);
    try {
      assertNotNull(render(p));
    } finally {
      p.stopBlink();
    }
  }
}
