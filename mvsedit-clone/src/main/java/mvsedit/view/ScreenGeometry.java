package mvsedit.view;

import java.util.List;
import java.util.Locale;
import java.util.prefs.Preferences;

/**
 * Fixed 3270 screen geometries. Data lines = rows - chrome(1) - markers(2).
 *
 * <p>The four ISPF 3270 models are the radios of the Screen menu, numbered the
 * way the mainframe numbers them:
 *
 * <pre>
 * model 2 = 80x24   model 3 = 80x32   model 4 = 80x43   model 5 = 132x27
 * </pre>
 *
 * <p>Any other size inside the supported range ({@code --model 100x40}) is a
 * custom geometry built by {@link #of(int, int)}: 40..255 columns, 12..64 rows.
 * The label is always {@code CxR}, so it is what the prefs store and what the
 * Screen menu shows.
 *
 * <p>The labels count <b>command row + data + markers</b>: the emulator menu
 * bar, the tab bar, the status bar and the message row live <b>outside</b> the
 * counted area (like real wc3270). So {@code 80x24} has 21 data rows, not 20:
 * the old title row is now the tab bar, outside the count.
 *
 * <p>The limits are generous: a 255x64 screen is still a bounded VIEW window
 * (61 data rows, 247 data columns), so it only makes the frame bigger, not the
 * memory or the file reading. The window is not resizable and is packed to the
 * preferred size, so a large geometry on a small display can exceed the screen
 * area: the user lowers the terminal font.
 */
public final class ScreenGeometry {

  /**
   * 3270 rows counted: the command row only (the tab bar, the emulator menu
   * bar and the status bar live outside the count, like real wc3270).
   * Data area = top + content + bottom.
   */
  public static final int SCREEN_CHROME_ROWS = 1;
  /** Geometry arithmetic: 2 marker rows (top/bottom of data). */
  public static final int MARKER_ROWS = 2;

  /** Smallest screen the layout still works on (data area 32x9). */
  public static final int MIN_COLS = 40, MIN_ROWS = 12;
  /** Largest screen the layout still works on (data area 247x61). */
  public static final int MAX_COLS = 255, MAX_ROWS = 64;

  /** ISPF 3270 model 2. */
  public static final ScreenGeometry MODEL_80x24 = new ScreenGeometry(80, 24, 2);
  /** ISPF 3270 model 3. */
  public static final ScreenGeometry MODEL_80x32 = new ScreenGeometry(80, 32, 3);
  /** ISPF 3270 model 4. */
  public static final ScreenGeometry MODEL_80x43 = new ScreenGeometry(80, 43, 4);
  /** ISPF 3270 model 5. */
  public static final ScreenGeometry MODEL_132x27 = new ScreenGeometry(132, 27, 5);

  /** The Screen menu radios, in mainframe model order (2..5). */
  private static final List<ScreenGeometry> PRESETS =
      List.of(MODEL_80x24, MODEL_80x32, MODEL_80x43, MODEL_132x27);

  /** Geometry used when nothing is stored or the option is invalid. */
  public static final ScreenGeometry DEFAULT = MODEL_80x24;

  private final int cols;
  private final int rows;
  /** 3270 model number (2..5), or 0 for a custom CxR geometry. */
  private final int model;

  private ScreenGeometry(int cols, int rows, int model) {
    this.cols = cols;
    this.rows = rows;
    this.model = model;
  }

  /** The four presets, in model order: what the Screen menu lists. */
  public static List<ScreenGeometry> presets() { return PRESETS; }

  public int cols() { return cols; }
  public int rows() { return rows; }
  public int modelNumber() { return model; }
  /** Content data lines visible (total = chrome + panel). */
  public int dataLines() { return rows - SCREEN_CHROME_ROWS - MARKER_ROWS; }
  /** Data columns visible (total minus tappo + 6-char prefix + separator). */
  public int dataCols() { return ScreenGrid.textCols(cols); }

  public String label() { return cols + "x" + rows; }

  @Override public String toString() { return label(); }

  @Override public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof ScreenGeometry)) return false;
    ScreenGeometry g = (ScreenGeometry) o;
    return cols == g.cols && rows == g.rows;
  }

  @Override public int hashCode() { return cols * 1000 + rows; }

  /**
   * A geometry of the given size, or null when it is outside the supported
   * range (40..255 columns, 12..64 rows). A size that matches a preset returns
   * that preset, so {@code of(80, 24) == MODEL_80x24} and the Screen menu can
   * select the radio with a plain equality check.
   */
  public static ScreenGeometry of(int cols, int rows) {
    if (cols < MIN_COLS || cols > MAX_COLS || rows < MIN_ROWS || rows > MAX_ROWS) return null;
    for (ScreenGeometry g : PRESETS) if (g.cols == cols && g.rows == rows) return g;
    return new ScreenGeometry(cols, rows, 0);
  }

  /** The preset of a 3270 model number, or null when it is not 2..5. */
  public static ScreenGeometry forModel(int n) {
    for (ScreenGeometry g : PRESETS) if (g.model == n) return g;
    return null;
  }

  /**
   * Parse a {@code --model} value: the 3270 model number ({@code 2}..{@code 5})
   * or a size {@code CxR} ({@code 100x40}, case-insensitive, blanks around the
   * x allowed). Null when the value is not acceptable.
   */
  public static ScreenGeometry parse(String s) {
    if (s == null) return null;
    String t = s.trim().toUpperCase(Locale.ROOT);
    if (t.isEmpty()) return null;
    try {
      int x = t.indexOf('X');
      if (x < 0) return forModel(Integer.parseInt(t));            // "3"
      return of(Integer.parseInt(t.substring(0, x).trim()),        // "100x40"
                Integer.parseInt(t.substring(x + 1).trim()));
    } catch (NumberFormatException e) {
      return null;
    }
  }

  /** The stored/persisted geometry by label; anything unknown means 80x24. */
  public static ScreenGeometry fromLabel(String s) {
    ScreenGeometry g = parse(s);
    return g == null ? DEFAULT : g;
  }

  // ---- persistence ("last used", default 80x24) ----
  private static final String NODE = "mvsedit/clone";
  private static final String KEY = "screen";

  public static ScreenGeometry load() {
    return load(Preferences.userRoot().node(NODE));
  }

  static ScreenGeometry load(Preferences prefs) {
    try { return fromLabel(prefs.get(KEY, DEFAULT.label())); }
    catch (Exception e) { return DEFAULT; }
  }

  public void save() {
    save(Preferences.userRoot().node(NODE));
  }

  void save(Preferences prefs) {
    try { prefs.put(KEY, label()); } catch (Exception ignored) { /* sandbox: keep default */ }
  }
}
