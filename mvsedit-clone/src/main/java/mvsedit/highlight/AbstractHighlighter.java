package mvsedit.highlight;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Shared line-scanning helpers (all matching case-insensitive). */
public abstract class AbstractHighlighter implements Highlighter {

  protected static boolean isWordChar(char c) { return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == '#'; }

  protected static Set<String> words(String... ws) {
    Set<String> s = new HashSet<>();
    for (String w : ws) s.add(w.toUpperCase());
    return s;
  }

  /** Emit COMMENT from a `/*` opener honouring incoming block state. Returns index after handling, or -1 if line ends inside comment. */
  protected static int blockComment(String line, int i, List<Token> out, BlockState st, int start) {
    int close = line.indexOf("*/", i + 2);
    if (close < 0) {
      out.add(new Token(start, line.length() - start, TokenKind.COMMENT));
      st.inBlockComment = true;
      return -1;
    }
    out.add(new Token(start, close + 2 - start, TokenKind.COMMENT));
    st.inBlockComment = false;
    return close + 2;
  }

  protected static int continueBlock(String line, List<Token> out, BlockState st) {
    int close = line.indexOf("*/");
    if (close < 0) {
      out.add(new Token(0, line.length(), TokenKind.COMMENT));
      return -1;
    }
    out.add(new Token(0, close + 2, TokenKind.COMMENT));
    st.inBlockComment = false;
    return close + 2;
  }

  /** Quoted string starting at i (quote char already checked). Returns index after closing quote or EOL. */
  protected static int quoted(String line, int i, List<Token> out) {
    char q = line.charAt(i);
    int j = i + 1;
    while (j < line.length()) {
      char c = line.charAt(j);
      if (c == q) {
        // doubled quote '' is an escape in COBOL/REXX
        if (j + 1 < line.length() && line.charAt(j + 1) == q) { j += 2; continue; }
        j++;
        break;
      }
      j++;
    }
    out.add(new Token(i, j - i, TokenKind.STRING));
    return j;
  }

  protected static boolean isNumStart(String line, int i) {
    char c = line.charAt(i);
    if (Character.isDigit(c)) return true;
    if ((c == '+' || c == '-') && i + 1 < line.length() && Character.isDigit(line.charAt(i + 1))) {
      // sign counts as number only outside words
      return i == 0 || !isWordChar(line.charAt(i - 1));
    }
    return false;
  }

  protected static int number(String line, int i, List<Token> out) {
    int j = i;
    if (j < line.length() && (line.charAt(j) == '+' || line.charAt(j) == '-')) j++;
    boolean dot = false;
    while (j < line.length()) {
      char c = line.charAt(j);
      if (Character.isDigit(c)) { j++; continue; }
      if (c == '.' && !dot && j + 1 < line.length() && Character.isDigit(line.charAt(j + 1))) { dot = true; j++; continue; }
      break;
    }
    out.add(new Token(i, j - i, TokenKind.NUMBER));
    return j;
  }

  protected static List<Token> fillGaps(String line, List<Token> spans) {
    List<Token> out = new ArrayList<>();
    int p = 0;
    for (Token t : spans) {
      if (t.start > p) out.add(new Token(p, t.start - p, TokenKind.PLAIN));
      out.add(t);
      p = Math.max(p, t.end());
    }
    if (p < line.length()) out.add(new Token(p, line.length() - p, TokenKind.PLAIN));
    return out;
  }

  protected static String wordAt(String line, int i) {
    int j = i;
    while (j < line.length() && isWordChar(line.charAt(j))) j++;
    return line.substring(i, j).toUpperCase();
  }
}
