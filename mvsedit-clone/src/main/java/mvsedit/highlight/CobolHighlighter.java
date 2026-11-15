package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * COBOL palette (tones from hilite-Screenshot.png), strictly positional
 * (fixed editor format, independent of the loaded file layout):
 * <ul>
 *   <li>cols 1-6 (sequence area): always yellow;</li>
 *   <li>col 7 is '*' or '/': whole cols 7..end cyan (a comment line);</li>
 *   <li>otherwise col 7 green and cols 8..72 lexed as COBOL (reserved words
 *       red, quoted strings white, unquoted names plain green, Area-A
 *       paragraph definitions blue, EXEC..END-EXEC blocks dark-cyan);</li>
 *   <li>cols 73..end of record: always yellow.</li>
 * </ul>
 * '-' belongs to names (like '_' elsewhere): W-DT-OGGI-MM is one token.
 */
public class CobolHighlighter extends AbstractHighlighter {
  static final Set<String> KW = words(
      "IDENTIFICATION", "DIVISION", "PROGRAM-ID", "PROGRAM", "AUTHOR", "DATE-WRITTEN",
      "ENVIRONMENT", "CONFIGURATION", "SOURCE-COMPUTER", "OBJECT-COMPUTER",
      "INPUT-OUTPUT", "FILE-CONTROL", "DATA", "FILE", "WORKING-STORAGE", "SECTION",
      "PROCEDURE", "PIC", "PICTURE", "VALUE", "VALUES", "FILLER", "REDEFINES",
      "OCCURS", "INDEXED", "COMP", "COMP-1", "COMP-2", "COMP-3", "COMP-4", "COMP-5",
      "DISPLAY", "POINTER", "LOW-VALUE", "LOW-VALUES",
      "MOVE", "COMPUTE", "ADD", "SUBTRACT", "MULTIPLY", "DIVIDE",
      "IF", "THEN", "ELSE", "END-IF", "EVALUATE", "WHEN", "END-EVALUATE",
      "PERFORM", "UNTIL", "VARYING", "THRU", "THROUGH", "GO", "TO", "STOP", "RUN",
      "CALL", "RETURNING", "COPY", "REPLACE", "OPEN", "CLOSE", "READ",
      "WRITE", "REWRITE", "DELETE", "START", "ACCEPT", "DISPLAY",
      "WORKING-STORAGE", "LINKAGE", "LOCAL-STORAGE", "FD", "SD", "SELECT", "ASSIGN",
      "SET", "TRUE", "INITIALIZE", "OR", "AND", "EXIT", "OTHER", "SEARCH",
      "ALL", "AT", "END", "NOT", "ZEROES", "ZEROS", "OF", "FUNCTION",
      "USING", "USAGE", "SPACES", "SPACE", "FROM",
      "STRING", "UNSTRING", "DELIMITED", "DELIMITER", "INTO", "END-STRING",
      "DEPENDING", "ON", "ASCENDING", "KEY", "IS", "BY", "TIMES",
      "END-PERFORM", "SPECIAL-NAMES", "DECIMAL-POINT", "COMMA", "RECORDING",
      "BLOCK", "CONTAINS", "RECORDS", "RECORD", "LABEL", "STANDARD",
      "DEBUGGING", "MODE",
      "ORGANIZATION", "ACCESS", "SEQUENTIAL", "LINE", "CHARACTERS", "SIZE", "IN",
      "INDEX", "GIVING", "OVERFLOW", "REMAINDER", "ROUNDED", "END-DIVIDE", "ERROR",
      "GOBACK", "END-MULTIPLY", "END-ADD", "END-SUBTRACT", "COUNT", "WITH",
      "END-UNSTRING", "NEXT", "SENTENCE", "END-SEARCH", "EQUAL", "INVALID",
      "END-REWRITE",
      "BINARY", "REPLACING", "NULL", "CONTINUE", "TALLY", "INSPECT");
  // NOTE: paragraph/88 references render as plain green text (no special kind).

  /** True when col 7 (index 6) holds the comment indicator '*' or '/'. */
  public static boolean isCommentLine(String line) {
    return line != null && line.length() > 6 && (line.charAt(6) == '*' || line.charAt(6) == '/');
  }

  /** Skip a quoted span starting at i (no token emitted); returns index after it. */
  static int skipQuoted(String line, int i) {
    char q = line.charAt(i);
    int j = i + 1;
    while (j < line.length()) {
      if (line.charAt(j) == q) {
        if (j + 1 < line.length() && line.charAt(j + 1) == q) { j += 2; continue; }
        return j + 1;
      }
      j++;
    }
    return j;
  }

