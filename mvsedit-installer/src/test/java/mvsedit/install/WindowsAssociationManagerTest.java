package mvsedit.install;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Le chiavi di registro sono costruite da metodi puri: si verifica che le
 * estensioni "Apri con" restino in {@code FileExts} (per non oscurare
 * l'associazione di sistema) e che il ProgID non venga mai reso default.
 */
class WindowsAssociationManagerTest {
  @Test void classesRootFollowsTheInstallMode() {
    assertEquals("HKCU\\Software\\Classes", WindowsAssociationManager.classesRoot(false));
    assertEquals("HKLM\\Software\\Classes", WindowsAssociationManager.classesRoot(true));
    assertEquals("HKCU\\Software", WindowsAssociationManager.softwareRoot(false));
    assertEquals("HKLM\\Software", WindowsAssociationManager.softwareRoot(true));
  }

  @Test void openWithProgidsLiveInFileExtsNotInTheClassRoot() {
    String key = WindowsAssociationManager.openWithProgidsKey("xml");
    assertTrue(key.startsWith("HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\.xml"),
        key);
    assertTrue(key.endsWith("\\OpenWithProgids"), key);
    assertFalse(key.contains("Software\\Classes"), key);
  }

  @Test void theApplicationEntryIsTheBat() {
    assertEquals("HKCU\\Software\\Classes\\Applications\\mvsedit.bat",
        WindowsAssociationManager.applicationsKey(WindowsAssociationManager.classesRoot(false)));
  }

  @Test void openWithListKeyIsPerExtension() {
    assertTrue(WindowsAssociationManager.openWithListKey("csv").endsWith("\\.csv\\OpenWithList"));
  }
}
