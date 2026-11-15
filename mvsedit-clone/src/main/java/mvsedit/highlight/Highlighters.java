package mvsedit.highlight;

import java.util.Collections;
import java.util.List;

/** Factory + viewport clipping. */
public final class Highlighters {
  private Highlighters() {}

  private static final Highlighter NONE = (line, state) -> Collections.emptyList();

  public static Highlighter forLanguage(Language lang) {
    if (lang == null) return NONE;
    switch (lang) {
      case COBOL: return new CobolHighlighter();
      case BMS: return new BmsHighlighter();
      case JCL: return new JclHighlighter();
      case REXX: return new RexxHighlighter();
      case ISPF_PANEL: return new PanelHighlighter();
      case C: return new CHighlighter();
      case JAVA: return new JavaHighlighter();
      case XML: return new XmlHighlighter(false);
      case HTML: return new XmlHighlighter(true);
      case YAML: return new YamlHighlighter();
      case SQL: return new SqlHighlighter();
      case BASH: return new BashHighlighter();
      case BATCH: return new BatchHighlighter();
      case JSON: return new JsonHighlighter();
      case PROPERTIES: return new PropertiesHighlighter();
      case CSS: return new CssHighlighter();
      case JAVASCRIPT: return new JavaScriptHighlighter();
      case TYPESCRIPT: return new TypeScriptHighlighter();
      case LATEX: return new LatexHighlighter();
      default: return NONE;
    }
  }

  /**
   * Clip token spans to the visible {@code [left, left+width)} window.
   *
   * <p>The token list of a line is in start order and a record can be huge: a
   * minified js/css bundle is one line of a few million characters and the
   * highlighter returns hundreds of thousands of tokens (437k on a 2 MB
   * bundle). Scanning the whole list here would run on <b>every repaint</b>
   * (9.6 ms per painted row, measured) while the window shows 72 columns. The
   * list being sorted, the first candidate is found by binary search and only
   * the tokens that really touch the window are copied: O(log n + visible).
   */
  public static List<Token> clip(List<Token> tokens, int left, int width) {
    java.util.ArrayList<Token> out = new java.util.ArrayList<>();
    if (tokens == null || width <= 0) return out;
    int n = tokens.size();
    int end = left + width;

    // first token that starts at/after the window: everything before it is a
    // candidate only if it is long enough to reach into the window
    int lo = 0, hi = n;
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      if (tokens.get(mid).start < left) lo = mid + 1; else hi = mid;
    }
    // a token starting before the window still overlaps it when it ends after
    // it (typically none; a long tag/string crossing the left edge is the case)
    int from = lo;
    while (from > 0 && tokens.get(from - 1).end() > left) from--;

    for (int i = from; i < n; i++) {
      Token t = tokens.get(i);
      if (t.start >= end) break; // sorted: the rest of the list is off screen
      if (t.end() <= left) continue;
      int s = Math.max(t.start, left);
      out.add(new Token(s, Math.min(t.end(), end) - s, t.kind));
    }
    return out;
  }
}
