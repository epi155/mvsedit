package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** ISPF panel definition: )SECTIONS, &amp;variables, attribute bytes, comments. */
public class PanelHighlighter extends AbstractHighlighter {
  static final Set<String> SECTIONS = words(
      ")ATTR", ")BODY", ")MODEL", ")INIT", ")REINIT", ")PROC", ")END", ")HELP", ")LIST");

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
      if (c == '&') { // &varname / &amvar. / &var!... message ids
        int j = i + 1;
        while (j < line.length() && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == '_' || line.charAt(j) == '.' || line.charAt(j) == '!')) j++;
        if (j > i + 1) spans.add(new Token(i, j - i, TokenKind.VAR));
        i = Math.max(j, i + 1);
        continue;
      }
      if (c == '%' || c == '+' || c == '_') {
        spans.add(new Token(i, 1, TokenKind.ATTR));
        i++;
        continue;
      }
      if (c == ')') {
        int j = i + 1;
        while (j < line.length() && Character.isLetter(line.charAt(j))) j++;
        String w = line.substring(i, j).toUpperCase();
        if (SECTIONS.contains(w)) spans.add(new Token(i, j - i, TokenKind.SECTION));
        i = j;
        continue;
      }
      if (isNumStart(line, i)) { i = number(line, i, spans); continue; }
      i++;
    }
    return fillGaps(line, spans);
  }
}
