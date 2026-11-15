package mvsedit.view;

import mvsedit.highlight.BlockState;
import mvsedit.highlight.Highlighter;
import mvsedit.highlight.Highlighters;
import mvsedit.highlight.Language;
import mvsedit.highlight.Token;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The lexed rows are cached with the highlighter state of every line: a window
 * in the middle of a big file must not re-lex the lines above it, and an edited
 * line must invalidate everything after it (the state carried from there on
 * changes).
 */
public class HighlightCacheTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  private Set<Integer> need(int... rows) {
    Set<Integer> s = new HashSet<>();
    for (int r : rows) s.add(r);
    return s;
  }

  /** The old path: lex from line 0, carrying the state. */
  private Map<Integer, List<Token>> plain(Buffer b, Language lang, Set<Integer> want, int last) {
    Map<Integer, List<Token>> out = new HashMap<>();
    Highlighter h = Highlighters.forLanguage(lang);
    BlockState st = new BlockState();
    for (int i = 0; i <= last && i < b.size(); i++) {
      List<Token> toks = h.tokens(b.line(i).getText(), st);
      if (want.contains(i)) out.put(i, toks);
    }
    return out;
  }

  private void assertSameTokens(Map<Integer, List<Token>> a, Map<Integer, List<Token>> b) {
    assertEquals(a.keySet(), b.keySet());
    for (Integer k : a.keySet()) {
      List<Token> x = a.get(k), y = b.get(k);
      assertEquals(x.size(), y.size(), "row " + k);
      for (int i = 0; i < x.size(); i++) {
        assertEquals(x.get(i).start, y.get(i).start, "row " + k);
        assertEquals(x.get(i).length, y.get(i).length, "row " + k);
        assertEquals(x.get(i).kind, y.get(i).kind, "row " + k);
      }
    }
  }

  @Test public void theSameTokensAsTheUncachedPath() {
    Buffer b = buf("       IDENTIFICATION DIVISION.",
        "       MOVE 'A' TO B.",
        "       DISPLAY 'X'.");
    HighlightCache c = new HighlightCache();
    assertSameTokens(plain(b, Language.COBOL, need(0, 1, 2), 2),
        c.tokens(b, Language.COBOL, need(0, 1, 2), 2));
  }

  @Test public void theStateChainSurvivesTheCache() {
    // a comment opened on the first line: the rows below are still inside it
    Buffer b = buf("/* opens here", "   still inside", "   and here");
    HighlightCache c = new HighlightCache();
    Map<Integer, List<Token>> t = c.tokens(b, Language.C, need(1, 2), 2);
    for (int row : new int[]{1, 2}) {
      boolean comment = false;
      for (Token tk : t.get(row)) if (tk.kind == mvsedit.highlight.TokenKind.COMMENT) comment = true;
      assertTrue(comment, "row " + row + " must still be inside the comment");
    }
  }

  @Test public void anEditInvalidatesFromThatLine() {
    Buffer b = buf("       MOVE A TO B.", "       MOVE C TO D.", "       MOVE E TO F.");
    HighlightCache c = new HighlightCache();
    c.tokens(b, Language.COBOL, need(0, 1, 2), 2);
    // the middle line becomes a comment: the state after it changes
    b.line(1).setText("      * now a comment");
    assertSameTokens(plain(b, Language.COBOL, need(0, 1, 2), 2),
        c.tokens(b, Language.COBOL, need(0, 1, 2), 2));
  }

  @Test public void anInsertedLineInvalidatesTheCache() {
    Buffer b = buf("       MOVE A TO B.", "       MOVE C TO D.");
    HighlightCache c = new HighlightCache();
    c.tokens(b, Language.COBOL, need(0, 1), 1);
    b.getLines().add(0, new Line("       MOVE Z TO Z."));
    assertSameTokens(plain(b, Language.COBOL, need(0, 1, 2), 2),
        c.tokens(b, Language.COBOL, need(0, 1, 2), 2));
  }

  @Test public void aLanguageChangeClearsTheCache() {
    Buffer b = buf("int main(void) { return 0; }");
    HighlightCache c = new HighlightCache();
    c.tokens(b, Language.C, need(0), 0);
    Map<Integer, List<Token>> java = c.tokens(b, Language.JAVA, need(0), 0);
    assertSameTokens(plain(b, Language.JAVA, need(0), 0), java);
  }

  @Test public void aWindowInTheMiddleOnlyLexesWhatItShows() {
    // the rows above the window are lexed once: the cache keeps their state
    Buffer b = new Buffer();
    for (int i = 0; i < 500; i++) b.getLines().add(new Line("       MOVE A TO B."));
    HighlightCache c = new HighlightCache();
    c.tokens(b, Language.COBOL, need(0, 1), 1);
    assertTrue(c.cachedRows() >= 2);
    // the window in the middle: the chain is taken from the cache
    Map<Integer, List<Token>> t = c.tokens(b, Language.COBOL, need(300, 301), 301);
    assertSameTokens(plain(b, Language.COBOL, need(300, 301), 301), t);
    assertTrue(c.cachedRows() >= 302);
  }

  @Test public void noHighlightingMeansNoTokens() {
    Buffer b = buf("       MOVE A TO B.");
    HighlightCache c = new HighlightCache();
    assertTrue(c.tokens(b, Language.NONE, need(0), 0).isEmpty());
    assertTrue(c.tokens(b, Language.AUTO, need(0), 0).isEmpty());
    assertTrue(c.tokens(b, Language.COBOL, new HashSet<Integer>(), 0).isEmpty());
  }
}
