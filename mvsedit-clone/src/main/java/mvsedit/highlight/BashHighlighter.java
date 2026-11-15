package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Bash / shell: comments, quoted strings, variables ($VAR, ${VAR}), keywords. */
public class BashHighlighter extends AbstractHighlighter {
  static final Set<String> KW = words(
      "IF", "THEN", "ELSE", "ELIF", "FI", "FOR", "WHILE", "UNTIL", "DO", "DONE", "CASE",
      "ESAC", "IN", "FUNCTION", "SELECT", "TIME", "RETURN", "BREAK", "CONTINUE", "LOCAL",
      "EXPORT", "READONLY", "DECLARE", "TYPESET", "UNSET", "SHIFT", "EXIT", "SOURCE",
      "EVAL", "EXEC", "TRAP", "SET", "ECHO", "CD", "LS", "CAT", "GREP", "SED", "AWK",
      "CURL", "WGET", "CHMOD", "MKDIR", "RM", "CP", "MV", "TEST");

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    int i = 0;
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '#' && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
        spans.add(new Token(i, line.length() - i, TokenKind.COMMENT));
        break;
      }
      if (c == '"' || c == '\'') { i = quoted(line, i, spans); continue; }
      if (c == '$') {
        int j = i + 1;
        if (j < line.length() && line.charAt(j) == '{') {
          j++;
          while (j < line.length() && line.charAt(j) != '}') j++;
          if (j < line.length()) j++;
        } else {
          while (j < line.length() && (Character.isLetterOrDigit(line.charAt(j))
              || line.charAt(j) == '_' || line.charAt(j) == '?' || line.charAt(j) == '$'
              || line.charAt(j) == '*' || line.charAt(j) == '@')) j++;
        }
        if (j > i + 1) {
          spans.add(new Token(i, j - i, TokenKind.VAR));
          i = j;
          continue;
        }
        i++;
        continue;
      }
      if (Character.isLetter(c) || c == '_') {
        String w = wordAt(line, i);
        if (KW.contains(w)) spans.add(new Token(i, w.length(), TokenKind.KEYWORD));
        i += w.length();
        continue;
      }
      i++;
    }
    return fillGaps(line, spans);
  }
}
