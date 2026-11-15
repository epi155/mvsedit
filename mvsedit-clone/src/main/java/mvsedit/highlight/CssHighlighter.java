package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * CSS: the rule selectors, the properties, the values, the at-rules, the
 * quoted strings and the comments (slash-star ... star-slash, they can span
 * several lines). A property is an identifier followed by a colon inside a
 * rule body; outside a body the text before the opening brace is the selector.
 */
public class CssHighlighter extends AbstractHighlighter {
  /** The few CSS keywords that are not property names. */
  static final Set<String> KW = words("IMPORTANT");

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    BlockState st = state == null ? new BlockState() : state;
    int i = 0;
    if (st.inBlockComment) {
      i = continueBlock(line, spans, st);
      if (i < 0) return spans;
    }
    // a comment at the start of the line
    int k = 0;
    while (k < line.length() && Character.isWhitespace(line.charAt(k))) k++;
    if (k < line.length() && line.charAt(k) == '/' && k + 1 < line.length() && line.charAt(k + 1) == '*') {
      i = blockComment(line, k, spans, st, k);
      if (i < 0) return fillGaps(line, spans);
    }
    // an at-rule at the start of the line (@media, @import...)
    if (i < line.length() && line.charAt(i) == '@') {
      int j = i + 1;
      while (j < line.length() && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == '-')) j++;
      if (j > i + 1) {
        spans.add(new Token(i, j - i, TokenKind.KEYWORD));
        i = j;
      }
    }
    // the selector: the text before the opening brace of a rule
    if (!st.inCssBlock) {
      int brace = line.indexOf('{', i);
      if (brace > i) {
        int e = brace;
        while (e > i && Character.isWhitespace(line.charAt(e - 1))) e--;
        if (e > i) spans.add(new Token(i, e - i, TokenKind.SECTION));
        i = brace;
        st.inCssBlock = true;
      }
    }
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '*') {
        i = blockComment(line, i, spans, st, i);
        if (i < 0) break;
        continue;
      }
      if (c == '"' || c == '\'') { i = quoted(line, i, spans); continue; }
      if (c == '}') { st.inCssBlock = false; i++; continue; }
      if (c == '@') { // an at-rule: @media, @import, @charset...
        int j = i + 1;
        while (j < line.length() && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == '-')) j++;
        if (j > i + 1) {
          spans.add(new Token(i, j - i, TokenKind.KEYWORD));
          i = j;
          continue;
        }
      }
      if (c == '#') { // a hexadecimal color
        int j = i + 1;
        while (j < line.length() && isHexDigit(line.charAt(j))) j++;
        if (j > i + 1) {
          spans.add(new Token(i, j - i, TokenKind.NUMBER));
          i = j;
          continue;
        }
      }
      if (Character.isDigit(c)) { i = cssNumber(line, i, spans); continue; }
      if (Character.isLetter(c) || c == '-' || c == '_') {
        int j = i;
        while (j < line.length() && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == '-' || line.charAt(j) == '_')) j++;
        String w = line.substring(i, j);
        if (j < line.length() && line.charAt(j) == ':' && st.inCssBlock) {
          spans.add(new Token(i, j - i, TokenKind.VAR)); // the property
        } else if (KW.contains(w.toUpperCase(Locale.ROOT))) {
          spans.add(new Token(i, j - i, TokenKind.KEYWORD));
        }
        i = j;
        continue;
      }
      i++;
    }
    return fillGaps(line, spans);
  }

  /** A number with its unit (12px, 1.5em, 50%, 1e3). */
  private int cssNumber(String line, int i, List<Token> out) {
    int j = i;
    while (j < line.length() && (Character.isDigit(line.charAt(j)) || line.charAt(j) == '.')) j++;
    if (j < line.length() && (line.charAt(j) == 'e' || line.charAt(j) == 'E')) j++;
    while (j < line.length() && (Character.isLetter(line.charAt(j)) || line.charAt(j) == '%')) j++;
    out.add(new Token(i, j - i, TokenKind.NUMBER));
    return j;
  }

  private static boolean isHexDigit(char c) {
    return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
  }
}
