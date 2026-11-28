package mvsedit.install;

/**
 * The file associations the installer registers on every platform: COBOL
 * ({@code .cbl}, {@code .cob}), REXX ({@code .rexx}), JCL ({@code .jcl}) and
 * BMS ({@code .bms}), besides {@code .txt} when requested. Kept in one place so
 * the Linux MIME package, the macOS bundle, the Windows registry and the
 * prompts cannot drift apart.
 */
final class Associations {
  private Associations() {}

  /** Extensions associated by default. */
  static final String[] EXTENSIONS = {"cbl", "cob", "rexx", "jcl", "bms"};

  /**
   * Extensions the editor is only *offered* for in "Open with" (Windows) or in
   * the MIME package (Linux): they are never made the default handler. Data and
   * configuration files first, then source files; executable scripts
   * ({@code .bat}, {@code .cmd}, {@code .ps1}) are deliberately absent.
   */
  static final String[] OPEN_WITH_EXTENSIONS = {
    // data and configuration
    "xml", "csv", "json", "yaml", "yml", "properties", "ini", "conf", "cfg",
    "log", "md", "sql",
    // source
    "java", "c", "h", "cpp", "hpp", "sh", "ksh", "pl", "py", "js", "ts",
    "css", "html", "htm",
  };

  /** The extensions for "Open with": the defaults, the extras and optionally .txt. */
  static java.util.List<String> openWith(boolean assocTxt) {
    java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
    java.util.Collections.addAll(all, EXTENSIONS);
    java.util.Collections.addAll(all, OPEN_WITH_EXTENSIONS);
    if (assocTxt) all.add("txt");
    return new java.util.ArrayList<>(all);
  }

  /** Freedesktop MIME types as {type, comment, extensions...}. */
  static final String[][] MIME_TYPES = {
    {"text/x-cobol", "COBOL source", "cbl", "cob"},
    {"text/x-rexx", "REXX source", "rexx"},
    {"text/x-jcl", "JCL job", "jcl"},
    {"text/x-bms", "BMS map", "bms"},
  };

  /** {@code .cbl/.cob/.rexx/.jcl/.bms}, for the installer prompts. */
  static String promptList() {
    StringBuilder sb = new StringBuilder();
    for (String ext : EXTENSIONS) {
      if (sb.length() > 0) sb.append('/');
      sb.append('.').append(ext);
    }
    return sb.toString();
  }
}
