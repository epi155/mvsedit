package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Windows batch: REM / :: comments, %VAR% and %%a variables, keywords. */
public class BatchHighlighter extends AbstractHighlighter {
  static final Set<String> KW = words(
      "IF", "ELSE", "GOTO", "CALL", "SET", "SETLOCAL", "ENDLOCAL", "FOR", "DO", "IN",
      "EXIT", "PAUSE", "ECHO", "SHIFT", "PUSHD", "POPD", "CD", "DIR", "COPY", "MOVE",
      "DEL", "MD", "RD", "RMDIR", "TYPE", "FIND", "FINDSTR", "MKDIR", "RENAME", "START",
      "CLS", "VER", "VOL", "DATE", "TIME", "REM", "BREAK", "EQU", "NEQ", "LSS", "GTR",
      "LEQ", "GEQ", "EXIST", "DEFINED", "NOT", "ERRORLEVEL");

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    int i = 0;
    while (i < line.length()) {
      char c = line.charAt(i);
      // REM comment (only at the start of the line, as in batch) and :: comment
      if ((c == ':' && line.startsWith("::", i)) || (c == 'R' || c == 'r') && isRem(line, i)) {
        spans.add(new Token(i, line.length() - i, TokenKind.COMMENT));
        break;
      }
      if (c == '"' || c == '\'') { i = quoted(line, i, spans); continue; }
      if (c == '%') {
        int j = i + 1;
        if (j < line.length() && line.charAt(j) == '%') { // %%a -> for-variable
          j++;
          while (j < line.length() && line.charAt(j) != '%' && j - i < 4) j++;
          if (j < line.length() && line.charAt(j) == '%') j++;
          spans.add(new Token(i, j - i, TokenKind.VAR));
          i = j;
          continue;
        }
        while (j < line.length() && line.charAt(j) != '%') j++;
        if (j < line.length()) j++;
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

  /** REM is a comment only at the start of the line (or after a label). */
  private static boolean isRem(String line, int i) {
    if (i != 0) {
      char prev = line.charAt(i - 1);
      if (prev != ' ' && prev != '\t' && prev != ':') return false;
    }
    if (i + 3 > line.length()) return false;
    String w = line.substring(i, i + 3).toUpperCase();
    if (!w.equals("REM")) return false;
    return i + 3 == line.length() || Character.isWhitespace(line.charAt(i + 3));
  }
}
