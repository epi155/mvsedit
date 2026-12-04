package mvsedit.cobol;

import java.util.Locale;

/**
 * Classification of COBOL source lines in the fixed format, shared by
 * {@link CobolLayout} and {@link CobolTree}.
 *
 * <p>Columns 1-6 are the sequence/comment area and columns 73+ are the
 * identification area: both are ignored. The code is in columns 8-72 and
 * column 7 is the indicator:</p>
 * <ul>
 *   <li>blank: a standard code line;</li>
 *   <li>{@code D} or {@code d}: a debugging line, still code;</li>
 *   <li>{@code *} or {@code /}: a comment line;</li>
 *   <li>{@code -}: a continuation of the previous line;</li>
 *   <li>anything else: a compilation error, the whole line is ignored.</li>
 * </ul>
 *
 * <p>{@link CobolTree} also accepts free-format programs. A line is considered
 * fixed when the first six columns hold only blanks and digits (a sequence
 * area, so a fixed line with a wrong indicator is recognised and ignored, not
 * parsed as free format) or when column 7 holds one of the indicators above.
 * Everything else is free format: it starts at the first non-blank character
 * and has no 73+ limit. A free-format comment is a line whose first column is
 * {@code *} (a {@code *} in the first six columns of a fixed line is just the
 * sequence area and does not comment anything out).</p>
 */
final class CobolFormat {
  /** What a line is, from the point of view of the fixed-format indicator. */
  enum Kind { CODE, COMMENT, CONTINUATION, INVALID }

  private CobolFormat() {}

  /** True when the line uses the COBOL fixed format (with its indicator). */
  static boolean isFixed(String line) {
    if (line == null || line.length() <= 6) return false;
    if (blankOrDigits(line)) return true; // a fixed sequence area, whatever follows
    char ind = line.charAt(6);
    if (ind == 'D' || ind == 'd' || ind == '-' || ind == '*' || ind == '/') return true;
    if (ind != ' ') return false; // a wrong indicator outside a sequence area
    // Column 7 blank: a '*' in column 1 is a free-format comment, not a fixed
    // line with a user comment in the sequence area.
    return !startsWithCommentMarker(line);
  }

  /** True when columns 1-6 hold only blanks and digits. */
  private static boolean blankOrDigits(String line) {
    for (int i = 0; i < 6; i++) {
      char c = line.charAt(i);
      if (c != ' ' && !Character.isDigit(c)) return false;
    }
    return true;
  }

  /** True when the line starts with a free-format comment marker (column 1). */
  private static boolean startsWithCommentMarker(String line) {
    return !line.isEmpty() && line.charAt(0) == '*';
  }

  /** The kind of a line; a free-format line is always {@link Kind#CODE}. */
  static Kind kind(String line) {
    if (!isFixed(line)) return Kind.CODE;
    return fixedKind(line);
  }

  /** The kind of a line read as fixed format, free format not considered. */
  static Kind fixedKind(String line) {
    if (line == null || line.length() <= 6) return Kind.CODE; // no code area
    char ind = line.charAt(6);
    if (ind == '*' || ind == '/') return Kind.COMMENT;
    if (ind == '-') return Kind.CONTINUATION;
    if (ind == ' ' || ind == 'D' || ind == 'd') return Kind.CODE;
    return Kind.INVALID;
  }

  /** True for a comment line (fixed column 7, or free-format leading '*'). */
  static boolean isComment(String line) {
    if (line == null) return true;
    if (isFixed(line)) return kind(line) == Kind.COMMENT;
    return line.trim().startsWith("*");
  }

  /**
   * The useful code of a line (inline {@code *>} comment removed), or "" for a
   * comment/invalid line. A fixed-format line stops at column 72; a free-format
   * line has no limit. A continuation line returns its own segment, and the
   * caller decides whether to append it (STRUCT) or skip it (TREE).
   */
  static String codeArea(String line) {
    if (line == null || isComment(line)) return "";
    Kind k = kind(line);
    if (k == Kind.COMMENT || k == Kind.INVALID) return "";
    if (!isFixed(line)) return stripInlineComment(line).trim();
    return extract(line);
  }

  /** The code area of a line always read as fixed format (for STRUCT). */
  static String codeAreaFixed(String line) {
    if (line == null) return "";
    Kind k = fixedKind(line);
    if (k == Kind.COMMENT || k == Kind.INVALID) return "";
    return extract(line);
  }

  /**
   * End index of the scannable part of the line: column 72 for the fixed
   * format, the line length for the free format.
   */
  static int codeEnd(String line) {
    if (line == null) return 0;
    return isFixed(line) ? Math.min(line.length(), 72) : line.length();
  }

  /** Columns 8-72 of a fixed line, with the inline comment removed. */
  private static String extract(String line) {
    int end = Math.min(line.length(), 72);
    if (end <= 7) return "";
    return stripInlineComment(line.substring(7, end)).trim();
  }

  /**
   * The text before an inline {@code *>} comment (outside a literal). An
   * apostrophe has no special meaning to the caller, so it is kept as is.
   */
  private static String stripInlineComment(String s) {
    char q = 0;
    for (int i = 0; i + 1 < s.length(); i++) {
      char c = s.charAt(i);
      if (q != 0) {
        if (c == q) q = 0;
        continue;
      }
      if (c == '\'' || c == '"') { q = c; continue; }
      if (c == '*' && s.charAt(i + 1) == '>') return s.substring(0, i);
    }
    return s;
  }

  /** Uppercase form, used by the callers for keyword comparisons. */
  static String upper(String s) {
    return s == null ? "" : s.toUpperCase(Locale.ROOT);
  }
}
