package mvsedit.install;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The macOS PATH block is written to ~/.zprofile and removed again. */
class MacPathUpdaterTest {
  @Test
  void addAndRemoveThePathBlock(@TempDir Path tmp) throws Exception {
    String oldHome = System.getProperty("user.home");
    System.setProperty("user.home", tmp.toString());
    try {
      Path dir = tmp.resolve(".local/bin");
      MacPathUpdater u = new MacPathUpdater();
      u.add(dir);
      Path profile = tmp.resolve(".zprofile");
      assertTrue(Files.exists(profile));
      String c = Files.readString(profile);
      assertTrue(c.contains("# mvsedit-bin"));
      assertTrue(c.contains(dir.toString()));
      u.add(dir); // idempotent
      assertEquals(c, Files.readString(profile));
      u.remove(dir);
      assertFalse(Files.readString(profile).contains("# mvsedit-bin"));
    } finally {
      System.setProperty("user.home", oldHome);
    }
  }
}
