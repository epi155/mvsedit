package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Base for the C-like languages (C, C++, Java): line comments, block comments
 * spanning several lines, quoted strings with backslash escapes, character
 * literals, numbers (decimal, hex, octal, binary, float) and a keyword set.
 * Subclasses only supply the keyword set and the few language-specific bits.
 */
public abstract class CLikeHighlighter extends AbstractHighlighter {
  protected abstract Set<String> keywords();

  /** Extra tokens the subclass recognizes (annotations, preprocessor...).
   *  @return the index after the token, or the same index when nothing matched. */
  protected int extra(String line, int i, List<Token> out, BlockState state) { return i; }

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    BlockState st = state == null ? new BlockState() : state;
    int i = 0;
    if (st.inBlockComment) {
      i = continueBlock(line, spans, st);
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
      if (c == '"' || c == '\'') { i = quotedEscaped(line, i, spans); continue; }
      if (c == '@' && i + 1 < line.length() && Character.isJavaIdentifierStart(line.charAt(i + 1))) {
        int j = i + 1;
        while (j < line.length() && Character.isJavaIdentifierPart(line.charAt(j))) j++;
        spans.add(new Token(i, j - i, TokenKind.VAR)); // @Annotation
        i = j;
        continue;
      }
      if (isNumStart(line, i)) { i = numberAny(line, i, spans); continue; }
      if (Character.isLetter(c) || c == '_') {
        String w = wordAt(line, i);
        if (keywords().contains(w)) spans.add(new Token(i, w.length(), TokenKind.KEYWORD));
        i += w.length();
        continue;
      }
      int next = extra(line, i, spans, st);
      if (next > i) { i = next; continue; }
      i++;
    }
    return fillGaps(line, spans);
  }

  /** Quoted string or char literal, honouring backslash escapes. */
  protected static int quotedEscaped(String line, int i, List<Token> out) {
    char q = line.charAt(i);
    int j = i + 1;
    while (j < line.length()) {
      char c = line.charAt(j);
      if (c == '\\') { j += 2; continue; } // escaped char
      if (c == q) { j++; break; }
      j++;
    }
    if (j > line.length()) j = line.length();
    out.add(new Token(i, j - i, TokenKind.STRING));
    return j;
  }

  /** Number with hex/octal/binary prefixes, float exponents and suffixes. */
  protected static int numberAny(String line, int i, List<Token> out) {
    int j = i;
    if (j < line.length() && (line.charAt(j) == '+' || line.charAt(j) == '-')) j++;
    if (j + 1 < line.length() && line.charAt(j) == '0'
        && (line.charAt(j + 1) == 'x' || line.charAt(j + 1) == 'X')) {
      j += 2;
      while (j < line.length() && isHexDigit(line.charAt(j))) j++;
    } else if (j + 1 < line.length() && line.charAt(j) == '0'
        && (line.charAt(j + 1) == 'b' || line.charAt(j + 1) == 'B')) {
      j += 2;
      while (j < line.length() && (line.charAt(j) == '0' || line.charAt(j) == '1')) j++;
    } else {
      boolean dot = false, expo = false;
      while (j < line.length()) {
        char c = line.charAt(j);
        if (Character.isDigit(c)) { j++; continue; }
        if (c == '.' && !dot && !expo) { dot = true; j++; continue; }
        if ((c == 'e' || c == 'E') && !expo && j + 1 < line.length()
            && (Character.isDigit(line.charAt(j + 1)) || line.charAt(j + 1) == '+' || line.charAt(j + 1) == '-')) {
          expo = true; j += 2; continue;
        }
        break;
      }
    }
    // type suffix (L, U, UL, f, F, LL...)
    while (j < line.length() && "uUlLfF".indexOf(line.charAt(j)) >= 0) j++;
    out.add(new Token(i, j - i, TokenKind.NUMBER));
    return j;
  }

  protected static boolean isHexDigit(char c) {
    return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
  }
}
