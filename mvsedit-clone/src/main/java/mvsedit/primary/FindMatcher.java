package mvsedit.primary;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure string matching for FIND/CHANGE/EXCLUDE: the column window (BOUNDS plus
 * the left_col/right_col/start_col operands), case handling, word delimiters
 * and the four string kinds (text, char, hex, picture, regex).
 * No Swing, headless-testable; used by both the forward and the backward scan.
 *
 * BOUNDS and left_col/right_col both require the <b>whole</b> match to fit;
 * start_col (a single number) requires the match to start exactly there.
 */
public final class FindMatcher {
  private FindMatcher() {}

  /** First match starting at/after fromCol, inside the spec window; -1 if none. */
  public static int firstIn(String hay, FindSpec s, int fromCol, int leftBound, int rightBound) {
    return firstIn(hay, null, s, fromCol, leftBound, rightBound);
  }

  /**
   * Same, with the upper-cased haystack already computed: a full scan matches
   * each line more than once (first hit, then every occurrence) and upper-casing
   * the line every time was pure garbage on a 4-million-line file. Pass
   * {@code null} to let the method compute it (or when the spec is case
   * sensitive).
   */
  static int firstIn(String hay, String hayUp, FindSpec s, int fromCol,
                     int leftBound, int rightBound) {
    if (s.matchAll) return 0;
    if (s.kind == FindSpec.Kind.REGEX) return regexFirst(hay, s, fromCol, leftBound, rightBound);
    int n = s.needle.length();
    if (n == 0) return -1;
    int lo = minStart(s, leftBound);
    int hi = maxStart(s, n, hay.length(), rightBound);
    if (hi < lo) return -1;
    int from = Math.max(lo, Math.max(0, fromCol));
    if (from > hi) return -1;
    if (s.startCol >= 1) { // single column: the match starts exactly there
      int at = s.startCol - 1;
      if (at < from || at > hi || at < lo) return -1;
      return matchesFixed(s, hay, at) && s.wordOk(hay, at, n) ? at : -1;
    }
    if (s.kind == FindSpec.Kind.PICTURE) {
      for (int i = from; i <= hi; i++)
        if (PictureMatcher.matchesAt(hay, i, s.pattern) && s.wordOk(hay, i, n)) return i;
      return -1;
    }
    String hayUpper = s.caseSensitive ? hay : (hayUp != null ? hayUp : upperOf(hay, s));
    String nUp = s.caseSensitive ? s.needle : s.needle.toUpperCase(Locale.ROOT);
    int i = from;
    while (i <= hi) {
      int at = hayUpper.indexOf(nUp, i);
      if (at < 0 || at > hi) return -1;
      if (s.wordOk(hay, at, n)) return at;
      i = at + 1;
    }
    return -1;
  }

  /**
   * Upper-cased copy of the line for a case-insensitive match, or {@code null}
   * when the caller does not need it (case sensitive, regex or picture scan:
   * those go through their own matcher and never upper-case the haystack).
   */
  public static String upperOf(String hay, FindSpec s) {
    if (s.caseSensitive || s.kind == FindSpec.Kind.REGEX || s.kind == FindSpec.Kind.PICTURE)
      return null;
    return hay.toUpperCase(Locale.ROOT);
  }

  /** Last match starting at or before toCol (backward searches); -1 if none. */
  public static int lastIn(String hay, FindSpec s, int toCol, int leftBound, int rightBound) {
    if (s.matchAll) return 0;
    if (s.kind == FindSpec.Kind.REGEX) return regexLast(hay, s, toCol, leftBound, rightBound);
    int n = s.needle.length();
    if (n == 0 || toCol < 0) return -1;
    int lo = minStart(s, leftBound);
    int hi = Math.min(maxStart(s, n, hay.length(), rightBound), toCol);
    if (hi < lo) return -1;
    if (s.startCol >= 1) {
      int at = s.startCol - 1;
      if (at > hi || at < lo) return -1;
      return matchesFixed(s, hay, at) && s.wordOk(hay, at, n) ? at : -1;
    }
    if (s.kind == FindSpec.Kind.PICTURE) {
      for (int i = hi; i >= lo; i--)
        if (PictureMatcher.matchesAt(hay, i, s.pattern) && s.wordOk(hay, i, n)) return i;
      return -1;
    }
    String hayUp = s.caseSensitive ? hay : hay.toUpperCase(Locale.ROOT);
    String nUp = s.caseSensitive ? s.needle : s.needle.toUpperCase(Locale.ROOT);
    int i = hi;
    while (i >= lo) {
      int at = hayUp.lastIndexOf(nUp, i);
      if (at < 0 || at < lo) return -1;
      if (s.wordOk(hay, at, n)) return at;
      i = at - 1;
    }
    return -1;
  }

