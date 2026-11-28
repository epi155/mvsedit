package mvsedit.view;

import mvsedit.io.Adapters;
import mvsedit.model.Buffer;
import mvsedit.model.HexMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * La griglia di una VIEW a record fissi: i byte di controllo diventano U+25A1
 * sulla riga dei caratteri, mentre le righe HEX mostrano i byte del file
 * (padding compreso) e restano in sola lettura.
 */
public class FixedPaintTest {
  @TempDir Path dir;

  private static final Charset IBM037 = Charset.forName("IBM037");

  private static EditPanel panel(Buffer b) {
    EditPanel p = new EditPanel(b);
    p.setSize(1200, 600);
    p.doLayout();
    p.setHexCharset(IBM037);
    return p;
  }

  private static BufferedImage render(EditPanel p) {
    BufferedImage img = new BufferedImage(900, 260, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    p.paint(g);
    g.dispose();
    return img;
  }

  /** Un record EBCDIC di 12 byte: "HELLO", 0x15, 0x00, poi spazi fino a 12. */
  private Path record() throws Exception {
    byte[] r = new byte[12];
    Arrays.fill(r, (byte) 0x40);
    System.arraycopy("HELLO".getBytes(IBM037), 0, r, 0, 5);
    r[5] = 0x15;
    r[6] = 0x00;
    Path p = dir.resolve("fixed.dat");
    Files.write(p, r);
    return p;
  }

  @Test public void theTextRowSubstitutesAndThePaddingIsVisible() throws Exception {
    Buffer b = Adapters.loadFixed(record(), IBM037, 12);
    EditPanel p = panel(b);
    try {
      String shown = p.displayText(0);
      assertEquals(12, shown.length());
      assertEquals("HELLO", shown.substring(0, 5));
      assertEquals(CtrlGlyphs.GLYPH, shown.charAt(5));
      assertEquals(CtrlGlyphs.GLYPH, shown.charAt(6));
      assertEquals("     ", shown.substring(7)); // padding del record corto
      // il modello resta quello decodificato dal file
      assertEquals("HELLO\n\u0000     ", b.text(0));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void hexRowsComeFromTheFileBytes() throws Exception {
    Buffer b = Adapters.loadFixed(record(), IBM037, 12);
    // il padding e i byte veri sono anche nel modello
    assertEquals("C8C5D3D3D6150040", HexView.hexString(b.rowBytes(0), 0, 8, b.spaceByte()));
    assertEquals("40404040", HexView.hexString(b.rowBytes(0), 8, 4, b.spaceByte()));
    // 0x15 non torna dal carattere (U+000A -> 0x15, ma 0x25 sarebbe perso):
    // la riga HEX usa i byte, quindi mostra esattamente 15
    assertEquals("15", HexView.hexString(b.rowBytes(0), 5, 1, b.spaceByte()));
    EditPanel p = panel(b);
    try {
      b.getProfile().hexMode = HexMode.VERT;
      // disegnare le due righe hex non deve sollevare eccezioni (griglia e
      // cursore leggono i byte del record)
      render(p);
      b.getProfile().hexMode = HexMode.DATA;
      render(p);
      assertEquals(12, b.rowBytes(0).length);
    } finally {
      p.stopBlink();
    }
  }

  @Test public void aFixedViewHasNoEditableHexRows() throws Exception {
    Buffer b = Adapters.loadFixed(record(), IBM037, 12);
    b.getProfile().hexMode = HexMode.VERT;
    b.getProfile().hexEdit = mvsedit.model.HexEdit.RW;
    EditPanel p = panel(b);
    try {
      // in VIEW il campo HEX RW non diventa modificabile
      assertFalse(p.isHexEditable(0));
      render(p);
    } finally {
      p.stopBlink();
    }
  }
}
