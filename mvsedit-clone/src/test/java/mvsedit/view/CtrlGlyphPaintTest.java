package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * The paint path replaces a control character with U+25A1 on the screen only:
 * the file keeps the original character (SAVE, the clip buffers, the line
 * commands and the hex rows all read it), and the columns never move.
 */
public class CtrlGlyphPaintTest {
  private static EditPanel panel(Buffer b) {
    EditPanel p = new EditPanel(b);
    p.setSize(1200, 600);
    p.doLayout();
    return p;
  }

  private static Buffer line(int... codes) {
    StringBuilder sb = new StringBuilder();
    for (int c : codes) sb.append((char) c);
    Buffer b = new Buffer();
    b.getLines().add(new Line(sb.toString()));
    b.getLines().add(new Line("plain"));
    return b;
  }

  private static BufferedImage render(EditPanel p) {
    BufferedImage img = new BufferedImage(600, 160, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    p.paint(g);
    g.dispose();
    return img;
  }

  @Test public void thePaintedTextSubstitutesButTheFileDoesNot() {
    Buffer b = line(0x41, 0x01, 0x42, 0x85, 0x43, 0x7F, 0xAD, 0x44);
    EditPanel p = panel(b);
    try {
      String g = String.valueOf(CtrlGlyphs.GLYPH);
      assertEquals("A" + g + "B" + g + "C" + g + g + "D", p.displayText(0));
      assertEquals("A\u0001B\u0085C\u007F\u00ADD", b.text(0)); // model untouched
      assertEquals(b.text(0).length(), p.displayText(0).length()); // same columns
      assertEquals("plain", p.displayText(1));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void aControlCharacterLooksLikeTheSubstituteGlyph() {
    EditPanel ctrl = panel(line(0x41, 0x01, 0x42));
    EditPanel square = panel(line(0x41, 0x25A1, 0x42));
    try {
      // park the block cursor on the second row: it must not mask the test cell
      ctrl.setGridRow(1); square.setGridRow(1);
      BufferedImage a = render(ctrl), b = render(square);
      for (int y = 0; y < a.getHeight(); y++)
        for (int x = 0; x < a.getWidth(); x++)
          assertEquals(a.getRGB(x, y), b.getRGB(x, y), "pixel " + x + "," + y);
    } finally {
      ctrl.stopBlink();
      square.stopBlink();
    }
  }

  @Test public void theHexRowsKeepTheOriginalBytes() {
    Buffer b = line(0x41, 0x01, 0x42);
    b.getProfile().hexMode = mvsedit.model.HexMode.VERT;
    EditPanel p = panel(b);
    try {
      // painted in hex: the digits come from the file, not from the square
      assertEquals("410142", HexView.hexString(b.text(0), 0, 3, java.nio.charset.StandardCharsets.ISO_8859_1));
      assertEquals("0", HexView.nibbles(b.text(0), 1, 1, true,
          java.nio.charset.StandardCharsets.ISO_8859_1));
      assertNotNull(render(p)); // and the hex rows paint without surprises
    } finally {
      p.stopBlink();
    }
  }
}
