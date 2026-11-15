package mvsedit.view;

import mvsedit.model.Buffer;

/**
 * Width of the chrome rows (title + command) for a given 3270 geometry.
 *
 * <p>The title row is a full-width 3270 row: it holds exactly {@code cols}
 * characters, so a field holding the 132-column text keeps the window at 132
 * columns even after the screen is narrowed to 80. The title must therefore be
 * REBUILT for the new geometry, and the field re-measured, or the window would
 * never shrink again. Pure: no Swing, fully headless-testable.
 */
public final class ChromeWidth {
  private ChromeWidth() {}

  /** The title row text for a geometry (dataset, dirty star, Columns indicator). */
  public static String title(Buffer b, ScreenGeometry g, int visibleCols) {
    if (b == null || g == null) return "";
    TitleLine.Title t = TitleLine.build(b.getDatasetName(), b.isDirty(), b.isView(),
        b.getLeftCol(), b.dataWidth(), g.cols(), Math.max(10, visibleCols));
    return t.text;
  }

  /** The dirty-star column of the title row for a geometry (-1 when clean). */
  public static int star(Buffer b, ScreenGeometry g, int visibleCols) {
    if (b == null || g == null) return -1;
    return TitleLine.build(b.getDatasetName(), b.isDirty(), b.isView(),
        b.getLeftCol(), b.dataWidth(), g.cols(), Math.max(10, visibleCols)).star;
  }

  /** The command row text for a geometry (the values are preserved by the caller). */
  public static String command(String cmd, String scroll, ScreenGeometry g) {
    if (g == null) return "";
    return CmdRow.format(cmd == null ? "" : cmd, scroll == null ? "" : scroll, g.cols());
  }
}
