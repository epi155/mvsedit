package mvsedit.view;

import java.util.prefs.Preferences;

/** Fixed font choice: monospaced family + grid size (header/status scale with it). */
public class FontSpec {
  public static final int DEFAULT_SIZE = 18;
  public static final int[] SIZES = {12, 14, 16, 18, 20, 22, 24, 26};

  private final String family;
  private final int gridSize;

  public FontSpec(String family, int gridSize) {
    this.family = family == null || family.isEmpty() ? Fonts.pickMono() : family;
    this.gridSize = clampSize(gridSize);
  }

  public static int clampSize(int s) {
    int best = SIZES[0];
    for (int c : SIZES) if (Math.abs(c - s) < Math.abs(best - s)) best = c;
    return best;
  }

  public String family() { return family; }
  public int gridSize() { return gridSize; }
  public int headerSize() { return Math.max(10, gridSize - 3); }
  public int commandSize() { return Math.max(10, gridSize - 3); }
  public int statusSize() { return Math.max(9, gridSize - 4); }
  /** Tree/JTREE window font size: like the menus, never below 10 px. */
  public int treeSize() { return Math.max(10, gridSize - 3); }

  public String label() { return family + " " + gridSize; }

  // ---- persistence (same node as geometry; also rewritten on exit) ----
  private static final String NODE = "mvsedit/clone";
  private static final String K_FAMILY = "font.family";
  private static final String K_SIZE = "font.size";

  public static FontSpec load() {
    return load(Preferences.userRoot().node(NODE));
  }

  static FontSpec load(Preferences prefs) {
    try {
      String f = prefs.get(K_FAMILY, Fonts.pickMono());
      int s = prefs.getInt(K_SIZE, DEFAULT_SIZE);
      return new FontSpec(f, s);
    } catch (Exception e) { return new FontSpec(Fonts.pickMono(), DEFAULT_SIZE); }
  }

  public void save() {
    save(Preferences.userRoot().node(NODE));
  }

  void save(Preferences prefs) {
    try { prefs.put(K_FAMILY, family); prefs.putInt(K_SIZE, gridSize); }
    catch (Exception ignored) { /* sandbox: keep default */ }
  }

  @Override public boolean equals(Object o) {
    if (!(o instanceof FontSpec)) return false;
    FontSpec f = (FontSpec) o;
    return gridSize == f.gridSize && family.equals(f.family);
  }
  @Override public int hashCode() { return family.hashCode() * 31 + gridSize; }
}
