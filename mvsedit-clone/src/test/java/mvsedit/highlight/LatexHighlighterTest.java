package mvsedit.highlight;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Il lexer LaTeX: comandi, ambienti, commenti, matematica (anche su piu'
 * righe), verbatim e numeri. Headless, nessuna libreria esterna.
 */
public class LatexHighlighterTest {

  private static String textOf(String line, List<Token> toks, TokenKind kind) {
    StringBuilder sb = new StringBuilder();
    for (Token t : toks) if (t.kind == kind) sb.append(line, t.start, t.end()).append('|');
    return sb.toString();
  }

  /** Lessa la riga e controlla l'invariante: spans ordinati e dentro la riga. */
  private static List<Token> lex(String line, BlockState st) {
    List<Token> t = new LatexHighlighter().tokens(line, st);
    int last = 0;
    for (Token k : t) {
      assertTrue(k.start >= last, "spans non ordinati (" + line + "): " + t);
      assertTrue(k.end() <= line.length(), "span oltre la riga (" + line + "): " + t);
      last = k.start;
    }
    return t;
  }

  @Test public void commentRunsToEndOfLine() {
    String line = "testo % una nota \\section{x}";
    List<Token> t = lex(line, new BlockState());
    assertEquals("% una nota \\section{x}|", textOf(line, t, TokenKind.COMMENT));
    assertEquals("", textOf(line, t, TokenKind.KEYWORD));
  }

  @Test public void escapedPercentIsACommandNotAComment() {
    String line = "il 50\\% di 100";
    List<Token> t = lex(line, new BlockState());
    assertEquals("", textOf(line, t, TokenKind.COMMENT));
    assertTrue(textOf(line, t, TokenKind.KEYWORD).contains("\\%|"));
    assertEquals("50|100|", textOf(line, t, TokenKind.NUMBER));
  }

  @Test public void commandsAreKeywords() {
    String line = "\\section{Intro} e \\\\";
    List<Token> t = lex(line, new BlockState());
    assertEquals("\\section|\\\\|", textOf(line, t, TokenKind.KEYWORD));
    // l'argomento non e' un ambiente: restano solo le graffe come attributo
    assertEquals("", textOf(line, t, TokenKind.SECTION));
    assertEquals("{|}|", textOf(line, t, TokenKind.ATTR));
  }

  @Test public void environmentNameIsASection() {
    String line = "\\begin{figure}[h]";
    List<Token> t = lex(line, new BlockState());
    assertEquals("figure|", textOf(line, t, TokenKind.SECTION));
    assertEquals("\\begin|", textOf(line, t, TokenKind.KEYWORD));
  }

  @Test public void inlineMathIsAVariableSpan() {
    String line = "sia $x^2 + \\alpha$ il valore";
    List<Token> t = lex(line, new BlockState());
    assertEquals("x^2 + \\alpha|", textOf(line, t, TokenKind.VAR));
    assertEquals("$|$|", textOf(line, t, TokenKind.KEYWORD));
  }

  @Test public void parenMathAndBracketMath() {
    BlockState st = new BlockState();
    String inl = "a \\(x+y\\) b";
    List<Token> t = lex(inl, st);
    assertEquals("x+y|", textOf(inl, t, TokenKind.VAR));
    assertEquals("\\(|\\)|", textOf(inl, t, TokenKind.KEYWORD));

    String disp = "\\[ a = b \\] dopo";
    t = lex(disp, st);
    assertEquals(" a = b |", textOf(disp, t, TokenKind.VAR));
    assertEquals("\\[|\\]|", textOf(disp, t, TokenKind.KEYWORD));
    assertEquals(0, st.mathMode, "la matematica chiusa sulla riga non resta aperta");
  }

  @Test public void displayMathContinuesOnTheNextLines() {
    BlockState st = new BlockState();
    assertEquals("", textOf("$$", lex("$$", st), TokenKind.VAR));
    assertEquals(1, st.mathMode);
    assertEquals("a + b|", textOf("a + b", lex("a + b", st), TokenKind.VAR));
    assertEquals(1, st.mathMode);
    String close = "c$$ resta";
    List<Token> t = lex(close, st);
    assertEquals("c|", textOf(close, t, TokenKind.VAR));
    assertEquals("$$|", textOf(close, t, TokenKind.KEYWORD));
    assertEquals(0, st.mathMode);
  }

