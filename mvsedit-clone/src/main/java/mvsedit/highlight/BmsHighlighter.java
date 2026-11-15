package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** BMS macros: `*` in column 1 = comment; DFHxxx names + parm= keywords. */
public class BmsHighlighter extends AbstractHighlighter {
  static final Set<String> MACRO = words(
      "DFHMSD", "DFHMDI", "DFHMDF", "DFHMSP", "DFHMTI", "DFHMMI", "DFHMDF");
  static final Set<String> PARM = words(
      "TYPE", "LANG", "MODE", "TERM", "CTRL", "STORAGE", "DSATTS", "MAPATTS",
      "POS", "LENGTH", "ATTRB", "COLOR", "HILIGHT", "OUTLINE", "SOSI",
      "PICIN", "PICOUT", "INITIAL", "XINIT", "FLDSEP", "GRPNAME", "OCCURS",
      "JUSTIFY", "FOLD", "CASE", "HEADER", "TRAILER", "JUSTIFY",
      "ASKIP", "PROT", "UNPROT", "NUM", "BRT", "NORM", "DRK",
      "IC", "MAP", "DATAONLY", "FINAL", "IN", "OUT", "INOUT", "FSET");

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    if (!line.isEmpty() && line.charAt(0) == '*') {
      spans.add(new Token(0, line.length(), TokenKind.COMMENT));
      return spans;
    }
    int i = 0;
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '\'' || c == '"') { i = quoted(line, i, spans); continue; }
      if (isNumStart(line, i)) { i = number(line, i, spans); continue; }
      if (Character.isLetter(c)) {
        String w = wordAt(line, i);
        String base = w.contains("=") ? w : w;
        if (MACRO.contains(w) || PARM.contains(base)) spans.add(new Token(i, w.length(), TokenKind.KEYWORD));
        // parm=VALUE: highlight the name part before '='
        i += w.length();
        continue;
      }
      i++;
    }
    // second pass: unquoted parm values after '=' stay PLAIN (skip)
    return fillGaps(line, spans);
  }
}
