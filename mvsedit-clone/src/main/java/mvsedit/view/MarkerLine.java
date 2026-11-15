package mvsedit.view;

/**
 * Top/Bottom of Data marker rows: the text area is a run of {@code *} with the
 * label centered and ONE space between the label and the asterisks.
 *
 * <p>At 80 columns the text area is 72 columns, and that rule reproduces the
 * mainframe layout exactly (screen columns: 1 blank, 2-7 the line-command
 * field, 8 the separator, then the text area):
 *
 * <pre>
 *  ****** ***************************** Top of Data ******************************
 *  ****** **************************** Bottom of Data ****************************
 * </pre>
 *
 * <p>Any other width simply re-centers the label in ITS OWN text area
 * ({@code columns - 8}), so the label is never truncated by a short screen and
 * never sits left of center on a wide one.
 */
public final class MarkerLine {
  private MarkerLine() {}

  /** Label of the first marker row. */
  public static final String TOP = "Top of Data";
  /** Label of the last marker row (longer than {@link #TOP}). */
  public static final String BOTTOM = "Bottom of Data";

  /**
   * The text area of a marker row: exactly {@code dataCols} characters, the
   * label centered with one space on each side. Headless-testable.
   *
   * <p>When not even the two separating blanks fit (a text area shorter than
   * the label plus 2) the label is centered without them; shorter than the
   * label itself it is simply cut.
   */
  public static String format(String label, int dataCols) {
    if (dataCols <= 0) return "";
    if (label == null || label.isEmpty()) return stars(dataCols);
    if (label.length() + 2 <= dataCols) {
      String mid = " " + label + " ";
      int left = (dataCols - mid.length()) / 2;
      return stars(left) + mid + stars(dataCols - mid.length() - left);
    }
    if (label.length() <= dataCols) {
      int left = (dataCols - label.length()) / 2;
      return stars(left) + label + stars(dataCols - label.length() - left);
    }
    return label.substring(0, dataCols);
  }

  private static String stars(int n) {
    StringBuilder b = new StringBuilder(Math.max(0, n));
    for (int i = 0; i < n; i++) b.append('*');
    return b.toString();
  }
}
