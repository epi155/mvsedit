package mvsedit.install;

import java.nio.file.Path;
import java.nio.file.Paths;

public final class InstallLayout {
  /** Nome del jar dell'editor installato (versione corrente). */
  public static final String APP_JAR_NAME = "mvsedit-clone-1.0.0-B3-SNAPSHOT.jar";

  /** Nome della voce nel menu Start di Windows (coerente con Linux e macOS). */
  public static final String SHORTCUT_NAME = "ISPF Edit";

  public final Os os;
  public final boolean system;
  public final Path installDir;
  public final Path binDir;
  public final Path appJarPath;
  public final Path iconPngPath;
  public final Path iconIcoPath;
  public final Path scriptPath;
  public final Path installPropertiesPath;

  // Linux association paths (null on Windows and macOS)
  public final Path desktopEntryPath;
  public final Path mimePackagePath;
  public final Path iconTargetPath;
  public final Path mimeappsPath;
  public final Path userAppsDir;
  public final Path userMimeDir;
  public final Path userIconsDir;

  // macOS application bundle (null elsewhere)
  public final Path appBundlePath;

  // Windows Start menu (null elsewhere)
  public final Path startMenuDir;
  public final Path startMenuShortcut;

  private InstallLayout(Os os, boolean system, Path installDir, Path binDir,
      Path desktopEntryPath, Path mimePackagePath, Path iconTargetPath, Path mimeappsPath,
      Path userAppsDir, Path userMimeDir, Path userIconsDir, Path appBundlePath,
      Path startMenuDir, Path startMenuShortcut) {
    this.os = os;
    this.system = system;
    this.installDir = installDir;
    this.binDir = binDir;
    this.appJarPath = installDir.resolve(APP_JAR_NAME);
    this.iconPngPath = installDir.resolve("ispf-e-128.png");
    this.iconIcoPath = installDir.resolve("ispf-e-128.ico");
    this.scriptPath = binDir.resolve(os.isWindows() ? "mvsedit.bat" : "mvsedit");
    this.installPropertiesPath = installDir.resolve("install.properties");
    this.desktopEntryPath = desktopEntryPath;
    this.mimePackagePath = mimePackagePath;
    this.iconTargetPath = iconTargetPath;
    this.mimeappsPath = mimeappsPath;
    this.userAppsDir = userAppsDir;
    this.userMimeDir = userMimeDir;
    this.userIconsDir = userIconsDir;
    this.appBundlePath = appBundlePath;
    this.startMenuDir = startMenuDir;
    this.startMenuShortcut = startMenuShortcut;
  }

  public static InstallLayout user(Os os, Path override) {
    return create(os, false, override);
  }

  public static InstallLayout system(Os os, Path override) {
    return create(os, true, override);
  }

  private static InstallLayout create(Os os, boolean system, Path override) {
    Path installDir;
    Path binDir;
    Path home = Paths.get(System.getProperty("user.home"));
    Path desktopEntryPath = null, mimePackagePath = null, iconTargetPath = null,
        mimeappsPath = null, userAppsDir = null, userMimeDir = null, userIconsDir = null;
    Path appBundlePath = null;
    Path startMenuDir = null, startMenuShortcut = null;

    if (os.isWindows()) {
      String baseEnv = system ? System.getenv("ProgramFiles") : System.getenv("LOCALAPPDATA");
      if (baseEnv == null || baseEnv.isEmpty()) {
        baseEnv = system ? "C:\\Program Files" : home.toString() + "\\AppData\\Local";
      }
      Path base = Paths.get(baseEnv);
      installDir = (override != null) ? override : base.resolve("mvsedit");
      binDir = installDir.resolve("bin");

      String menuEnv = system ? System.getenv("ProgramData") : System.getenv("APPDATA");
      if (menuEnv == null || menuEnv.isEmpty()) {
        menuEnv = system ? "C:\\ProgramData"
            : home.toString() + "\\AppData\\Roaming";
      }
      startMenuDir = Paths.get(menuEnv, "Microsoft", "Windows", "Start Menu", "Programs");
      startMenuShortcut = startMenuDir.resolve(SHORTCUT_NAME + ".lnk");
    } else if (os.isMac()) {
      if (system) {
        installDir = (override != null) ? override : Paths.get("/opt/mvsedit");
        binDir = Paths.get("/usr/local/bin");
        appBundlePath = Paths.get("/Applications/ISPF Edit.app");
      } else {
        Path base = home.resolve("Library/Application Support");
        installDir = (override != null) ? override : base.resolve("mvsedit");
        binDir = home.resolve(".local/bin");
        appBundlePath = home.resolve("Applications/ISPF Edit.app");
      }
    } else {
      if (system) {
        installDir = (override != null) ? override : Paths.get("/opt/mvsedit");
        binDir = Paths.get("/usr/local/bin");
      } else {
        Path base = home.resolve(".local/share");
        installDir = (override != null) ? override : base.resolve("mvsedit");
        binDir = home.resolve(".local/bin");
      }
      if (os.isLinux()) {
        if (system) {
          userAppsDir = Paths.get("/usr/share/applications");
          userMimeDir = Paths.get("/usr/share/mime");
          userIconsDir = Paths.get("/usr/share/icons/hicolor");
        } else {
          Path share = home.resolve(".local/share");
          userAppsDir = share.resolve("applications");
          userMimeDir = share.resolve("mime");
          userIconsDir = share.resolve("icons/hicolor");
        }
        desktopEntryPath = userAppsDir.resolve("mvsedit.desktop");
        mimePackagePath = userMimeDir.resolve("packages/mvsedit.xml");
        iconTargetPath = userIconsDir.resolve("128x128/apps/ispf-e-128.png");
        mimeappsPath = userAppsDir.resolve("mimeapps.list");
      }
    }
    return new InstallLayout(os, system, installDir, binDir,
        desktopEntryPath, mimePackagePath, iconTargetPath, mimeappsPath,
        userAppsDir, userMimeDir, userIconsDir, appBundlePath,
        startMenuDir, startMenuShortcut);
  }
}
