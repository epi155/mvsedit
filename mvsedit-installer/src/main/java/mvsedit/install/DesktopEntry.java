package mvsedit.install;

import java.nio.file.Path;

/**
 * Renders the freedesktop.org {@code .desktop} entry installed on Linux.
 *
 * <p>Pure and headless-testable. The {@code Exec} line uses the absolute path
 * of the launcher: some desktop environments (Plasma 6 in particular) do not
 * inherit the shell {@code PATH}, so a bare {@code mvsedit} may not be found.
 */
public final class DesktopEntry {
  public static final String NAME = "ISPF Edit";
  public static final String COMMENT = "ISPF/PDF Editor";

  private DesktopEntry() {}

  /** The complete {@code .desktop} file. */
  public static String render(Path exec, boolean assocTxt) {
    return "[Desktop Entry]\n"
        + "Type=Application\n"
        + "Name=" + NAME + "\n"
        + "Comment=" + COMMENT + "\n"
        + "Exec=" + execCommand(exec) + " %F\n"
        + "Icon=ispf-e-128\n"
        + "Terminal=false\n"
        + "Categories=Development;TextEditor;\n"
        + "Keywords=ISPF;3270;mainframe;COBOL;editor;\n"
        + "MimeType=" + mimeList(assocTxt) + "\n";
  }

  /** Semicolon-separated MIME types, as the {@code MimeType} key wants. */
  static String mimeList(boolean assocTxt) {
    StringBuilder sb = new StringBuilder();
    for (String[] type : Associations.MIME_TYPES) sb.append(type[0]).append(';');
    if (assocTxt) sb.append("text/plain;");
    return sb.toString();
  }

  /**
   * Value of the {@code Exec} key for a launcher path. Quoted only when the
   * path needs it (spaces, quotes or backslashes), as the desktop entry spec
   * requires. A literal {@code %} becomes {@code %%}: a single {@code %} starts
   * a field code ({@code %F} is appended after the command).
   */
  public static String execCommand(Path exec) {
    String p = exec == null ? "" : exec.toString();
    if (p.isEmpty()) return p;
    p = p.replace("%", "%%");
    for (int i = 0; i < p.length(); i++) {
      char c = p.charAt(i);
      if (Character.isWhitespace(c) || c == '"' || c == '\\') {
        return "\"" + p.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
      }
    }
    return p;
  }
}
