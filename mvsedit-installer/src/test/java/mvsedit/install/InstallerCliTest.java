package mvsedit.install;

import org.junit.jupiter.api.Test;

import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

class InstallerCliTest {
  @Test
  void parseDefaults() {
    Installer.Cli c = Installer.Cli.parse(new String[]{});
    assertNull(c.error);
    assertFalse(c.system);
    assertFalse(c.yes);
    assertFalse(c.uninstall);
  }

  @Test
  void parseFlags() {
    Installer.Cli c = Installer.Cli.parse(new String[]{"--dir", "/tmp/x", "--system", "--yes", "--assoc-txt", "--uninstall"});
    assertNull(c.error);
    assertEquals(Paths.get("/tmp/x"), c.dir);
    assertTrue(c.system);
    assertTrue(c.yes);
    assertTrue(c.assocTxt);
    assertTrue(c.uninstall);
  }

  @Test
  void unknownOptionError() {
    Installer.Cli c = Installer.Cli.parse(new String[]{"--foo"});
    assertNotNull(c.error);
  }

  @Test
  void dirMissingArg() {
    Installer.Cli c = Installer.Cli.parse(new String[]{"--dir"});
    assertNotNull(c.error);
  }
}
