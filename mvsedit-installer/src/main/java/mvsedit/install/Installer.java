package mvsedit.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import java.util.Scanner;

public class Installer {

  static final class Cli {
    boolean system;
    boolean yes;
    boolean assocTxt;
    boolean noAssociations;
    boolean noPath;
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
    }

    performInstall(os, layout, cli, System.out::println);
  }

  public static void performInstall(Os os, InstallLayout layout, Cli cli, java.util.function.Consumer<String> log) throws Exception {
    Files.createDirectories(layout.installDir);
    PayloadExtractor.extract("/payload/mvsedit-clone-1.0.0-B1-SNAPSHOT.jar", layout.appJarPath);
    PayloadExtractor.extract("/payload/ispf-e-128.png", layout.iconPngPath);
    if (os.isWindows()) {
      IcoWriter.write(layout.iconPngPath, layout.iconIcoPath);
    }
    ScriptWriter.write(os, layout.scriptPath, layout.appJarPath);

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

    // install.properties
    Properties p = new Properties();
    p.setProperty("installDir", layout.installDir.toString());
    p.setProperty("os", os.name());
    p.setProperty("system", String.valueOf(layout.system));
    p.setProperty("assocTxt", String.valueOf(cli.assocTxt));
    p.setProperty("noAssociations", String.valueOf(cli.noAssociations));
    Files.writeString(layout.installPropertiesPath, "");
    try (var out = Files.newOutputStream(layout.installPropertiesPath)) {
      p.store(out, "mvsedit install");
    }

    log.accept("Installed mvsedit to " + layout.installDir);
    log.accept("Executable: " + layout.scriptPath);
    if (!cli.noPath) {
      log.accept("PATH updated to include " + layout.binDir + " (new shells only).");
    }
    if (os.isWindows()) {
      log.accept("You may need to restart Explorer / reopen cmd to see changes.");
    }
  }

  private static String usage() {
    return "usage: java -jar install-mvsedit.jar [--dir PATH] [--system] [--yes]\n"
        + "       [--assoc-txt] [--no-associations] [--no-path] [--uninstall]\n"
        + "       [--gui] [--console]";
  }
}
