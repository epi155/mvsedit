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
    Files.copy(L.iconPngPath, L.iconTargetPath,
        java.nio.file.StandardCopyOption.REPLACE_EXISTING);

    Files.writeString(L.desktopEntryPath, DesktopEntry.render(L.scriptPath, assocTxt));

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
    Files.writeString(L.mimePackagePath, mimeXml.toString());

    // mimeapps.list
    StringBuilder sb = new StringBuilder();
    if (Files.exists(L.mimeappsPath)) sb.append(Files.readString(L.mimeappsPath));
    if (sb.length() > 0 && !sb.toString().endsWith("\n")) sb.append("\n");
    boolean added = false;
    for (String[] type : Associations.MIME_TYPES) {
      String line = type[0] + "=mvsedit.desktop";
      if (sb.toString().contains(line)) continue;
      if (!added) { sb.append("# mvsedit\n[Default Applications]\n"); added = true; }
      sb.append(line).append("\n");
    }
    if (assocTxt && !sb.toString().contains("text/plain=mvsedit.desktop")) {
      if (!added) sb.append("# mvsedit\n[Default Applications]\n");
      sb.append("text/plain=mvsedit.desktop\n");
    }
    Files.writeString(L.mimeappsPath, sb.toString());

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
      for (String[] type : Associations.MIME_TYPES)
        c = c.replace(type[0] + "=mvsedit.desktop\n", "");
      c = c.replace("text/plain=mvsedit.desktop\n", "");
      Files.writeString(L.mimeappsPath, c);
    }
    runTool("update-mime-database", L.userMimeDir);
    runTool("update-desktop-database", L.userAppsDir);
  }

  private void runTool(String tool, Path arg) {
    if (arg == null) return;
    try {
      Process p = new ProcessBuilder(tool, arg.toString()).start();
      p.waitFor();
    } catch (Exception ignored) {}
  }
}
