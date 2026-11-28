package mvsedit.highlight;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The JCL, CSS, JavaScript and TypeScript lexers. */
public class WebLanguageTest {

  static String textOf(String line, List<Token> toks, TokenKind kind) {
    StringBuilder sb = new StringBuilder();
    for (Token t : toks) if (t.kind == kind) sb.append(line, t.start, t.end()).append('|');
    return sb.toString();
  }

  // ---- JCL ----

  @Test public void jclNameFieldOperatorAndOperands() {
    JclHighlighter h = new JclHighlighter();
    String line = "//STEP1   EXEC PGM=IEFBR14,PARM='X'";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.SECTION).contains("//STEP1|"), textOf(line, t, TokenKind.SECTION));
    assertTrue(textOf(line, t, TokenKind.KEYWORD).contains("EXEC|"), textOf(line, t, TokenKind.KEYWORD));
    assertTrue(textOf(line, t, TokenKind.ATTR).contains("PGM|"), textOf(line, t, TokenKind.ATTR));
    assertTrue(textOf(line, t, TokenKind.STRING).contains("'X'|"), textOf(line, t, TokenKind.STRING));
  }

  @Test public void jclJobStatement() {
    JclHighlighter h = new JclHighlighter();
    String line = "//JOB1    JOB (ACCT),'NAME',CLASS=A";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.KEYWORD).contains("JOB|"), textOf(line, t, TokenKind.KEYWORD));
    assertTrue(textOf(line, t, TokenKind.ATTR).contains("CLASS|"), textOf(line, t, TokenKind.ATTR));
    assertTrue(textOf(line, t, TokenKind.STRING).contains("'NAME'|"), textOf(line, t, TokenKind.STRING));
  }

  @Test public void jclCommentLine() {
    JclHighlighter h = new JclHighlighter();
    String line = "//* a comment";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.COMMENT).contains("//* a comment|"), textOf(line, t, TokenKind.COMMENT));
  }

  @Test public void jclBlockCommentSpansLines() {
    JclHighlighter h = new JclHighlighter();
    BlockState st = new BlockState();
    h.tokens("/* start", st);
    assertTrue(st.inBlockComment);
    List<Token> t = h.tokens("end */ //JOB1 JOB", st);
    assertFalse(st.inBlockComment);
    assertTrue(textOf("end */ //JOB1 JOB", t, TokenKind.COMMENT).contains("end */|"));
  }

  @Test public void jclContinuationLineHasNoNameField() {
    JclHighlighter h = new JclHighlighter();
    String line = "         PARM2='Y'";
    List<Token> t = h.tokens(line, new BlockState());
    assertEquals("", textOf(line, t, TokenKind.SECTION));
    assertTrue(textOf(line, t, TokenKind.ATTR).contains("PARM2|"));
  }

  // ---- CSS ----

  @Test public void cssSelectorAndProperty() {
    CssHighlighter h = new CssHighlighter();
    String line = "body { color: red; }";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.SECTION).contains("body|"), textOf(line, t, TokenKind.SECTION));
    assertTrue(textOf(line, t, TokenKind.VAR).contains("color|"), textOf(line, t, TokenKind.VAR));
  }

  @Test public void cssAtRuleAndComment() {
    CssHighlighter h = new CssHighlighter();
    String line = "@media screen { /* a note */ }";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.KEYWORD).contains("@media|"), textOf(line, t, TokenKind.KEYWORD));
    assertTrue(textOf(line, t, TokenKind.COMMENT).contains("/* a note */|"), textOf(line, t, TokenKind.COMMENT));
  }

  @Test public void cssBlockStateIsCarriedToTheNextLine() {
    CssHighlighter h = new CssHighlighter();
    BlockState st = new BlockState();
    h.tokens("body {", st);
    assertTrue(st.inCssBlock);
    String line = "  color: red;";
    List<Token> t = h.tokens(line, st);
    assertTrue(textOf(line, t, TokenKind.VAR).contains("color|"), textOf(line, t, TokenKind.VAR));
    h.tokens("}", st);
    assertFalse(st.inCssBlock);
  }

  @Test public void cssNumbersAndColors() {
    CssHighlighter h = new CssHighlighter();
    String line = "p { width: 12px; color: #fff; }";
    List<Token> t = h.tokens(line, new BlockState());
    String n = textOf(line, t, TokenKind.NUMBER);
    assertTrue(n.contains("12px|"), n);
    assertTrue(n.contains("#fff|"), n);
  }

  @Test public void cssPseudoClassIsNotAProperty() {
    CssHighlighter h = new CssHighlighter();
    String line = "a:hover { color: red; }";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.VAR).contains("color|"), textOf(line, t, TokenKind.VAR));
    assertFalse(textOf(line, t, TokenKind.VAR).contains("hover|"), textOf(line, t, TokenKind.VAR));
  }

  // ---- JavaScript ----

  @Test public void jsKeywordsStringsAndComments() {
    JavaScriptHighlighter h = new JavaScriptHighlighter();
    String line = "const x = 'hi'; // note";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.KEYWORD).contains("const|"), textOf(line, t, TokenKind.KEYWORD));
    assertTrue(textOf(line, t, TokenKind.STRING).contains("'hi'|"), textOf(line, t, TokenKind.STRING));
    assertTrue(textOf(line, t, TokenKind.COMMENT).contains("// note|"), textOf(line, t, TokenKind.COMMENT));
  }

  @Test public void jsBlockCommentSpansLines() {
    JavaScriptHighlighter h = new JavaScriptHighlighter();
    BlockState st = new BlockState();
    h.tokens("/* start", st);
    assertTrue(st.inBlockComment);
    h.tokens("end */", st);
    assertFalse(st.inBlockComment);
  }

  @Test public void jsTemplateLiteralSpansLines() {
    JavaScriptHighlighter h = new JavaScriptHighlighter();
    BlockState st = new BlockState();
    h.tokens("const s = `start", st);
    assertTrue(st.inTemplate);
    String line = "end`;";
    List<Token> t = h.tokens(line, st);
    assertFalse(st.inTemplate);
    assertTrue(textOf(line, t, TokenKind.STRING).contains("end`|"), textOf(line, t, TokenKind.STRING));
  }

  @Test public void jsNumbers() {
    JavaScriptHighlighter h = new JavaScriptHighlighter();
    String line = "let n = 0xFF; let m = 1.5;";
    List<Token> t = h.tokens(line, new BlockState());
    String n = textOf(line, t, TokenKind.NUMBER);
    assertTrue(n.contains("0xFF|"), n);
    assertTrue(n.contains("1.5|"), n);
  }

  // ---- TypeScript ----

  @Test public void tsTypesAndKeywords() {
    TypeScriptHighlighter h = new TypeScriptHighlighter();
    String line = "interface User { name: string; }";
    List<Token> t = h.tokens(line, new BlockState());
    String kw = textOf(line, t, TokenKind.KEYWORD);
    assertTrue(kw.contains("interface|"), kw);
    assertTrue(kw.contains("string|"), kw);
  }

  @Test public void tsKeepsTheJavascriptKeywords() {
    TypeScriptHighlighter h = new TypeScriptHighlighter();
    String line = "const f = async (x: number): Promise<void> => {}";
    List<Token> t = h.tokens(line, new BlockState());
    String kw = textOf(line, t, TokenKind.KEYWORD);
    assertTrue(kw.contains("const|"), kw);
    assertTrue(kw.contains("async|"), kw);
    assertTrue(kw.contains("number|"), kw);
  }

  @Test public void theFactoryKnowsTheNewLanguages() {
    assertNotNull(Highlighters.forLanguage(Language.JCL));
    assertNotNull(Highlighters.forLanguage(Language.CSS));
    assertNotNull(Highlighters.forLanguage(Language.JAVASCRIPT));
    assertNotNull(Highlighters.forLanguage(Language.TYPESCRIPT));
    // and they really highlight something
    List<Token> t = Highlighters.forLanguage(Language.CSS).tokens("a { b: c; }", new BlockState());
    assertFalse(t.isEmpty());
  }
}
