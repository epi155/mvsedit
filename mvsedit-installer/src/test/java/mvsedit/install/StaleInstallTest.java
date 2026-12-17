package mvsedit.install;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Pulizia dei jar delle versioni precedenti nella cartella di installazione. */
class StaleInstallTest {
  private static final String CURRENT = InstallLayout.APP_JAR_NAME;

  @Test
  void findsTheOlderEditorJarsButNotTheCurrentOne(@TempDir Path dir) throws Exception {
    Files.writeString(dir.resolve("mvsedit-clone-1.0.0-B1-SNAPSHOT.jar"), "old");
    Files.writeString(dir.resolve("mvsedit-clone-1.0.0-B1.jar"), "old");
    Files.writeString(dir.resolve(CURRENT), "current");
    List<Path> stale = StaleInstall.staleJars(dir, CURRENT);
    assertEquals(List.of("mvsedit-clone-1.0.0-B1-SNAPSHOT.jar", "mvsedit-clone-1.0.0-B1.jar"),
        stale.stream().map(p -> p.getFileName().toString())
            .collect(java.util.stream.Collectors.toList()));
  }

  @Test
  void ignoresOtherFilesAndDirectories(@TempDir Path dir) throws Exception {
    Files.writeString(dir.resolve("install.properties"), "x");
    Files.writeString(dir.resolve("ispf-e-128.png"), "x");
    Files.writeString(dir.resolve("mvsedit-clone-backup.txt"), "x");
    Files.createDirectory(dir.resolve("mvsedit-clone-old.jar")); // directory, non file
    assertTrue(StaleInstall.staleJars(dir, CURRENT).isEmpty());
  }

  @Test
  void missingDirectoryOrNameIsEmpty(@TempDir Path dir) {
    assertTrue(StaleInstall.staleJars(dir.resolve("nope"), CURRENT).isEmpty());
    assertTrue(StaleInstall.staleJars(null, CURRENT).isEmpty());
    assertTrue(StaleInstall.staleJars(dir, null).isEmpty());
  }

  @Test
  void nameFilter() {
    assertTrue(StaleInstall.isEditorJar("mvsedit-clone-1.0.0-B1.jar"));
    assertFalse(StaleInstall.isEditorJar("mvsedit-clone-.jar"));
    assertFalse(StaleInstall.isEditorJar("install-mvsedit-1.0.0-B3-SNAPSHOT.jar"));
    assertFalse(StaleInstall.isEditorJar("mvsedit-clone-1.0.0-B1.zip"));
    assertFalse(StaleInstall.isEditorJar(null));
  }
}
