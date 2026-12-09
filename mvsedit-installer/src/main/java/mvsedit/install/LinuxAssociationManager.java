package mvsedit.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class LinuxAssociationManager implements AssociationManager {
  private final boolean system;

  public LinuxAssociationManager(boolean system) {
    this.system = system;
  }

  @Override
  public void register(InstallLayout L, boolean assocTxt) throws IOException {
    if (L.desktopEntryPath == null) return;
    Files.createDirectories(L.desktopEntryPath.getParent());
    Files.createDirectories(L.iconTargetPath.getParent());
    Files.createDirectories(L.mimePackagePath.getParent());
    InstallFiles.copy(L.iconPngPath, L.iconTargetPath);

    InstallFiles.writeString(L.desktopEntryPath, DesktopEntry.render(L.scriptPath, assocTxt));

    StringBuilder mimeXml = new StringBuilder();
    mimeXml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    mimeXml.append("<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\">\n");
    for (String[] type : Associations.MIME_TYPES) {
      mimeXml.append("  <mime-type type=\"").append(type[0]).append("\">\n");
      mimeXml.append("    <comment>").append(type[1]).append("</comment>\n");
      for (int i = 2; i < type.length; i++)
        mimeXml.append("    <glob pattern=\"*.").append(type[i]).append("\"/>\n");
      mimeXml.append("  </mime-type>\n");
    }
    mimeXml.append("</mime-info>\n");
    InstallFiles.writeString(L.mimePackagePath, mimeXml.toString());

    // mimeapps.list
    String before = Files.exists(L.mimeappsPath) ? Files.readString(L.mimeappsPath) : "";
    StringBuilder sb = new StringBuilder(before);
    if (sb.length() > 0 && !sb.toString().endsWith("\n")) sb.append("\n");
    boolean added = false;
    for (String[] type : Associations.MIME_TYPES) {
      String line = type[0] + "=mvsedit.desktop";
      if (hasLine(sb.toString(), line)) continue;
      if (!added) { sb.append("# mvsedit\n[Default Applications]\n"); added = true; }
      sb.append(line).append("\n");
    }
    if (assocTxt && !hasLine(sb.toString(), "text/plain=mvsedit.desktop")) {
      if (!added) sb.append("# mvsedit\n[Default Applications]\n");
      sb.append("text/plain=mvsedit.desktop\n");
    }
    String after = sb.toString();
    if (!after.equals(before)) InstallFiles.writeString(L.mimeappsPath, after);

    runTool("update-mime-database", L.userMimeDir);
    runTool("update-desktop-database", L.userAppsDir);
    runTool("gtk-update-icon-cache", L.userIconsDir.getParent());
  }

  @Override
  public void unregister(InstallLayout L) throws IOException {
    if (L.desktopEntryPath == null) return;
    java.nio.file.Files.deleteIfExists(L.desktopEntryPath);
    java.nio.file.Files.deleteIfExists(L.mimePackagePath);
    java.nio.file.Files.deleteIfExists(L.iconTargetPath);
    // remove mimeapps entries
    if (Files.exists(L.mimeappsPath)) {
      String c = Files.readString(L.mimeappsPath);
      String next = removeMimeApps(c);
      if (!next.equals(c)) InstallFiles.writeString(L.mimeappsPath, next);
    }
    runTool("update-mime-database", L.userMimeDir);
    runTool("update-desktop-database", L.userAppsDir);
  }

  /**
   * Toglie solo le righe esatte di associazione a {@code mvsedit.desktop},
   * lasciando intatto il resto del file (altre sezioni, altri programmi e i
   * fine riga originali).
   */
  static String removeMimeApps(String content) {
    StringBuilder out = new StringBuilder();
    int start = 0;
    while (start <= content.length()) {
      int nl = content.indexOf('\n', start);
      if (nl < 0) {
        String line = content.substring(start);
        if (!isMvseditLine(stripCr(line))) out.append(line);
        break;
      }
      String line = content.substring(start, nl);
      if (!isMvseditLine(stripCr(line))) out.append(line).append('\n');
      start = nl + 1;
    }
    return out.toString();
  }

  private static String stripCr(String line) {
    return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
  }

  private static boolean isMvseditLine(String line) {
    if (line.equals("text/plain=mvsedit.desktop")) return true;
    for (String[] type : Associations.MIME_TYPES)
      if (line.equals(type[0] + "=mvsedit.desktop")) return true;
    return false;
  }

  /** True quando il file contiene gia' esattamente quella riga. */
  private static boolean hasLine(String content, String wanted) {
    int start = 0;
    while (start <= content.length()) {
      int nl = content.indexOf('\n', start);
      String line = nl < 0 ? content.substring(start) : content.substring(start, nl);
      if (stripCr(line).equals(wanted)) return true;
      if (nl < 0) return false;
      start = nl + 1;
    }
    return false;
  }

  private void runTool(String tool, Path arg) {
    if (arg == null) return;
    try {
      Process p = new ProcessBuilder(tool, arg.toString()).start();
      p.waitFor();
    } catch (Exception ignored) {}
  }
}
