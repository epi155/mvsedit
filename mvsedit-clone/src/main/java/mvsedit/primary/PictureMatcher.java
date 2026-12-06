package mvsedit.primary;

/**
 * ISPF picture-string matching (FIND/CHANGE/EXCLUDE {@code P'..'}):
 * a picture of length n matches n consecutive characters that satisfy the
 * per-position class. Special characters, per the manual:
 *
 * <pre>{@code
 * =  any character
 * ¬  any character that is not a blank
 * .  any character that cannot be displayed
 * #  any numeric character, 0-9
 * -  any nonnumeric character
 * @  any alphabetic character, uppercase or lowercase
 * <  any lowercase alphabetic character
 * >  any uppercase alphabetic character
 * $  any special character, neither alphabetic nor numeric
 * }</pre>
 *
 * Any other character represents itself (blanks included). Pure, no Swing.
 */
public final class PictureMatcher {
  private PictureMatcher() {}

  /** True when hay has a picture match starting exactly at idx. */
  public static boolean matchesAt(String hay, int idx, String pic) {
    if (idx < 0 || pic.isEmpty() || idx + pic.length() > hay.length()) return false;
    for (int k = 0; k < pic.length(); k++)
      if (!charMatches(pic.charAt(k), hay.charAt(idx + k))) return false;
    return true;
  }

  /** One picture position against one character. */
  public static boolean charMatches(char p, char c) {
    switch (p) {
      case '=': return true;
      case '\u00AC': return c != ' ';          // ¬ not a blank
      case '.': return isNonDisplayable(c);
      case '#': return c >= '0' && c <= '9';
      case '-': return !(c >= '0' && c <= '9');
      case '@': return Character.isLetter(c);
      case '<': return Character.isLowerCase(c);
      case '>': return Character.isUpperCase(c);
      case '$': return !Character.isLetterOrDigit(c);
      default:  return c == p;
    }
  }

  /** "Cannot be displayed" on a PC: control characters (EBCDIC had a wider set). */
  public static boolean isNonDisplayable(char c) { return c < 0x20 || c == 0x7F; }
}
