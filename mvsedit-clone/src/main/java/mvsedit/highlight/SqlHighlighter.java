package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** SQL: keywords, string literals, {@code --} and {@code /* *}{@code /} comments, numbers. */
public class SqlHighlighter extends AbstractHighlighter {
  static final Set<String> KW = words(
      "ADD", "ALL", "ALTER", "AND", "ANY", "AS", "ASC", "BEGIN", "BETWEEN", "BY", "CASE",
      "CAST", "CHECK", "COALESCE", "COLUMN", "COMMIT", "CONSTRAINT", "CREATE", "CROSS",
      "CURRENT", "DATABASE", "DEFAULT", "DELETE", "DESC", "DISTINCT", "DROP", "ELSE", "END",
      "EXCEPT", "EXEC", "EXISTS", "FETCH", "FOR", "FOREIGN", "FROM", "FULL", "GROUP", "HAVING",
      "IN", "INDEX", "INNER", "INSERT", "INTERSECT", "INTO", "IS", "JOIN", "KEY", "LEFT",
      "LIKE", "LIMIT", "NOT", "NULL", "OFFSET", "ON", "OR", "ORDER", "OUTER", "PRIMARY",
      "PROCEDURE", "REFERENCES", "RIGHT", "ROLLBACK", "SELECT", "SET", "TABLE", "THEN",
      "TRANSACTION", "TRIGGER", "UNION", "UNIQUE", "UPDATE", "VALUES", "VIEW", "WHEN",
      "WHERE", "WITH");

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    BlockState st = state == null ? new BlockState() : state;
    int i = 0;
    if (st.inBlockComment) {
      i = continueBlock(line, spans, st);
      if (i < 0) return spans;
    }
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '-' && i + 1 < line.length() && line.charAt(i + 1) == '-') {
        spans.add(new Token(i, line.length() - i, TokenKind.COMMENT));
        break;
      }
      if (c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '*') {
        i = blockComment(line, i, spans, st, i);
        if (i < 0) break;
        continue;
      }
      if (c == '\'') { i = quoted(line, i, spans); continue; }
      if (c == '"') { i = quoted(line, i, spans); continue; }
      if (isNumStart(line, i)) { i = number(line, i, spans); continue; }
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
