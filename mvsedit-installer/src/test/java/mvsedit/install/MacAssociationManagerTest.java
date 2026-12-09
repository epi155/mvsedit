package mvsedit.install;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The macOS application bundle written by the installer. */
class MacAssociationManagerTest {
  @Test
  void registerWritesTheBundleAndUnregisterRemovesIt(@TempDir Path tmp) throws Exception {
    String oldHome = System.getProperty("user.home");
    System.setProperty("user.home", tmp.toString());
    try {
      Path installDir = tmp.resolve("install");
      Files.createDirectories(installDir);
      Files.writeString(installDir.resolve("app.jar"), "x");
      BufferedImage img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = img.createGraphics();
      g.setColor(Color.RED);
      g.fillRect(0, 0, 128, 128);
      g.dispose();
      ImageIO.write(img, "png", installDir.resolve("ispf-e-128.png").toFile());

      InstallLayout L = InstallLayout.user(Os.MAC, installDir);
      MacAssociationManager m = new MacAssociationManager(false);
      m.register(L, true);

      Path app = tmp.resolve("Applications/ISPF Edit.app");
      assertTrue(Files.exists(app.resolve("Contents/Info.plist")));
      assertTrue(Files.exists(app.resolve("Contents/MacOS/mvsedit")));
      assertTrue(app.resolve("Contents/MacOS/mvsedit").toFile().canExecute());
      assertTrue(Files.exists(app.resolve("Contents/Resources/mvsedit.icns")));
      assertTrue(Files.readString(app.resolve("Contents/Info.plist")).contains("ISPF Edit"));

      m.unregister(L);
      assertFalse(Files.exists(app));
    } finally {
      System.setProperty("user.home", oldHome);
    }
  }

  @Test
  void unregisterKeepsUserFilesInsideTheBundle(@TempDir Path tmp) throws Exception {
    String oldHome = System.getProperty("user.home");
    System.setProperty("user.home", tmp.toString());
    try {
      Path installDir = tmp.resolve("install");
      Files.createDirectories(installDir);
      Files.writeString(installDir.resolve("app.jar"), "x");
      BufferedImage img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = img.createGraphics();
      g.setColor(Color.RED);
      g.fillRect(0, 0, 128, 128);
      g.dispose();
      ImageIO.write(img, "png", installDir.resolve("ispf-e-128.png").toFile());

      InstallLayout L = InstallLayout.user(Os.MAC, installDir);
      MacAssociationManager m = new MacAssociationManager(false);
      m.register(L, false);

      Path app = tmp.resolve("Applications/ISPF Edit.app");
      Path notes = app.resolve("Contents/Resources/notes.txt");
      Files.writeString(notes, "user data");

      m.unregister(L);

      assertTrue(Files.exists(notes), "user file must survive");
      assertTrue(Files.exists(app));
      assertFalse(Files.exists(app.resolve("Contents/Info.plist")));
      assertFalse(Files.exists(app.resolve("Contents/MacOS/mvsedit")));
      assertFalse(Files.exists(app.resolve("Contents/Resources/mvsedit.icns")));
    } finally {
      System.setProperty("user.home", oldHome);
    }
  }
}
