package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * JavaScript / ECMAScript: line comments, block comments, single and double
 * quoted strings, template literals (backquoted, they can span several lines),
 * numbers (decimal, hex, binary, float) and the keywords.
 */
public class JavaScriptHighlighter extends AbstractHighlighter {
  /** The ECMAScript keywords. */
  static final Set<String> KW = words(
      "VAR", "LET", "CONST", "FUNCTION", "RETURN", "IF", "ELSE", "FOR", "WHILE", "DO",
      "SWITCH", "CASE", "DEFAULT", "BREAK", "CONTINUE", "NEW", "DELETE", "TYPEOF",
      "INSTANCEOF", "IN", "OF", "THIS", "CLASS", "EXTENDS", "SUPER", "IMPORT", "EXPORT",
      "FROM", "ASYNC", "AWAIT", "YIELD", "TRY", "CATCH", "FINALLY", "THROW", "NULL",
      "UNDEFINED", "TRUE", "FALSE", "VOID", "STATIC", "GET", "SET", "DEBUGGER", "WITH",
      "EVAL", "ARGUMENTS");

  /** The keyword set: subclasses (TypeScript) add their own. */
  protected Set<String> keywords() { return KW; }

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    BlockState st = state == null ? new BlockState() : state;
    int i = 0;
    if (st.inBlockComment) {
      i = continueBlock(line, spans, st);
      if (i < 0) return spans;
    }
    if (st.inTemplate) { // the tail of a template literal
      i = template(line, i, spans, st);
      if (i < 0) return spans;
    }
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
        spans.add(new Token(i, line.length() - i, TokenKind.COMMENT));
        break; // the rest of the line is a comment
      }
      if (c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '*') {
        i = blockComment(line, i, spans, st, i);
        if (i < 0) break;
        continue;
      }
      if (c == '`') { i = template(line, i, spans, st); if (i < 0) break; continue; }
      if (c == '"' || c == '\'') { i = CLikeHighlighter.quotedEscaped(line, i, spans); continue; }
      if (isNumStart(line, i)) { i = CLikeHighlighter.numberAny(line, i, spans); continue; }
      if (Character.isLetter(c) || c == '_' || c == '$') {
        int j = i;
        while (j < line.length() && isIdentChar(line.charAt(j))) j++;
        String w = line.substring(i, j).toUpperCase(Locale.ROOT);
        if (keywords().contains(w)) spans.add(new Token(i, j - i, TokenKind.KEYWORD));
        i = j;
        continue;
      }
      i++;
    }
    return fillGaps(line, spans);
  }

  /** A backquoted template literal; when it is not closed it goes on. */
  private int template(String line, int i, List<Token> out, BlockState st) {
    int j = i + 1;
    boolean closed = false;
    while (j < line.length()) {
      char c = line.charAt(j);
      if (c == '\\') { j += 2; continue; } // escaped char
      if (c == '`') { j++; closed = true; break; }
      j++;
    }
    if (j > line.length()) j = line.length();
    out.add(new Token(i, j - i, TokenKind.STRING));
    st.inTemplate = !closed;
    return closed ? j : -1;
  }

  /** A JavaScript identifier: letters, digits, underscore and dollar. */
  private static boolean isIdentChar(char c) {
    return Character.isLetterOrDigit(c) || c == '_' || c == '$';
  }
}
