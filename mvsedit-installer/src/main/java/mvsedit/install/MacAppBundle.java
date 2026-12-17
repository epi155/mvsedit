package mvsedit.install;

/**
 * Renders the {@code Info.plist} of the macOS application bundle.
 *
 * <p>Pure and headless-testable. The bundle opens the COBOL, REXX, JCL and BMS
 * sources ({@code .cbl}, {@code .cob}, {@code .rexx}, {@code .jcl}, {@code .bms})
 * and, when requested, {@code .txt} too; it carries the editor icon and the
 * launcher lives in {@code Contents/MacOS/mvsedit}.
 */
public final class MacAppBundle {
  public static final String NAME = "ISPF Edit";
  public static final String COMMENT = "ISPF/PDF Editor";
  public static final String EXECUTABLE = "mvsedit";
  public static final String ICON_FILE = "mvsedit.icns";

  /**
   * Numeric marketing version for {@code CFBundleShortVersionString}: Apple
   * wants at most three period-separated integers, so the Maven qualifier
   * ({@code -B1-SNAPSHOT}, {@code -B2}, ...) never reaches the plist.
   */
  public static final String SHORT_VERSION = "1.0.0";

  /**
   * Monotonic build number for {@code CFBundleVersion}, independent of the
   * marketing version. B1 starts at 100 (rebuilds 101, 102, ...), B2 at 200,
   * B3 at 300, the stable 1.0.0 at 400.
   */
  public static final String BUILD_NUMBER = "300";

  private MacAppBundle() {}

  /** The complete {@code Contents/Info.plist} text. */
  public static String infoPlist(boolean assocTxt) {
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
        + "<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" "
        + "\"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n"
        + "<plist version=\"1.0\">\n"
        + "<dict>\n"
        + key("CFBundleName", NAME)
        + key("CFBundleDisplayName", NAME)
        + key("CFBundleIdentifier", "mvsedit.clone")
        + key("CFBundleVersion", BUILD_NUMBER)
        + key("CFBundleShortVersionString", SHORT_VERSION)
        + key("CFBundlePackageType", "APPL")
        + key("CFBundleExecutable", EXECUTABLE)
        + key("CFBundleIconFile", ICON_FILE)
        + key("CFBundleDevelopmentRegion", "en")
        + key("LSApplicationCategoryType", "public.app-category.developer-tools")
        + key("LSMinimumSystemVersion", "10.13")
        + "  <key>NSHighResolutionCapable</key><true/>\n"
        + documentTypes(assocTxt)
        + "</dict>\n"
        + "</plist>\n";
  }

  private static String key(String k, String v) {
    return "  <key>" + xml(k) + "</key><string>" + xml(v) + "</string>\n";
  }

  /** XML text escaping (the values are constants today, but the plist is XML). */
  private static String xml(String s) {
    return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
  }

  private static String documentTypes(boolean assocTxt) {
    StringBuilder sb = new StringBuilder();
    sb.append("  <key>CFBundleDocumentTypes</key>\n");
    sb.append("  <array>\n");
    for (String[] type : Associations.MIME_TYPES) {
      String[] ext = new String[type.length - 2];
      System.arraycopy(type, 2, ext, 0, ext.length);
      sb.append(documentType(type[1], "Default", ext));
    }
    if (assocTxt) sb.append(documentType("Text document", "Alternate", "txt"));
    sb.append("  </array>\n");
    return sb.toString();
  }

  private static String documentType(String name, String rank, String... extensions) {
    StringBuilder sb = new StringBuilder();
    sb.append("    <dict>\n");
    sb.append("      <key>CFBundleTypeName</key><string>").append(xml(name)).append("</string>\n");
    sb.append("      <key>CFBundleTypeRole</key><string>Editor</string>\n");
    sb.append("      <key>LSHandlerRank</key><string>").append(xml(rank)).append("</string>\n");
    sb.append("      <key>CFBundleTypeExtensions</key>\n");
    sb.append("      <array>");
    for (String ext : extensions) sb.append("<string>").append(xml(ext)).append("</string>");
    sb.append("</array>\n");
    sb.append("    </dict>\n");
    return sb.toString();
  }
}
