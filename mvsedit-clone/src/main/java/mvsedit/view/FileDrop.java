package mvsedit.view;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * The files carried by a drop from the file manager.
 *
 * <p>Two flavors are understood: the standard {@code javaFileList} (what the
 * desktop file managers hand over) and the raw {@code text/uri-list} some of
 * them use instead. The paths are returned in the order they were dropped, and
 * the ones that cannot be read are skipped.
 *
 * <p>Pure (only {@code java.awt.datatransfer}, no Swing): headless-testable
 * with a fake {@link Transferable}.
 */
public final class FileDrop {
  private FileDrop() {}

  /** The raw URI list flavor (some desktops offer it instead of the file list). */
  public static final DataFlavor URI_LIST =
      new DataFlavor("text/uri-list;class=java.lang.String", "A list of file URIs");

  /** True when the drop carries at least one file we can open. */
  public static boolean hasFiles(Transferable t) {
    if (t == null) return false;
    if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return true;
    return t.isDataFlavorSupported(URI_LIST);
  }

  /** The dropped files (in the order they were dropped), the unreadable ones skipped. */
  public static List<Path> pathsOf(Transferable t) {
    List<Path> out = new ArrayList<>();
    if (t == null) return out;
    if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
      try {
        Object data = t.getTransferData(DataFlavor.javaFileListFlavor);
        if (data instanceof List) {
          for (Object o : (List<?>) data) {
            Path p = toPath(o);
            if (p != null) out.add(p);
          }
        }
      } catch (Exception ignored) { /* not a file list after all */ }
      if (!out.isEmpty()) return out;
    }
    if (t.isDataFlavorSupported(URI_LIST)) {
      try {
        Object data = t.getTransferData(URI_LIST);
        if (data instanceof String) {
          for (String line : ((String) data).split("\\R")) {
            Path p = fromUri(line.trim());
            if (p != null) out.add(p);
          }
        }
      } catch (Exception ignored) { /* not a URI list after all */ }
    }
    return out;
  }

  private static Path toPath(Object o) {
    if (o instanceof File) {
      try { return ((File) o).toPath(); } catch (Exception ignored) { return null; }
    }
    if (o instanceof Path) return (Path) o;
    if (o instanceof String) return fromUri(((String) o).trim());
    return null;
  }

  /** A {@code file://} URI (or a plain path) as a Path, null when it is not usable. */
  static Path fromUri(String s) {
    if (s == null || s.isEmpty()) return null;
    try {
      if (s.startsWith("file:")) {
        URI u = URI.create(s);
        if (u.getPath() == null) return null;
        return Paths.get(u.getPath());
      }
      return Paths.get(s);
    } catch (IllegalArgumentException e) { // InvalidPathException included
      return null;
    }
  }
}
