package mvsedit.control;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Starting directory of the file dialogs (Replace / Open / Save As):
 * the current file's own directory while it still exists as a directory (that is
 * "the directory the last file was opened from"), else the user home (a new,
 * never-saved buffer), else the JVM working directory. Pure - home and cwd are
 * injected, so the chain is headless-testable.
 */
public final class StartDir {
  private StartDir() {}

  /** Never null; only returns directories the dialog can actually open on. */
  public static String resolve(Path file, String home, String cwd) {
    if (file != null) {
      Path parent = file.toAbsolutePath().getParent();
      if (parent != null && Files.isDirectory(parent)) return parent.toString();
    }
    if (home != null && !home.isEmpty()) {
      try {
        if (Files.isDirectory(Path.of(home))) return home;
      } catch (RuntimeException ignored) { /* unusable home: fall through */ }
    }
    return (cwd == null || cwd.isEmpty()) ? "." : cwd;
  }
}
