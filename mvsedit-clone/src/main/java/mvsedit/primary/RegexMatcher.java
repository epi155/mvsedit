package mvsedit.primary;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ISPF regular-expression strings ({@code R'..'} / {@code RC'..'}) on top of
 * java.util.regex, which supports the extended-regular-expression symbols the
 * manual lists ({@code . * ? + | \ [] [^] {m} {m,u} {m,} ()}). Case-insensitive
 * by default, exact with RC. Pure, no Swing.
 *
 * The pattern is compiled with {@link FindSpec#pattern} and cached in the spec
 * (one compile per command); callers must treat a
 * syntax error as a parse-time error (see FindSpec.readNeedle). Matches with
 * zero length are ignored so a repeat scan always makes progress.
 */
public final class RegexMatcher {
  private RegexMatcher() {}

  /**
   * Pattern del comando, compilato una volta sola (cache nella {@link FindSpec}):
   * una scansione su N righe non deve ricompilare l'espressione N volte.
   */
  public static Pattern compile(FindSpec s) {
    return s == null ? null : s.regexPattern();
  }

  /** Length of the match anchored at idx (0-based), or -1 when none starts there. */
  public static int lengthAt(String hay, FindSpec s, int idx) {
    if (idx < 0 || idx >= hay.length()) return -1;
    Pattern p = compile(s);
    if (p == null) return -1;
    Matcher m = p.matcher(hay);
    if (m.find(idx) && m.start() == idx) {
      int len = m.end() - m.start();
      return len > 0 ? len : -1;
    }
    return -1;
  }
}
