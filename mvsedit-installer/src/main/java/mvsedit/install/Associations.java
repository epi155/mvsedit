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
