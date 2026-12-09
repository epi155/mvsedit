package mvsedit.install;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Il lanciatore dell'editor ({@code mvsedit} su Linux/macOS, {@code
 * mvsedit.bat} su Windows).
 *
 * <p>I path sono quotati per la shell di destinazione: in bash il path sta fra
 * apici singoli (l'apice interno diventa {@code '\''}), cosi' spazi, {@code $},
 * backtick e doppi apici non vengono interpretati; in un {@code .bat} il
 * {@code %} va raddoppiato, altrimenti {@code cmd} lo espande come variabile.
 */
public final class ScriptWriter {
  private ScriptWriter() {}

  public static String renderBash(Path jarPath) {
    return "#!/bin/sh\nexec java -jar " + quoteBash(jarPath) + " \"$@\"\n";
  }

  /** Apice singolo bash: {@code '} diventa {@code '\''}. */
  static String quoteBash(Path p) {
    return "'" + p.toString().replace("'", "'\\''") + "'";
  }

  /** In un file batch {@code %} raddoppia per non essere espanso da cmd. */
  static String escapeBat(Path p) {
    return p.toString().replace("%", "%%");
  }

  public static String renderBat(Path jarPath) {
    // javaw has no console and `start` detaches it, so cmd exits at once: with
    // a plain `java -jar` the .bat (always run by cmd.exe) kept a console
    // window open for the whole editor session. The empty "" is the window
    // title `start` expects before the command.
    return "@echo off\r\nstart \"\" javaw -jar \"" + escapeBat(jarPath) + "\" %*\r\n";
  }

  public static void write(Os os, Path scriptPath, Path jarPath) throws IOException {
    String content = os.isWindows() ? renderBat(jarPath) : renderBash(jarPath);
    Path dir = scriptPath.toAbsolutePath().getParent();
    if (dir != null) Files.createDirectories(dir);
    // scrittura atomica: un'interruzione non lascia un lanciatore troncato
    Path tmp = dir == null
        ? Files.createTempFile("mvsedit-launcher-", ".tmp")
        : Files.createTempFile(dir, "mvsedit-launcher-", ".tmp");
    try {
      Files.writeString(tmp, content, StandardCharsets.UTF_8);
      try {
        Files.move(tmp, scriptPath, StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, scriptPath, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException | RuntimeException e) {
      try { Files.deleteIfExists(tmp); } catch (IOException ignored) { /* best effort */ }
      throw e;
    }
    if (!os.isWindows()) {
      File f = scriptPath.toFile();
      f.setExecutable(true, false);
      f.setReadable(true, false);
      f.setWritable(true, false);
    }
  }
}