  @Test public void mathEnvironmentSpansLines() {
    BlockState st = new BlockState();
    List<Token> t = lex("\\begin{align}", st);
    assertEquals("align|", textOf("\\begin{align}", t, TokenKind.SECTION));
    assertEquals(3, st.mathMode);

    String body = "x &= y \\\\";
    t = lex(body, st);
    assertEquals("x &= y \\\\|", textOf(body, t, TokenKind.VAR));

    String end = "\\end{align}";
    t = lex(end, st);
    assertEquals("align|", textOf(end, t, TokenKind.SECTION));
    assertEquals("\\end|", textOf(end, t, TokenKind.KEYWORD));
    assertEquals(0, st.mathMode);
  }

  @Test public void aCommentInsideDisplayMathKeepsTheMathOpen() {
    BlockState st = new BlockState();
    lex("\\begin{equation}", st);
    String line = "% nota dentro la formula";
    List<Token> t = lex(line, st);
    assertEquals("% nota dentro la formula|", textOf(line, t, TokenKind.COMMENT));
    assertEquals(3, st.mathMode, "il commento non chiude la matematica");
  }

  @Test public void verbKeepsItsBodyLiteral() {
    String line = "\\verb|a%b{c}| fine";
    List<Token> t = lex(line, new BlockState());
    assertEquals("a%b{c}|", textOf(line, t, TokenKind.STRING));
    assertEquals("", textOf(line, t, TokenKind.COMMENT));
    assertEquals("\\verb|", textOf(line, t, TokenKind.KEYWORD));
  }

  @Test public void verbatimEnvironmentSpansLines() {
    BlockState st = new BlockState();
    lex("\\begin{verbatim}", st);
    assertTrue(st.inVerbatim);

    String code = "printf(\"%d\\n\", x); % non un commento";
    List<Token> t = lex(code, st);
    assertEquals(code + "|", textOf(code, t, TokenKind.STRING));
    assertEquals("", textOf(code, t, TokenKind.COMMENT));
    assertTrue(st.inVerbatim);

    String end = "\\end{verbatim}";
    t = lex(end, st);
    assertFalse(st.inVerbatim);
    assertEquals("", textOf(end, t, TokenKind.STRING));
    assertEquals("verbatim|", textOf(end, t, TokenKind.SECTION));
  }

  @Test public void bracesBracketsAndNumbers() {
    String line = "\\vspace{1.5cm}[x]";
    List<Token> t = lex(line, new BlockState());
    assertEquals("1.5|", textOf(line, t, TokenKind.NUMBER));
    assertEquals("{|}|[|]|", textOf(line, t, TokenKind.ATTR));
    assertEquals("\\vspace|", textOf(line, t, TokenKind.KEYWORD));
  }

  @Test public void oddInputNeverThrows() {
    for (String s : new String[] { "\\", "\\begin{", "\\begin{align", "$", "$$", "$$ x",
        "\\verb", "\\verb|", "\\( x", "%", "\\%", "\\[", "}{][&" }) {
      assertNotNull(new LatexHighlighter().tokens(s, new BlockState()), s);
    }
  }

  @Test public void theEmptyLineLeavesTheStateAlone() {
    BlockState st = new BlockState();
    st.mathMode = 1;
    assertTrue(new LatexHighlighter().tokens("", st).isEmpty());
    assertEquals(1, st.mathMode);
    assertTrue(new LatexHighlighter().tokens(null, null).isEmpty());
  }

  @Test public void detectionByExtensionAndContent() {
    assertEquals(Language.LATEX, LanguageDetect.fromFileName("paper.tex"));
    assertEquals(Language.LATEX, LanguageDetect.fromFileName("stile.sty"));
    assertEquals(Language.LATEX, LanguageDetect.fromFileName("classe.cls"));
    Buffer b = new Buffer();
    b.getLines().add(new Line("% commento"));
    b.getLines().add(new Line("\\documentclass[12pt]{article}"));
    assertEquals(Language.LATEX, LanguageDetect.fromContent(b));
    Buffer doc = new Buffer();
    doc.getLines().add(new Line("\\begin{document}"));
    assertEquals(Language.LATEX, LanguageDetect.fromContent(doc));
  }

  @Test public void labelAndAliases() {
    assertEquals("LaTeX", Language.LATEX.label());
    assertEquals(Language.LATEX, Language.fromLabel("LaTeX"));
    assertEquals(Language.LATEX, Language.fromLabel("LATEX"));
    assertEquals(Language.LATEX, Language.fromLabel("TEX"));
    assertEquals(Language.LATEX, Language.fromLabel("tex"));
    assertNotNull(Highlighters.forLanguage(Language.LATEX));
  }
}