  /** Match length at a known start (regex matches vary; every other kind is fixed). */
  public static int lengthAt(String hay, FindSpec s, int at) {
    if (s.matchAll) return 0;
    if (s.kind == FindSpec.Kind.REGEX) return RegexMatcher.lengthAt(hay, s, at);
    return s.needle.length();
  }

  private static boolean matchesFixed(FindSpec s, String hay, int at) {
    int n = s.needle.length();
    if (at < 0 || at + n > hay.length()) return false;
    if (s.kind == FindSpec.Kind.PICTURE) return PictureMatcher.matchesAt(hay, at, s.pattern);
    String got = hay.substring(at, at + n);
    return s.caseSensitive ? got.equals(s.needle) : got.equalsIgnoreCase(s.needle);
  }

  /** First index a match may start at (BOUNDS + left_col + exact start_col). */
  private static int minStart(FindSpec s, int leftBound) {
    int lo = Math.max(0, leftBound - 1);
    if (s.leftCol >= 1) lo = Math.max(lo, s.leftCol - 1);
    if (s.startCol >= 1) lo = Math.max(lo, s.startCol - 1);
    return lo;
  }

  /** Last index a fixed-length match may start at: it must fit entirely. */
  private static int maxStart(FindSpec s, int n, int len, int rightBound) {
    int hi = Math.min(len, rightBound);                 // BOUNDS: exclusive end
    if (s.rightCol >= 1) hi = Math.min(hi, s.rightCol); // right_col: exclusive end
    return hi - n;
  }

  /** Exclusive end index allowed for any match (BOUNDS + right_col). */
  private static int endLimit(FindSpec s, int len, int rightBound) {
    int hi = Math.min(len, rightBound);
    if (s.rightCol >= 1) hi = Math.min(hi, s.rightCol);
    return hi;
  }

  private static int regexFirst(String hay, FindSpec s, int fromCol, int leftBound, int rightBound) {
    Pattern p = RegexMatcher.compile(s);
    if (p == null) return -1;
    int lo = minStart(s, leftBound);
    int end = endLimit(s, hay.length(), rightBound);
    if (end <= lo) return -1;
    if (s.startCol >= 1) {
      int at = s.startCol - 1;
      if (at < lo || at >= end) return -1;
      Matcher m = p.matcher(hay);
      if (!m.find(at) || m.start() != at) return -1;
      int n = m.end() - m.start();
      return n > 0 && m.end() <= end && s.wordOk(hay, at, n) ? at : -1;
    }
    int from = Math.max(lo, Math.max(0, fromCol));
    if (from >= end) return -1;
    Matcher m = p.matcher(hay);
    int start = from;
    while (start < end) {
      if (!m.find(start)) return -1;
      int a = m.start(), b = m.end();
      if (a >= end) return -1;
      if (b > end || b == a || a < lo) { start = a + 1; continue; }
      if (s.wordOk(hay, a, b - a)) return a;
      start = a + 1;
    }
    return -1;
  }

  private static int regexLast(String hay, FindSpec s, int toCol, int leftBound, int rightBound) {
    Pattern p = RegexMatcher.compile(s);
    if (p == null || toCol < 0) return -1;
    int lo = minStart(s, leftBound);
    int end = endLimit(s, hay.length(), rightBound);
    if (end <= lo) return -1;
    Matcher m = p.matcher(hay);
    int best = -1, start = 0;
    while (start <= hay.length()) {
      if (!m.find(start)) break;
      int a = m.start(), b = m.end();
      if (a > toCol || a >= end) break;
      if (a >= lo && b <= end && b > a && (s.startCol < 1 || a == s.startCol - 1)
          && s.wordOk(hay, a, b - a)) best = a;
      start = a + 1; // keep overlapping matches in the backward scan
    }
    return best;
  }
}
