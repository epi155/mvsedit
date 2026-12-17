package mvsedit.install;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

class InstallLayoutTest {
  @Test
  void userLinuxLayout() {
    InstallLayout L = InstallLayout.user(Os.LINUX, null);
    assertTrue(L.installDir.toString().endsWith(".local/share/mvsedit"));
    assertTrue(L.binDir.toString().endsWith(".local/bin"));
    assertEquals("mvsedit", L.scriptPath.getFileName().toString());
    assertNotNull(L.desktopEntryPath);
  }

  @Test
  void overrideDir() {
    Path o = Paths.get("/tmp/inst");
    InstallLayout L = InstallLayout.user(Os.LINUX, o);
    assertEquals(o, L.installDir);
    assertTrue(L.appJarPath.toString().endsWith("mvsedit-clone-1.0.0-B3-SNAPSHOT.jar"));
  }

  @Test
  void windowsLayout() {
    InstallLayout L = InstallLayout.user(Os.WINDOWS, Paths.get("C:\\x\\mvsedit"));
    assertTrue(L.scriptPath.toString().endsWith("mvsedit.bat"));
    assertTrue(L.iconIcoPath.toString().endsWith("ispf-e-128.ico"));
    assertNotNull(L.startMenuShortcut);
    assertEquals(InstallLayout.SHORTCUT_NAME + ".lnk",
        L.startMenuShortcut.getFileName().toString());
    assertTrue(L.startMenuDir.toString().contains("Start Menu"));
  }

  @Test
  void nonWindowsLayoutsHaveNoStartMenuShortcut() {
    assertNull(InstallLayout.user(Os.LINUX, null).startMenuShortcut);
    assertNull(InstallLayout.user(Os.MAC, null).startMenuShortcut);
  }

  @Test
  void userMacLayout() {
    InstallLayout L = InstallLayout.user(Os.MAC, null);
    assertTrue(L.installDir.toString().endsWith("Library/Application Support/mvsedit"), L.installDir.toString());
    assertTrue(L.binDir.toString().endsWith(".local/bin"));
    assertTrue(L.appBundlePath.toString().endsWith("Applications/ISPF Edit.app"));
    assertNull(L.desktopEntryPath);
    assertEquals("mvsedit", L.scriptPath.getFileName().toString());
  }

  @Test
  void systemMacLayout() {
    InstallLayout L = InstallLayout.system(Os.MAC, null);
    assertEquals(Paths.get("/opt/mvsedit"), L.installDir);
    assertEquals(Paths.get("/usr/local/bin"), L.binDir);
    assertEquals(Paths.get("/Applications/ISPF Edit.app"), L.appBundlePath);
  }
}
