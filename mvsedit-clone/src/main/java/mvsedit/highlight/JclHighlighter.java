package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * JCL (Job Control Language): the name field ({@code //NAME}), the operators
 * (JOB, EXEC, DD...), the operand names ({@code DSN=...}), the quoted strings
 * and the two comment forms: the full line comment ({@code //*}) and the block
 * comment (slash-star ... star-slash), which can span several lines.
 */
public class JclHighlighter extends AbstractHighlighter {
  /** The JCL operators (the keyword of a statement). */
  static final Set<String> KW = words(
      "JOB", "EXEC", "DD", "PROC", "PEND", "SET", "IF", "THEN", "ELSE", "INCLUDE",
      "JCLLIB", "OUTPUT", "CNTL", "XMIT", "DEL", "RENAME", "RETURN");

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    BlockState st = state == null ? new BlockState() : state;
    int i = 0;
    if (st.inBlockComment) {
      i = continueBlock(line, spans, st);
      if (i < 0) return spans;
    }
    // a comment line: the name field is just an asterisk
    if (line.trim().startsWith("//*")) {
      spans.add(new Token(0, line.length(), TokenKind.COMMENT));
      return fillGaps(line, spans);
    }
    // the name field: //NAME (it starts the statement)
    if (line.startsWith("//")) {
      int j = 2;
      while (j < line.length() && !Character.isWhitespace(line.charAt(j))) j++;
      spans.add(new Token(0, j, TokenKind.SECTION)); // //NAME
      i = j;
    }
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '*') {
        i = blockComment(line, i, spans, st, i);
        if (i < 0) break;
        continue;
      }
      if (c == '\'') { i = quoted(line, i, spans); continue; }
      if (isNumStart(line, i)) { i = number(line, i, spans); continue; }
      if (Character.isLetter(c) || c == '_' || c == '#' || c == '@' || c == '$') {
        int j = i + 1; // il primo carattere e' gia' un carattere di nome
        while (j < line.length() && isNameChar(line.charAt(j))) j++;
        String w = line.substring(i, j).toUpperCase(Locale.ROOT);
        if (j < line.length() && line.charAt(j) == '=') {
          spans.add(new Token(i, j - i, TokenKind.ATTR)); // the operand name
        } else if (KW.contains(w)) {
          spans.add(new Token(i, j - i, TokenKind.KEYWORD)); // the operator
        }
        i = j;
        continue;
      }
      i++;
    }
    return fillGaps(line, spans);
  }

  /**
   * Caratteri di un nome/attributo JCL: lettere e cifre, i caratteri nazionali
   * {@code @ # $} e {@code - _}. <b>Deve accettare tutti i caratteri con cui
   * il ciclo apre il ramo</b>: quando {@code $} non era accettato qui il
   * tokenizer non avanzava e un js/css minimizzato (che contiene {@code $})
   * lo mandava in ciclo infinito.
   */
  private static boolean isNameChar(char c) {
    return isWordChar(c) || c == '@' || c == '$';
  }
}
