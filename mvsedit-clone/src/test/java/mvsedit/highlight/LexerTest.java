package mvsedit.highlight;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class LexerTest {
  static String textOf(String line, List<Token> toks, TokenKind kind) {
    StringBuilder sb = new StringBuilder();
    for (Token t : toks) if (t.kind == kind) sb.append(line, t.start, t.end()).append('|');
    return sb.toString();
  }
  static boolean hasKind(List<Token> toks, TokenKind kind) {
    for (Token t : toks) if (t.kind == kind) return true;
    return false;
  }

  @Test public void cobolBasics() {
    CobolHighlighter h = new CobolHighlighter();
    List<Token> t = h.tokens("       IDENTIFICATION DIVISION.", new BlockState());
    assertTrue(textOf("       IDENTIFICATION DIVISION.", t, TokenKind.KEYWORD).contains("IDENTIFICATION|"));
    List<Token> c7 = h.tokens("000001* comment line", new BlockState());
    assertEquals(2, c7.size());
    assertEquals(TokenKind.SEQ, c7.get(0).kind); // sequence area stays yellow
    assertEquals(TokenKind.COMMENT, c7.get(1).kind); // col-7 comments are cyan
    List<Token> fl = h.tokens("       MOVE 'ABC' TO X *> trailing", new BlockState());
    assertTrue(hasKind(fl, TokenKind.STRING));
    assertTrue(hasKind(fl, TokenKind.COMMENT)); // floating comment recognized (cyan)
    assertTrue(hasKind(fl, TokenKind.KEYWORD));
    // lowercase still matches (case-insensitive)
    assertTrue(hasKind(h.tokens("       move 12 to x.", new BlockState()), TokenKind.KEYWORD));
  }

  @Test public void bmsBasics() {
    BmsHighlighter h = new BmsHighlighter();
    List<Token> c = h.tokens("* comment", new BlockState());
    assertEquals(TokenKind.COMMENT, c.get(0).kind);
    List<Token> m = h.tokens("FIELD  DFHMDI POS=(1,1),LENGTH=5,ATTRB=PROT", new BlockState());
    assertTrue(textOf("FIELD  DFHMDI POS=(1,1),LENGTH=5,ATTRB=PROT", m, TokenKind.KEYWORD).contains("DFHMDI|"));
    assertTrue(textOf("FIELD  DFHMDI POS=(1,1),LENGTH=5,ATTRB=PROT", m, TokenKind.KEYWORD).contains("LENGTH|"));
    assertTrue(hasKind(m, TokenKind.NUMBER));
  }

  @Test public void rexxBlockComment() {
    RexxHighlighter h = new RexxHighlighter();
    BlockState st = new BlockState();
    List<Token> l1 = h.tokens("/* REXX start", st);
    assertTrue(st.inBlockComment);
    assertTrue(hasKind(l1, TokenKind.COMMENT));
    List<Token> l2 = h.tokens("still comment", st);
    assertEquals(TokenKind.COMMENT, l2.get(0).kind);
    List<Token> l3 = h.tokens("end */ SAY 'hi'", st);
    assertFalse(st.inBlockComment);
    assertTrue(hasKind(l3, TokenKind.KEYWORD));
    assertTrue(hasKind(l3, TokenKind.STRING));
  }

  @Test public void panelBasics() {
    PanelHighlighter h = new PanelHighlighter();
    List<Token> s = h.tokens(")BODY", new BlockState());
    assertEquals(TokenKind.SECTION, s.get(0).kind);
    List<Token> v = h.tokens("  %CMD...+ &MYVAR _input", new BlockState());
    assertTrue(hasKind(v, TokenKind.ATTR));
    assertTrue(hasKind(v, TokenKind.VAR));
  }

  @Test public void clip() {
    CobolHighlighter h = new CobolHighlighter();
    String line = "       MOVE 12 TO X.";
    List<Token> toks = h.tokens(line, new BlockState());
    List<Token> cl = Highlighters.clip(toks, 7, 4); // "MOVE"
    assertFalse(cl.isEmpty());
    for (Token t : cl) { assertTrue(t.start >= 7 && t.end() <= 11); }
  }
}
