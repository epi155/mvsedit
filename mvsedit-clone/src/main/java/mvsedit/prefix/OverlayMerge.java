package mvsedit.prefix;

/**
 * ISPF overlay merge for the O/OO (and PASTE O/OO) destinations.
 *
 * <p>ISPF manual (O-Overlay Lines): "Only blank characters in the lines
 * specified with O or OO are overlaid with characters in the corresponding
 * columns from the source lines. Characters that are not blank are not
 * overlaid. The overlap affects only those characters within the current
 * column boundaries." So the receiving line keeps its text and only its
 * blanks are filled from the source; the window {@code [leftBound,rightBound]}
 * (1-based, inclusive) is the only part that can change, and the source
 * characters outside it are ignored.
 *
 * <p>The result may grow up to a non-blank source character inside the window
 * (a short receiving line is blank past its end); trailing blanks coming from
 * the source are not added, so the record length never grows for nothing.
 * Headless-testable and shared by every overlay path.
 */
public final class OverlayMerge {
  private OverlayMerge() {}

  public static String merge(String receiving, String source, int leftBound, int rightBound) {
    String rcv = receiving == null ? "" : receiving;
    String src = source == null ? "" : source;
    int left = Math.max(1, leftBound);            // 1-based, inclusive
    int right = Math.max(left, rightBound);
    int first = left - 1;                         // 0-based window
    int limit = Math.min(src.length(), right);    // one past the last source column inside

    int len = rcv.length();
    for (int i = first; i < limit; i++) {
      char cR = i < rcv.length() ? rcv.charAt(i) : ' ';
      if (cR == ' ' && src.charAt(i) != ' ' && i >= len) len = i + 1;
    }
    char[] out = new char[len];
    java.util.Arrays.fill(out, ' ');
    rcv.getChars(0, Math.min(rcv.length(), len), out, 0);
    for (int i = first; i < limit && i < len; i++)
      if (out[i] == ' ') out[i] = src.charAt(i);
    return new String(out);
  }
}
