package mvsedit.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Adds the launcher directory to {@code PATH} on macOS. The default interactive
 * shell is zsh, which reads {@code ~/.zprofile} at login; {@code ~/.profile} is
 * not read by zsh.
 */
public final class MacPathUpdater implements PathUpdater {
  @Override
  public void add(Path dir) throws IOException {
    Path profile = profile();
    String marker = "# mvsedit-bin";
    String content = Files.exists(profile) ? Files.readString(profile) : "";
    if (content.contains(marker)) return;
    String block = "\n" + marker + "\n"
        + "case \":$PATH:\" in\n"
        + "  *\":" + dir + ":\"*) ;;\n"
        + "  *) export PATH=\"" + dir + ":$PATH\" ;;\n"
        + "esac\n";
    Files.writeString(profile, content + block);
  }

  @Override
  public void remove(Path dir) throws IOException {
    Path profile = profile();
    if (!Files.exists(profile)) return;
    String content = Files.readString(profile);
    content = content.replaceAll("(?s)\n# mvsedit-bin\n.*?esac\n", "\n");
    Files.writeString(profile, content);
  }

  private static Path profile() {
    return Paths.get(System.getProperty("user.home")).resolve(".zprofile");
  }
}
