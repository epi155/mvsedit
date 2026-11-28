package mvsedit.install;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IcoWriterTest {
  @Test
  void generatesIcoFromPng(@TempDir Path tmp) throws Exception {
    BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = img.createGraphics();
    g.setColor(Color.RED);
    g.fillRect(0, 0, 32, 32);
    g.dispose();
    Path png = tmp.resolve("icon.png");
    ImageIO.write(img, "png", png.toFile());

    Path ico = tmp.resolve("icon.ico");
    IcoWriter.write(png, ico);
    assertTrue(Files.exists(ico));
    byte[] data = Files.readAllBytes(ico);
    // ICO header: reserved 0, type 1
    assertEquals(0, data[0]);
    assertEquals(0, data[1]);
    assertEquals(1, data[2]);
    assertEquals(0, data[3]);
    assertTrue(data.length > 6 + 16);
  }
}
