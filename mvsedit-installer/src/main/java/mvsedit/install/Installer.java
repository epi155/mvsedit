package mvsedit.install;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.Scanner;

public class Installer {

  static final class Cli {
    boolean system;
    boolean yes;
    boolean assocTxt;
    boolean noAssociations;
    boolean noPath;
    boolean noShortcuts;
    boolean uninstall;
    boolean gui;
    boolean console;
    Path dir;
    String error;

    static Cli parse(String[] args) {
      Cli c = new Cli();
      if (args == null) return c;
      for (int i = 0; i < args.length; i++) {
        String a = args[i];
        switch (a) {
          case "--system": c.system = true; break;
          case "--yes":
          case "-y": c.yes = true; break;
          case "--assoc-txt": c.assocTxt = true; break;
          case "--no-associations": c.noAssociations = true; break;
          case "--no-path": c.noPath = true; break;
          case "--no-shortcuts": c.noShortcuts = true; break;
          case "--uninstall": c.uninstall = true; break;
          case "--gui": c.gui = true; break;
          case "--console": c.console = true; break;
          case "--dir":
            if (i + 1 >= args.length) { c.error = "--dir needs a path"; return c; }
            c.dir = Paths.get(args[++i]);
            break;
          default:
            c.error = "unknown option: " + a;
            return c;
        }
      }
      return c;
    }
  }

  public static void main(String[] args) {
    try {
      run(args);
    } catch (Exception e) {
      System.err.println("ERROR: " + (e.getMessage() == null ? e : e.getMessage()));
      System.exit(1);
    }
  }

  public static void run(String[] args) throws Exception {
    Cli cli = Cli.parse(args);
    if (cli.error != null) {
      System.err.println(cli.error);
      System.err.println(usage());
      System.exit(2);
      return;
    }
    Os os = Os.detect();
    if (os != Os.LINUX && os != Os.WINDOWS && os != Os.MAC) {
      System.out.println("Unsupported OS: " + os + " (only Linux, macOS and Windows are supported).");
      return;
    }

    boolean headless = java.awt.GraphicsEnvironment.isHeadless();
    boolean useGui = (cli.gui || !headless) && !cli.console;
    if (useGui) {
      InstallerGui.show(cli, os);
      return;
    }

    if (cli.uninstall) {
      InstallLayout layout = Uninstaller.resolveLayout(os, cli.dir);
      new Uninstaller(layout).run(cli.yes, System.out::println);
      return;
    }

    // confirm install dir
    InstallLayout layout = cli.system
        ? InstallLayout.system(os, cli.dir)
        : InstallLayout.user(os, cli.dir);

    if (!cli.yes) {
      System.out.println("MVSEDIT installer");
      System.out.println("OS: " + os);
      System.out.print("Install directory [" + layout.installDir + "]: ");
      Scanner sc = new Scanner(System.in);
      String line = sc.nextLine().trim();
      if (!line.isEmpty()) {
        layout = cli.system
            ? InstallLayout.system(os, Paths.get(line))
            : InstallLayout.user(os, Paths.get(line));
      }
      System.out.print("Associate " + Associations.promptList() + " files? [Y/n] ");
      String a = sc.nextLine().trim().toLowerCase();
      boolean assocCbl = a.isEmpty() || a.equals("y") || a.equals("yes");
      if (!assocCbl) cli.noAssociations = true;
      if (!cli.noAssociations) {
        System.out.print("Associate .txt files too? [y/N] ");
        String t = sc.nextLine().trim().toLowerCase();
        cli.assocTxt = t.equals("y") || t.equals("yes");
      }
      if (os.isWindows()) {
        System.out.print("Create a Start menu shortcut? [Y/n] ");
        String s = sc.nextLine().trim().toLowerCase();
        cli.noShortcuts = !(s.isEmpty() || s.equals("y") || s.equals("yes"));
      }
    }

    performInstall(os, layout, cli, System.out::println);
  }

