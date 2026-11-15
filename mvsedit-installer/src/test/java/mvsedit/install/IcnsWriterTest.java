package mvsedit.install;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class IcnsWriterTest {
  @Test
  void writesAnIcnsWithAPngChunk(@TempDir Path tmp) throws Exception {
    BufferedImage img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = img.createGraphics();
    g.setColor(Color.BLUE);
    g.fillRect(0, 0, 128, 128);
    g.dispose();
    Path png = tmp.resolve("icon.png");
    ImageIO.write(img, "png", png.toFile());

    Path icns = tmp.resolve("icon.icns");
    IcnsWriter.write(png, icns);
    byte[] d = Files.readAllBytes(icns);
    assertEquals('i', d[0]);
    assertEquals('c', d[1]);
    assertEquals('n', d[2]);
    assertEquals('s', d[3]);
    assertEquals(d.length, beInt(d, 4)); // total length in the header
    assertEquals("ic07", new String(d, 8, 4)); // 128 px chunk
    assertEquals(d.length - 8, beInt(d, 12));
    assertEquals((byte) 0x89, d[16]); // the PNG payload starts here
  }

  private static int beInt(byte[] d, int off) {
    return ((d[off] & 0xFF) << 24) | ((d[off + 1] & 0xFF) << 16)
        | ((d[off + 2] & 0xFF) << 8) | (d[off + 3] & 0xFF);
  }
}
