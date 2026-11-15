package mvsedit.install;

public enum Os {
  WINDOWS, LINUX, MAC, OTHER;

  public static Os detect() {
    String n = System.getProperty("os.name", "").toLowerCase();
    if (n.contains("win")) return WINDOWS;
    if (n.contains("linux")) return LINUX;
    if (n.contains("mac")) return MAC;
    return OTHER;
  }

  public boolean isWindows() { return this == WINDOWS; }
  public boolean isLinux() { return this == LINUX; }
  public boolean isMac() { return this == MAC; }
}
