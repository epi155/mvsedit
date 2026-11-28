package mvsedit.highlight;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ritaglio dei token alla finestra visibile ({@link Highlighters#clip}).
 *
 * <p>Il caso che conta e' la riga lunghissima di un js/css minimizzato: un
 * bundle da 2 MB e' UNA riga da 437.000 token. Il ritaglio deve copiare solo i
 * token che toccano le ~72 colonne visibili (O(log n + visibili)), non
 * scorrerli tutti a ogni repaint.
 */
public class HighlighterClipTest {
  private static List<Token> toks(Token... t) { return Arrays.asList(t); }

  @Test public void degenerateInput() {
    assertTrue(Highlighters.clip(null, 0, 10).isEmpty());
    assertTrue(Highlighters.clip(toks(), 0, 10).isEmpty());
    assertTrue(Highlighters.clip(toks(new Token(0, 5, TokenKind.KEYWORD)), 0, 0).isEmpty());
    assertTrue(Highlighters.clip(toks(new Token(0, 5, TokenKind.KEYWORD)), 0, -3).isEmpty());
    // finestra oltre la fine della riga
    assertTrue(Highlighters.clip(toks(new Token(0, 5, TokenKind.KEYWORD)), 100, 10).isEmpty());
  }

  @Test public void clipsToTheWindowAndDropsWhatIsOutside() {
    List<Token> all = toks(
        new Token(0, 5, TokenKind.KEYWORD),   // 0..5  prima della finestra
        new Token(6, 4, TokenKind.STRING),    // 6..10 a cavallo del bordo sinistro
        new Token(12, 6, TokenKind.NUMBER),   // 12..18 dentro
        new Token(18, 4, TokenKind.VAR),      // 18..22 a cavallo del bordo destro
        new Token(20, 2, TokenKind.COMMENT)); // 20..22 dopo la finestra
    List<Token> c = Highlighters.clip(all, 8, 12); // [8, 20)
    assertEquals(3, c.size(), c.toString());
    assertEquals(8, c.get(0).start);       // tagliato a sinistra
    assertEquals(2, c.get(0).length);
    assertEquals(TokenKind.STRING, c.get(0).kind);
    assertEquals(12, c.get(1).start);      // intatto
    assertEquals(6, c.get(1).length);
    assertEquals(18, c.get(2).start);      // tagliato a destra
    assertEquals(2, c.get(2).length);
  }

  @Test public void theEdgesBelongToTheNextWindow() {
    List<Token> all = toks(new Token(5, 5, TokenKind.VAR), new Token(10, 5, TokenKind.VAR));
    // un token che finisce esattamente a sinistra e' fuori
    List<Token> c = Highlighters.clip(all, 10, 10);
    assertEquals(1, c.size());
    assertEquals(10, c.get(0).start);
    // uno che comincia esattamente a destra e' fuori
    List<Token> d = Highlighters.clip(all, 0, 10);
    assertEquals(1, d.size());
    assertEquals(5, d.get(0).start);
  }

  /** La ricerca binaria deve trovare la finestra in fondo a una lista enorme. */
  @Test public void findsTheWindowInALongTokenList() {
    List<Token> all = new ArrayList<>();
    for (int i = 0; i < 200_000; i++) all.add(new Token(i * 2, 1, TokenKind.VAR));
    List<Token> c = Highlighters.clip(all, 399_000, 10);
    assertEquals(5, c.size(), c.toString());
    assertEquals(399_000, c.get(0).start);
    assertEquals(399_008, c.get(4).start);
  }

  /** Un token lungo che copre la finestra non deve sparire (bordo sinistro). */
  @Test public void aLongTokenCoveringTheWindowIsKept() {
    List<Token> all = toks(
        new Token(0, 1_000_000, TokenKind.COMMENT),
        new Token(1_000_000, 5, TokenKind.VAR));
    List<Token> c = Highlighters.clip(all, 500_000, 72);
    assertEquals(1, c.size());
    assertEquals(500_000, c.get(0).start);
    assertEquals(72, c.get(0).length);
    assertEquals(TokenKind.COMMENT, c.get(0).kind);
  }
}
