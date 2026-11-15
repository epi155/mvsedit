package mvsedit.control;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * File &gt; Open...: spawns an independent editor process for the
 * chosen file. Separate JVM means no window hierarchy: closing any window
 * never closes the others. Best-effort: spawn() returns null on success,
 * error text otherwise. Headless-testable (commandFor is pure).
 */
public final class NewWindow {
  private NewWindow() {}

  /** Cascade offset (px) for a spawned window relative to its caller. */
  public static final int CASCADE_PX = 28;

  /** java binary of the current runtime. */
  public static String javaBin() {
    return javaBin(System.getProperty("java.home", ""), isWindows());
  }

  /**
   * Pure: the runtime binary at {@code <home>/bin/java}, or {@code javaw.exe}
   * on Windows. The editor is a GUI application, so a console {@code java.exe}
   * would open a black window for every new window; {@code javaw.exe} does not.
   * Plain {@code java}/{@code javaw} when the home is unknown.
   */
  static String javaBin(String home, boolean windows) {
    String exe = windows ? "javaw.exe" : "java";
    if (home == null || home.isEmpty()) return exe;
    String sep = windows ? "\\" : "/";
    return home + sep + "bin" + sep + exe;
  }

  private static boolean isWindows() {
    return System.getProperty("os.name", "").toLowerCase().contains("win");
  }

  /** Code-source location of the running app (jar file or classes dir). */
  public static Path codeSource() {
    try {
      return Path.of(NewWindow.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (Exception e) {
      return null;
    }
  }

  /**
   * Launch command for file, or null when the runtime layout is unknown.
   * List form (no shell quoting issues with spaces in paths).
   * atX/atY (nullable pair) cascade the child at an explicit spot.
   */
  public static List<String> commandFor(String location, String javaBin, String classpath,
      String file, Integer atX, Integer atY) {
    if (file == null || file.isEmpty()) return null;
    List<String> cmd = launchCommand(location, javaBin, classpath);
    if (cmd == null) return null;
    cmd.add(file);
    addAt(cmd, atX, atY);
    return cmd;
  }

  /**
   * Launch command with no file argument: the child opens the empty new buffer
   * (Top/Bottom markers only, SAVE behaves as Save As).
   */
  public static List<String> emptyCommandFor(String location, String javaBin, String classpath,
      Integer atX, Integer atY) {
    List<String> cmd = launchCommand(location, javaBin, classpath);
    if (cmd == null) return null;
    addAt(cmd, atX, atY);
    return cmd;
  }

  /** java ... [-jar app.jar | -cp cp mvsedit.App], or null when unknown. */
  private static List<String> launchCommand(String location, String javaBin, String classpath) {
    if (location == null || location.isEmpty()) return null;
    List<String> cmd = new ArrayList<>();
    cmd.add(javaBin == null || javaBin.isEmpty() ? "java" : javaBin);
    if (location.endsWith(".jar")) {
      cmd.add("-jar");
      cmd.add(location);
    } else {
      if (classpath == null || classpath.isEmpty()) return null;
      cmd.add("-cp");
      cmd.add(classpath);
      cmd.add("mvsedit.App");
    }
    return cmd;
  }

  private static void addAt(List<String> cmd, Integer atX, Integer atY) {
    if (atX != null && atY != null) {
      cmd.add("--at");
      cmd.add(atX.toString());
      cmd.add(atY.toString());
    }
  }

  /** Fire-and-forget spawn (never waits, child survives this process). */
  public static String spawn(Path file, Integer atX, Integer atY) {
    try {
      if (file == null) return "No file";
      Path src = codeSource();
      return launch(commandFor(src == null ? null : src.toString(), javaBin(),
          System.getProperty("java.class.path", ""), file.toString(), atX, atY));
    } catch (Exception e) {
      return e.getMessage() == null ? "Launch failed" : e.getMessage();
    }
  }

  /** Spawn an independent process on an empty new file (File &gt; New Window). */
  public static String spawnEmpty(Integer atX, Integer atY) {
    try {
      Path src = codeSource();
      return launch(emptyCommandFor(src == null ? null : src.toString(), javaBin(),
          System.getProperty("java.class.path", ""), atX, atY));
    } catch (Exception e) {
      return e.getMessage() == null ? "Launch failed" : e.getMessage();
    }
  }

  private static String launch(List<String> cmd) throws java.io.IOException {
    if (cmd == null) return "Cannot locate runtime";
    new ProcessBuilder(cmd).start();
    return null;
  }
}
