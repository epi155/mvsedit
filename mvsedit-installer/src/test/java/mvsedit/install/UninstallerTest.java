package mvsedit.install;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * La disinstallazione rimuove solo i file che l'installazione ha creato: un
 * file dell'utente nella cartella di installazione sopravvive e la cartella
 * resta se non e' vuota.
 */
class UninstallerTest {

  /** Layout Windows: {@code bin} sta dentro la cartella, nessun path di home. */
  private static InstallLayout layout(Path dir) {
    return InstallLayout.user(Os.WINDOWS, dir);
  }

  @Test
  void onlyInstalledFilesAreRemoved(@TempDir Path tmp) throws Exception {
    InstallLayout l = layout(tmp);
    Files.createDirectories(l.binDir);
    Files.writeString(l.appJarPath, "jar");
    Files.writeString(l.iconPngPath, "png");
    Files.writeString(l.iconIcoPath, "ico");
    Files.writeString(l.installPropertiesPath, "installDir=x\n");
    Files.writeString(l.scriptPath, "bat");
    Path oldJar = l.installDir.resolve("mvsedit-clone-0.9.jar");
    Files.writeString(oldJar, "old");
    Path userFile = l.installDir.resolve("notes.txt");
    Files.writeString(userFile, "mine");

    List<String> log = new ArrayList<>();
    Uninstaller u = new Uninstaller(l);
    u.removeInstalledFiles(log::add);

    assertFalse(Files.exists(l.appJarPath));
    assertFalse(Files.exists(l.iconPngPath));
    assertFalse(Files.exists(l.iconIcoPath));
    assertFalse(Files.exists(l.installPropertiesPath));
    assertFalse(Files.exists(l.scriptPath));
    assertFalse(Files.exists(oldJar));
    assertTrue(Files.exists(userFile), "file dell'utente cancellato");
    assertTrue(log.isEmpty(), log.toString());
  }

  @Test
  void directoriesAreRemovedOnlyWhenEmpty(@TempDir Path tmp) throws Exception {
    InstallLayout l = layout(tmp);
    Files.createDirectories(l.binDir);
    Files.writeString(l.scriptPath, "bat");
    Path userFile = l.installDir.resolve("notes.txt");
    Files.writeString(userFile, "mine");

    List<String> log = new ArrayList<>();
    Uninstaller u = new Uninstaller(l);
    u.removeInstalledFiles(log::add);
    u.removeDirectoriesIfEmpty(log::add);

    assertFalse(Files.exists(l.binDir), "bin vuota dentro l'installazione va rimossa");
    assertTrue(Files.isDirectory(l.installDir), "cartella con un file utente va lasciata");
    assertTrue(Files.exists(userFile));
    assertEquals(1, log.size(), log.toString());
    assertTrue(log.get(0).contains("notes.txt") || log.get(0).contains("left in place"), log.toString());
  }

  @Test
  void anEmptyInstallDirectoryIsRemoved(@TempDir Path tmp) throws Exception {
    InstallLayout l = layout(tmp);
    Files.createDirectories(l.installDir);
    Files.writeString(l.appJarPath, "jar");
    List<String> log = new ArrayList<>();
    Uninstaller u = new Uninstaller(l);
    u.removeInstalledFiles(log::add);
    u.removeDirectoriesIfEmpty(log::add);
    assertFalse(Files.exists(l.installDir));
    assertTrue(log.isEmpty(), log.toString());
  }

  @Test
  void insideAcceptsTheDirectoryItselfOnlyBelowIt(@TempDir Path tmp) {
    assertTrue(Uninstaller.inside(tmp, tmp.resolve("bin")));
    assertTrue(Uninstaller.inside(tmp, tmp));
    assertFalse(Uninstaller.inside(tmp, tmp.resolveSibling("elsewhere")));
    assertFalse(Uninstaller.inside(tmp, Path.of("/usr/local/bin")));
  }
}
