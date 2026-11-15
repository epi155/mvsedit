package mvsedit.view;

/**
 * Space-padding for chrome rows so the block caret roams the full screen
 * width instead of stopping at the end of the text (which would lose the
 * terminal column on every vertical move). Readers trim, so padding is safe.
 */
public final class ChromePad {
  private ChromePad() {}

  public static String padToWidth(String s, int width) {
    if (width <= 0) return "";
    if (s == null) s = "";
    if (s.length() > width) return s.substring(0, width);
    StringBuilder b = new StringBuilder(s);
    while (b.length() < width) b.append(' ');
    return b.toString();
  }
}