  public static void performInstall(Os os, InstallLayout layout, Cli cli, java.util.function.Consumer<String> log) throws Exception {
    Files.createDirectories(layout.installDir);
    // prima la nuova versione, poi la pulizia: se l'estrazione fallisce le
    // vecchie restano al loro posto e il lanciatore non punta nel vuoto
    PayloadExtractor.extract("/payload/" + InstallLayout.APP_JAR_NAME, layout.appJarPath);
    removeStaleVersions(layout, log);
    PayloadExtractor.extract("/payload/ispf-e-128.png", layout.iconPngPath);
    if (os.isWindows()) {
      IcoWriter.write(layout.iconPngPath, layout.iconIcoPath);
    }
    ScriptWriter.write(os, layout.scriptPath, layout.appJarPath);

    if (os.isWindows() && !cli.noShortcuts) {
      try {
        StartMenuShortcut.create(layout);
        log.accept("Start menu shortcut: " + layout.startMenuShortcut);
      } catch (Exception e) {
        log.accept("Warning: cannot create the Start menu shortcut: " + e.getMessage());
      }
    }

    if (os.isLinux()) {
      if (layout.iconTargetPath != null) {
        Files.createDirectories(layout.iconTargetPath.getParent());
        Files.copy(layout.iconPngPath, layout.iconTargetPath,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      }
    }

    if (!cli.noPath) {
      PathUpdater updater = os.isWindows() ? new WindowsPathUpdater()
          : os.isMac() ? new MacPathUpdater() : new LinuxPathUpdater();
      updater.add(layout.binDir);
    }

    if (!cli.noAssociations) {
      AssociationManager mgr = os.isWindows() ? new WindowsAssociationManager(layout.system)
          : os.isMac() ? new MacAssociationManager(layout.system)
          : new LinuxAssociationManager(layout.system);
      mgr.register(layout, cli.assocTxt);
    }

    // install.properties: scritto su un temporaneo e spostato, cosi' un errore
    // non lascia un file di stato troncato (il disinstallatore non saprebbe
    // piu' dove e' l'installazione).
    Properties p = new Properties();
    p.setProperty("installDir", layout.installDir.toString());
    p.setProperty("os", os.name());
    p.setProperty("system", String.valueOf(layout.system));
    p.setProperty("assocTxt", String.valueOf(cli.assocTxt));
    p.setProperty("noAssociations", String.valueOf(cli.noAssociations));
    p.setProperty("shortcuts", String.valueOf(!cli.noShortcuts));
    writeProperties(layout.installPropertiesPath, p);

    log.accept("Installed mvsedit to " + layout.installDir);
    log.accept("Executable: " + layout.scriptPath);
    if (!cli.noPath) {
      log.accept("PATH updated to include " + layout.binDir + " (new shells only).");
    }
    if (os.isWindows()) {
      log.accept("You may need to restart Explorer / reopen cmd to see changes.");
    }
  }

  /**
   * Rimuove i jar delle versioni precedenti rimasti nella stessa cartella.
   * La cartella non e' versionata, quindi senza questa pulizia ogni aggiornamento
   * lascerebbe accanto al nuovo i vecchi {@code mvsedit-clone-*.jar}, che nessun
   * lanciatore usa piu'. Best effort: un jar in esecuzione (Windows) non e'
   * cancellabile, si avvisa e si prosegue.
   */
  static void removeStaleVersions(InstallLayout layout, java.util.function.Consumer<String> log) {
    if (log == null) log = System.out::println;
    String current = layout.appJarPath.getFileName().toString();
    for (Path old : StaleInstall.staleJars(layout.installDir, current)) {
      try {
        Files.deleteIfExists(old);
        log.accept("Removed previous version: " + old.getFileName());
      } catch (IOException e) {
        log.accept("Warning: cannot remove previous version " + old + ": " + e.getMessage());
      }
    }
  }

  /** Scrive le proprieta' su un temporaneo e lo sposta sul target. */
  static void writeProperties(Path target, Properties p) throws IOException {
    Path dir = target.toAbsolutePath().getParent();
    if (dir != null) Files.createDirectories(dir);
    Path tmp = dir == null
        ? Files.createTempFile("mvsedit-install-", ".tmp")
        : Files.createTempFile(dir, "mvsedit-install-", ".tmp");
    try {
      try (var out = Files.newOutputStream(tmp)) {
        p.store(out, "mvsedit install");
      }
      try {
        Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException | RuntimeException e) {
      try { Files.deleteIfExists(tmp); } catch (IOException ignored) { /* best effort */ }
      throw e;
    }
  }

  private static String usage() {
    return "usage: java -jar install-mvsedit.jar [--dir PATH] [--system] [--yes]\n"
        + "       [--assoc-txt] [--no-associations] [--no-path] [--no-shortcuts]\n"
        + "       [--uninstall] [--gui] [--console]";
  }
}
