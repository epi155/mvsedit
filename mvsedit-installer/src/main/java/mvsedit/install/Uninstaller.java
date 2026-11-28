package mvsedit.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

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

    // remove wrapper script
    try { Files.deleteIfExists(layout.scriptPath); } catch (Exception ignored) {}
    // remove the Start menu shortcut (Windows)
    if (layout.startMenuShortcut != null) {
      try { Files.deleteIfExists(layout.startMenuShortcut); } catch (Exception e) {
        log.accept("Warning: Start menu shortcut not removed: " + e.getMessage());
      }
    }
    // delete install dir
    deleteTree(layout.installDir);
    log.accept("Uninstalled from " + layout.installDir);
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

  private static void deleteTree(Path root) throws IOException {
    if (root == null || !Files.exists(root)) return;
    Files.walkFileTree(root, new java.nio.file.SimpleFileVisitor<Path>() {
      @Override
      public java.nio.file.FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs) throws IOException {
        Files.deleteIfExists(file);
        return java.nio.file.FileVisitResult.CONTINUE;
      }
      @Override
      public java.nio.file.FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
        Files.deleteIfExists(dir);
        return java.nio.file.FileVisitResult.CONTINUE;
      }
    });
  }
}
