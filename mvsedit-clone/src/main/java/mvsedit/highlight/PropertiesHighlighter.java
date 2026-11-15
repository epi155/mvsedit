package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;

/**
 * Properties / INI: comments ({@code #} and {@code !}), the key before
 * {@code =} or {@code :}, and the value after it.
 */
public class PropertiesHighlighter extends AbstractHighlighter {
  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    int i = 0;
    // leading blanks
    while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) i++;
    if (i < line.length() && (line.charAt(i) == '#' || line.charAt(i) == ';')) {
      spans.add(new Token(i, line.length() - i, TokenKind.COMMENT));
      return fillGaps(line, spans);
    }
    // key: up to the first '=' or ':'
    int sep = -1;
    for (int j = i; j < line.length(); j++) {
      char c = line.charAt(j);
      if (c == '=' || c == ':') { sep = j; break; }
      if (c == '#' || c == ';') break; // comment line without a separator
    }
    if (sep > i) {
      int keyEnd = sep; // the key never includes the blanks before the separator
      while (keyEnd > i && (line.charAt(keyEnd - 1) == ' ' || line.charAt(keyEnd - 1) == '\t')) keyEnd--;
      if (keyEnd > i) {
        spans.add(new Token(i, keyEnd - i, TokenKind.VAR)); // the key
        spans.add(new Token(sep, 1, TokenKind.ATTR));       // the separator
        int v = sep + 1;
        while (v < line.length() && (line.charAt(v) == ' ' || line.charAt(v) == '\t')) v++;
        if (v < line.length() && line.charAt(v) != '#' && line.charAt(v) != ';')
          spans.add(new Token(v, line.length() - v, TokenKind.STRING)); // the value
      }
    }
    return fillGaps(line, spans);
  }
}