  /** Index of word END-EXEC outside quotes/strings from index i, or -1. */
  static int findEndExec(String line, int from) {
    int i = from;
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '\'' || c == '"') { i = skipQuoted(line, i); continue; }
      if (Character.isLetter(c) && (i == 0 || !isWordChar(line.charAt(i - 1)))) {
        String w = wordAt(line, i);
        if (w.equals("END-EXEC")) return i;
        i += w.length();
        continue;
      }
      i++;
    }
    return -1;
  }

  /** Index of `*>` outside quotes from index i, or -1. */
  static int findFloatComment(String line, int from) {
    int i = from;
    while (i + 1 < line.length()) {
      char c = line.charAt(i);
      if (c == '\'' || c == '"') { i = skipQuoted(line, i); continue; }
      if (c == '*' && line.charAt(i + 1) == '>') return i;
      i++;
    }
    return -1;
  }

  /** First word starts in Area A: index 7-10 (Area A is cols 8-11). */
  static boolean areaAStart(int i) { return i >= 7 && i <= 10; }

  /**
   * True when the digits at {@code i} are only the beginning of a COBOL word
   * (a paragraph name such as {@code 000-Main-Logic}): the run of word
   * characters contains at least one non-digit. A plain {@code 05} or
   * {@code 123.45} stays a number.
   */
  static boolean numberStartsWord(String line, int i) {
    if (line == null || i < 0 || i >= line.length() || !Character.isDigit(line.charAt(i)))
      return false;
    boolean letter = false;
    int j = i;
    while (j < line.length() && isWordChar(line.charAt(j))) {
      if (!Character.isDigit(line.charAt(j))) letter = true;
      j++;
    }
    return letter;
  }

  /** Paragraph definition follows: '.' or a SECTION clause after the word. */
  static boolean paraDefFollows(String line, int j) {
    int k = j;
    while (k < line.length() && line.charAt(k) == ' ') k++;
    if (k < line.length() && line.charAt(k) == '.') return true;
    int m = k;
    while (m < line.length() && Character.isLetter(line.charAt(m))) m++;
    return m > k && line.substring(k, m).equalsIgnoreCase("SECTION");
  }

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    BlockState st = state == null ? new BlockState() : state;
    int n = line.length();
    // cols 1-6 (sequence area) are always yellow, whatever they contain
    int cs = Math.min(6, n);
    if (cs > 0) spans.add(new Token(0, cs, TokenKind.SEQ));
    // col 7 indicator: comment line, independent of cols 1-6
    if (n > 6 && (line.charAt(6) == '*' || line.charAt(6) == '/')) {
      spans.add(new Token(6, n - 6, TokenKind.COMMENT));
      return finish(line, spans);
    }
    // col 7 stays green (plain gap); COBOL syntax starts at col 8
    int start = n > 6 ? 7 : n;
    if (st.inExec) {
      // an EXEC block continues here; a floating comment still wins over END-EXEC
      int star = findFloatComment(line, 0);
      int end = findEndExec(line, 0);
      if (star >= 0 && (end < 0 || star < end)) {
        if (star > cs) spans.add(new Token(cs, star - cs, TokenKind.EXEC_BLK));
        spans.add(new Token(star, n - star, TokenKind.COMMENT));
        return finish(line, spans);
      }
      if (end < 0) {
        spans.add(new Token(cs, n - cs, TokenKind.EXEC_BLK));
        return finish(line, spans);
      }
      spans.add(new Token(cs, end + 8 - cs, TokenKind.EXEC_BLK));
      st.inExec = false;
      start = end + 8;
    }
    lexInto(line, start, st, spans, true);
    return finish(line, spans);
  }

  /** Gaps filled, then cols 73..end of record forced yellow (always). */
  private static List<Token> finish(String line, List<Token> spans) {
    List<Token> out = fillGaps(line, spans);
    if (line.length() > 72) {
      List<Token> cut = new ArrayList<>();
      for (Token t : out) {
        if (t.start >= 72) continue;
        cut.add(t.end() > 72 ? new Token(t.start, 72 - t.start, t.kind) : t);
      }
      cut.add(new Token(72, line.length() - 72, TokenKind.SEQ));
      return cut;
    }
    return out;
  }

  /** Main scan appended to spans (no fillGaps inside); allowAreaA only at line start.
   *  Unquoted words are plain green text (no token emitted); only strings are white. */
  private void lexInto(String line, int start, BlockState st, List<Token> spans, boolean allowAreaA) {
    boolean first = allowAreaA;
    int i = start;
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '\'' || c == '"') { i = quoted(line, i, spans); first = false; continue; }
      if (c == '*' && i + 1 < line.length() && line.charAt(i + 1) == '>') {
        spans.add(new Token(i, line.length() - i, TokenKind.COMMENT));
        break;
      }
      if (isNumStart(line, i) && !numberStartsWord(line, i)) {
        i = number(line, i, spans);
        first = false;
        continue;
      }
      if (Character.isLetter(c) || numberStartsWord(line, i)) {
        String w = wordAt(line, i);
        int len = w.length();
        if (w.equals("EXEC")) {
          int end = findEndExec(line, i + len);
          if (end < 0) {
            spans.add(new Token(i, line.length() - i, TokenKind.EXEC_BLK));
            st.inExec = true;
            break;
          }
          spans.add(new Token(i, end + 8 - i, TokenKind.EXEC_BLK));
          i = end + 8;
          first = false;
          continue;
        }
        if (KW.contains(w)) spans.add(new Token(i, len, TokenKind.KEYWORD));
        else if (first && areaAStart(i) && paraDefFollows(line, i + len))
          spans.add(new Token(i, len, TokenKind.PARA_DEF));
        // else: plain green text, no token (fillGaps covers it)
        i += len;
        first = false;
        continue;
      }
      i++;
    }
  }
}
