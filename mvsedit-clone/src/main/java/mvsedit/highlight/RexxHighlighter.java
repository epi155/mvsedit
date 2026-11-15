package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** REXX: block comments, quoted strings, keywords. */
public class RexxHighlighter extends AbstractHighlighter {
  static final Set<String> KW = words(
      "SAY", "PULL", "PUSH", "QUEUE", "PARSE", "ARG", "VAR", "VALUE", "WITH",
      "DO", "END", "IF", "THEN", "ELSE", "SELECT", "WHEN", "OTHERWISE",
      "RETURN", "EXIT", "CALL", "SIGNAL", "PROCEDURE", "EXPOSE", "TRACE",
      "UPPER", "FOREVER", "TO", "BY", "FOR", "WHILE", "UNTIL", "OVER",
      "INTERPRET", "EVALUATE", "NUMERIC", "DROP", "LEAVE", "ITERATE",
      "NOP", "ADDRESS", "OPTIONS");

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    int i = 0;
    if (state != null && state.inBlockComment) {
      i = continueBlock(line, spans, state);
      if (i < 0) return spans;
    }
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '*') {
        i = blockComment(line, i, spans, state == null ? new BlockState() : state, i);
        if (i < 0) break;
        continue;
      }
      if (c == '\'' || c == '"') { i = quoted(line, i, spans); continue; }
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
}
