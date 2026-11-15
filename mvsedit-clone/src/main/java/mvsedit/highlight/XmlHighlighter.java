package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;

/**
 * XML / HTML: tags, attribute names, attribute values, text, comments
 * ({@code <!-- -->} may span several lines) and entities.
 */
public class XmlHighlighter extends AbstractHighlighter {
  /** HTML-only tags are highlighted the same way; the set only drives the label. */
  private final boolean html;

  public XmlHighlighter() { this(false); }
  public XmlHighlighter(boolean html) { this.html = html; }

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    BlockState st = state == null ? new BlockState() : state;
    int i = 0;
    if (st.inBlockComment) {
      i = continueHtmlComment(line, spans, st);
      if (i < 0) return spans;
    }
    while (i < line.length()) {
      char c = line.charAt(i);
      if (c == '<' && line.startsWith("<!--", i)) {
        i = htmlComment(line, i, spans, st);
        if (i < 0) break;
        continue;
      }
      if (c == '<') {
        i = tag(line, i, spans);
        continue;
      }
      if (c == '&') { // entity: &amp; &#65; ...
        int j = i + 1;
        while (j < line.length() && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == '#')) j++;
        if (j < line.length() && line.charAt(j) == ';' && j > i + 1) {
          spans.add(new Token(i, j - i + 1, TokenKind.ATTR));
          i = j + 1;
          continue;
        }
        i++;
        continue;
      }
      i++;
    }
    return fillGaps(line, spans);
  }

  /** A tag: &lt;name attr="value"&gt; - the name is a SECTION, the attributes ATTR. */
  private int tag(String line, int i, List<Token> out) {
    int j = i + 1;
    boolean closing = j < line.length() && line.charAt(j) == '/';
    if (closing) j++;
    int nameStart = j;
    while (j < line.length() && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == ':'
        || line.charAt(j) == '_' || line.charAt(j) == '-' || line.charAt(j) == '.')) j++;
    if (j > nameStart) out.add(new Token(nameStart, j - nameStart, TokenKind.SECTION));
    while (j < line.length()) {
      char c = line.charAt(j);
      if (c == '>') return j + 1;
      if (c == '/' && j + 1 < line.length() && line.charAt(j + 1) == '>') return j + 2;
      if (c == '"' || c == '\'') {
        int k = j + 1;
        while (k < line.length() && line.charAt(k) != c) k++;
        if (k < line.length()) {
          out.add(new Token(j, k - j + 1, TokenKind.STRING));
          j = k + 1;
          continue;
        }
      }
      if (Character.isLetter(c) || c == '_' || c == ':') {
        int k = j;
        while (k < line.length() && (Character.isLetterOrDigit(line.charAt(k)) || line.charAt(k) == ':'
            || line.charAt(k) == '_' || line.charAt(k) == '-' || line.charAt(k) == '.')) k++;
        out.add(new Token(j, k - j, TokenKind.ATTR)); // attribute name
        j = k;
        continue;
      }
      j++;
    }
    return j;
  }

  /** &lt;!-- ... --&gt; comment, possibly spanning several lines. */
  private int htmlComment(String line, int i, List<Token> out, BlockState st) {
    int close = line.indexOf("-->", i + 4);
    if (close < 0) {
      out.add(new Token(i, line.length() - i, TokenKind.COMMENT));
      st.inBlockComment = true;
      return -1;
    }
    out.add(new Token(i, close + 3 - i, TokenKind.COMMENT));
    st.inBlockComment = false;
    return close + 3;
  }

  private int continueHtmlComment(String line, List<Token> out, BlockState st) {
    int close = line.indexOf("-->");
    if (close < 0) {
      out.add(new Token(0, line.length(), TokenKind.COMMENT));
      return -1;
    }
    out.add(new Token(0, close + 3, TokenKind.COMMENT));
    st.inBlockComment = false;
    return close + 3;
  }
}
