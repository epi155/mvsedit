package mvsedit.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Desktop integration on macOS: an application bundle in {@code ~/Applications}
 * (or {@code /Applications} for a system install) with the editor icon and the
 * document types. The launcher script in {@code Contents/MacOS} starts the
 * installed jar, so the bundle is self-contained apart from the JDK.
 */
public final class MacAssociationManager implements AssociationManager {
  private final boolean system;

  public MacAssociationManager(boolean system) {
    this.system = system;
  }

  @Override
  public void register(InstallLayout L, boolean assocTxt) throws IOException {
    if (L.appBundlePath == null) return;
    Path contents = L.appBundlePath.resolve("Contents");
    Path macos = contents.resolve("MacOS");
    Path resources = contents.resolve("Resources");
    Files.createDirectories(macos);
    Files.createDirectories(resources);
    Files.writeString(contents.resolve("Info.plist"), MacAppBundle.infoPlist(assocTxt));
    ScriptWriter.write(Os.MAC, macos.resolve(MacAppBundle.EXECUTABLE), L.appJarPath);
    IcnsWriter.write(L.iconPngPath, resources.resolve(MacAppBundle.ICON_FILE));
    // best effort: let Launch Services notice the new bundle immediately
    runTool("/System/Library/Frameworks/CoreServices.framework/Frameworks/"
        + "LaunchServices.framework/Support/lsregister", "-f", L.appBundlePath.toString());
  }

  @Override
  public void unregister(InstallLayout L) throws IOException {
    if (L.appBundlePath == null) return;
    deleteTree(L.appBundlePath);
  }

  private static void runTool(String... cmd) {
    try {
      Process p = new ProcessBuilder(cmd).start();
      p.waitFor();
    } catch (Exception ignored) {}
  }

  private static void deleteTree(Path root) throws IOException {
    if (root == null || !Files.exists(root)) return;
    Files.walkFileTree(root, new java.nio.file.SimpleFileVisitor<Path>() {
      @Override
      public java.nio.file.FileVisitResult visitFile(Path file,
          java.nio.file.attribute.BasicFileAttributes attrs) throws IOException {
        Files.deleteIfExists(file);
        return java.nio.file.FileVisitResult.CONTINUE;
      }
      @Override
      public java.nio.file.FileVisitResult postVisitDirectory(Path dir, IOException exc)
          throws IOException {
        Files.deleteIfExists(dir);
        return java.nio.file.FileVisitResult.CONTINUE;
      }
    });
  }
}
