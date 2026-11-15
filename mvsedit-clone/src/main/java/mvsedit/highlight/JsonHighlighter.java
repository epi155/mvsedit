package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** JSON: object keys, string values, numbers, true/false/null, braces and brackets. */
public class JsonHighlighter extends AbstractHighlighter {
  static final Set<String> KW = words("TRUE", "FALSE", "NULL");

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    int i = 0;
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '"') {
        int j = i + 1;
        boolean key = isKey(line, j);
        while (j < line.length()) {
          char d = line.charAt(j);
          if (d == '\\') { j += 2; continue; }
          if (d == '"') { j++; break; }
          j++;
        }
        if (j > line.length()) j = line.length();
        spans.add(new Token(i, j - i, key ? TokenKind.VAR : TokenKind.STRING));
        i = j;
        continue;
      }
      if (c == '{' || c == '}' || c == '[' || c == ']' || c == ':' || c == ',') {
        spans.add(new Token(i, 1, TokenKind.ATTR));
        i++;
        continue;
      }
      if (isNumStart(line, i)) { i = number(line, i, spans); continue; }
      if (Character.isLetter(c)) {
        String w = wordAt(line, i);
        if (KW.contains(w)) spans.add(new Token(i, w.length(), TokenKind.KEYWORD));
        i += w.length();
        continue;
      }
      i++;
    }
    return fillGaps(line, spans);
  }

  /** A string is a KEY when a colon follows it (ignoring blanks). */
  private static boolean isKey(String line, int from) {
    int j = from;
    while (j < line.length() && line.charAt(j) != '"') {
      if (line.charAt(j) == '\\') j++;
      j++;
    }
    j++; // closing quote
    while (j < line.length() && Character.isWhitespace(line.charAt(j))) j++;
    return j < line.length() && line.charAt(j) == ':';
  }
}
