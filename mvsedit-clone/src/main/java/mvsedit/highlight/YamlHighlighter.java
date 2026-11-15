package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;

/**
 * YAML: comments ({@code #}), mapping keys ({@code key:}), sequence items
 * ({@code - item}), quoted scalars and the block markers {@code |} and {@code >}.
 */
public class YamlHighlighter extends AbstractHighlighter {
  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    int i = 0;
    boolean lineStart = true;
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '#' && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
        spans.add(new Token(i, line.length() - i, TokenKind.COMMENT));
        break;
      }
      if (c == '"' || c == '\'') { i = quoted(line, i, spans); lineStart = false; continue; }
      if (c == '-' && lineStart && (i + 1 >= line.length() || Character.isWhitespace(line.charAt(i + 1)))) {
        spans.add(new Token(i, 1, TokenKind.ATTR)); // sequence dash
        i++;
        continue;
      }
      if (c == '|' || c == '>') { // block scalar marker
        spans.add(new Token(i, 1, TokenKind.SECTION));
        i++;
        continue;
      }
      if (c == ':' && isKeyColon(line, i)) {
        spans.add(new Token(i, 1, TokenKind.ATTR));
        i++;
        lineStart = false;
        continue;
      }
      if (c == ' ' || c == '\t') { i++; continue; }
      // a word at the start of the line (before any "key:") is a mapping key
      if (lineStart && (Character.isLetterOrDigit(c) || c == '_' || c == '$' || c == '-')) {
        int j = i;
        while (j < line.length() && line.charAt(j) != ':' && line.charAt(j) != '#'
            && !Character.isWhitespace(line.charAt(j))) j++;
        if (j > i && j < line.length() && line.charAt(j) == ':') {
          spans.add(new Token(i, j - i, TokenKind.VAR)); // the key
          i = j;
          continue;
        }
      }
      lineStart = false;
      i++;
    }
    return fillGaps(line, spans);
  }

  /** A colon ends a key when a space (or the end of the line) follows it. */
  private static boolean isKeyColon(String line, int i) {
    if (i + 1 >= line.length()) return true;
    char n = line.charAt(i + 1);
    return n == ' ' || n == '\t';
  }
}
