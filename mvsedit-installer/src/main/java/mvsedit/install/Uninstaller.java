package mvsedit.install;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Disinstalla l'editor.
 *
 * <p>La cartella di installazione non viene cancellata in blocco: si rimuovono
 * solo i file che l'installazione ha creato (jar dell'editor e delle versioni
 * precedenti, icone, lanciatore, {@code install.properties}). Un file lasciato
 * dall'utente nella cartella sopravvive, e la cartella (o la sua
 * sottocartella {@code bin} su Windows) viene eliminata solo quando resta
 * vuota. Una cartella condivisa come {@code ~/.local/bin} non viene mai
 * rimossa.
 */
public final class Uninstaller {
  private final InstallLayout layout;

  public Uninstaller(InstallLayout layout) {
    this.layout = layout;
  }

  public void run(boolean yes, java.util.function.Consumer<String> log) throws Exception {
    if (log == null) log = System.out::println;
    if (!yes) {
      System.out.print("Uninstall from " + layout.installDir + " ? [y/N] ");
      String line = new java.util.Scanner(System.in).nextLine().trim().toLowerCase();
      if (!line.equals("y") && !line.equals("yes")) {
        log.accept("Cancelled.");
        return;
      }
    }
    // associations
    AssociationManager mgr = layout.os.isWindows() ? new WindowsAssociationManager(layout.system)
        : layout.os.isMac() ? new MacAssociationManager(layout.system)
        : new LinuxAssociationManager(layout.system);
    try { mgr.unregister(layout); } catch (Exception e) {
      log.accept("Warning: file associations not removed: " + e.getMessage());
    }
    // path
    PathUpdater updater = layout.os.isWindows() ? new WindowsPathUpdater()
        : layout.os.isMac() ? new MacPathUpdater() : new LinuxPathUpdater();
    try { updater.remove(layout.binDir); } catch (Exception e) {
      log.accept("Warning: PATH not cleaned up: " + e.getMessage());
    }

    // remove only the files this installation owns
    removeInstalledFiles(log);
    // remove the Start menu shortcut (Windows)
    if (layout.startMenuShortcut != null) {
      try { Files.deleteIfExists(layout.startMenuShortcut); } catch (Exception e) {
        log.accept("Warning: Start menu shortcut not removed: " + e.getMessage());
      }
    }
    removeDirectoriesIfEmpty(log);
    log.accept("Uninstalled from " + layout.installDir);
  }

  /** I file creati dall'installer, piu' i jar delle versioni precedenti. */
  void removeInstalledFiles(java.util.function.Consumer<String> log) {
    List<Path> owned = new ArrayList<>();
    owned.add(layout.appJarPath);
    owned.add(layout.iconPngPath);
    owned.add(layout.iconIcoPath);
    owned.add(layout.installPropertiesPath);
    owned.add(layout.scriptPath);
    String current = layout.appJarPath.getFileName().toString();
    owned.addAll(StaleInstall.staleJars(layout.installDir, current));
    for (Path f : owned) {
      try {
        Files.deleteIfExists(f);
      } catch (IOException | RuntimeException e) {
        log.accept("Warning: cannot remove " + f + ": " + e.getMessage());
      }
    }
  }

  /**
   * Elimina {@code bin} e la cartella di installazione solo quando sono vuote;
   * {@code bin} solo se sta dentro la cartella di installazione (su Windows),
   * mai una cartella condivisa come {@code ~/.local/bin}.
   */
  void removeDirectoriesIfEmpty(java.util.function.Consumer<String> log) {
    Path bin = layout.binDir;
    if (bin != null && inside(layout.installDir, bin) && Files.isDirectory(bin)) {
      try {
        if (isEmptyDir(bin)) Files.deleteIfExists(bin);
      } catch (IOException | RuntimeException e) {
        log.accept("Warning: cannot remove " + bin + ": " + e.getMessage());
      }
    }
    Path root = layout.installDir;
    if (root == null || !Files.isDirectory(root)) return;
    try {
      if (isEmptyDir(root)) {
        Files.delete(root);
      } else {
        log.accept("Note: " + root
            + " still contains files not installed by mvsedit; left in place.");
      }
    } catch (IOException | RuntimeException e) {
      log.accept("Warning: cannot remove " + root + ": " + e.getMessage());
    }
  }

  /** True quando {@code child} e' {@code root} stesso o sta sotto di esso. */
  static boolean inside(Path root, Path child) {
    if (root == null || child == null) return false;
    Path r = root.toAbsolutePath().normalize();
    Path c = child.toAbsolutePath().normalize();
    return c.startsWith(r);
  }

  static boolean isEmptyDir(Path dir) throws IOException {
    try (DirectoryStream<Path> s = Files.newDirectoryStream(dir)) {
      return !s.iterator().hasNext();
    }
  }

  public static InstallLayout resolveLayout(Os os, Path override) {
    Path installDir = override;
    if (installDir == null) {
      // try default user install dir
      installDir = InstallLayout.user(os, null).installDir;
    }
    // read install.properties if present
    Path props = installDir.resolve("install.properties");
    if (Files.exists(props)) {
      try {
        Properties p = new Properties();
        p.load(Files.newInputStream(props));
        String d = p.getProperty("installDir");
        if (d != null && !d.isEmpty()) installDir = Paths.get(d);
        String sys = p.getProperty("system");
        boolean system = "true".equalsIgnoreCase(sys);
        return system ? InstallLayout.system(os, installDir) : InstallLayout.user(os, installDir);
      } catch (IOException ignored) {}
    }
    return InstallLayout.user(os, installDir);
  }
}
