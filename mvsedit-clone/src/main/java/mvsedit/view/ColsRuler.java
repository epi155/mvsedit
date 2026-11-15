package mvsedit.view;

/**
 * Pure COLS ruler: builds the stylized column ruler painted on a virtual
 * =COLS&gt; row. Rule over 1-based absolute columns: units digit {@code 5} shows
 * {@code +}, units digit {@code 0} shows the tens digit, anything else shows
 * {@code -}. Headless-testable (no Swing).
 */
public final class ColsRuler {
  private ColsRuler() {}

  /** Ruler glyph for absolute 1-based column {@code col}. */
  public static char at(int col) {
    int c = Math.max(1, col);
    int units = c % 10;
    if (units == 5) return '+';
    if (units == 0) return (char) ('0' + (c / 10) % 10);
    return '-';
  }

  /**
   * Ruler text for the visible window: absolute columns
   * {@code leftCol+1 .. leftCol+width}. Scrolls horizontally with the data.
   */
  public static String text(int leftCol, int width) {
    int w = Math.max(0, width);
    int base = Math.max(0, leftCol);
    StringBuilder sb = new StringBuilder(w);
    for (int i = 0; i < w; i++) sb.append(at(base + 1 + i));
    return sb.toString();
  }
}
