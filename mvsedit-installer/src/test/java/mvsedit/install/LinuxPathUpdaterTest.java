package mvsedit.install;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The Linux PATH block is quoted and written through a symlinked profile. */
class LinuxPathUpdaterTest {
  @Test
  void aSymlinkedProfileStaysASymlinkAndGetsTheQuotedBlock(@TempDir Path tmp)
      throws Exception {
    String oldHome = System.getProperty("user.home");
    System.setProperty("user.home", tmp.toString());
    try {
      Path real = tmp.resolve("real-profile");
      Files.writeString(real, "export EDITOR=vi\n");
      Path profile = tmp.resolve(".profile");
      Files.createSymbolicLink(profile, real.getFileName());

      Path dir = tmp.resolve("My $Apps/bin");
      LinuxPathUpdater u = new LinuxPathUpdater();
      u.add(dir);

      assertTrue(Files.isSymbolicLink(profile), "the symlink must survive");
      String c = Files.readString(real);
      assertTrue(c.startsWith("export EDITOR=vi\n"), c);
      assertTrue(c.contains("mvsedit_bin='" + dir + "'"), c);
      assertEquals(c, Files.readString(profile));

      u.remove(dir);
      String after = Files.readString(real);
      assertFalse(after.contains("# mvsedit-bin"), after);
      assertTrue(after.startsWith("export EDITOR=vi\n"), after);
    } finally {
      System.setProperty("user.home", oldHome);
    }
  }

  @Test
  void anApostropheInTheDirectoryIsQuoted(@TempDir Path tmp) throws Exception {
    String oldHome = System.getProperty("user.home");
    System.setProperty("user.home", tmp.toString());
    try {
      Path dir = tmp.resolve("it's here/bin");
      new LinuxPathUpdater().add(dir);
      String c = Files.readString(tmp.resolve(".profile"));
      assertTrue(c.contains("mvsedit_bin='" + dir.toString().replace("'", "'\\''") + "'"), c);
      assertTrue(c.contains("# mvsedit-bin end"), c);
    } finally {
      System.setProperty("user.home", oldHome);
    }
  }
}
