package mvsedit.highlight;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The C-like languages (C, C++, Java): keywords, strings, comments, numbers. */
public class CLikeHighlighterTest {
  static String textOf(String line, List<Token> toks, TokenKind kind) {
    StringBuilder sb = new StringBuilder();
    for (Token t : toks) if (t.kind == kind) sb.append(line, t.start, t.end()).append('|');
    return sb.toString();
  }
  /** Keyword text as written in the source (case kept): "int|", "return|". */
  static String kwOf(String line, List<Token> toks) {
    return textOf(line, toks, TokenKind.KEYWORD);
  }
  static boolean has(List<Token> toks, TokenKind kind) {
    for (Token t : toks) if (t.kind == kind) return true;
    return false;
  }

  @Test public void cKeywordsAndStrings() {
    CHighlighter h = new CHighlighter();
    String line = "int main(void) { char *s = \"hello\"; return 0; }";
    List<Token> t = h.tokens(line, new BlockState());
    String kw = kwOf(line, t);
    assertTrue(kw.contains("int|"), kw);
    assertTrue(kw.contains("return|"), kw);
    assertTrue(textOf(line, t, TokenKind.STRING).contains("\"hello\"|"));
  }

  @Test public void cLineAndBlockComments() {
    CHighlighter h = new CHighlighter();
    String line = "int x; // trailing comment";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.COMMENT).contains("// trailing comment|"));
    // block comment spanning lines
    BlockState st = new BlockState();
    List<Token> a = h.tokens("/* start", st);
    assertTrue(st.inBlockComment);
    assertTrue(has(a, TokenKind.COMMENT));
    List<Token> b = h.tokens("middle */ int y;", st);
    assertFalse(st.inBlockComment);
    assertTrue(textOf("middle */ int y;", b, TokenKind.COMMENT).contains("middle */|"));
  }

  @Test public void cNumbers() {
    CHighlighter h = new CHighlighter();
    String line = "int a = 42; int b = 0xFF; int c = 3.14; int d = 1e-5;";
    List<Token> t = h.tokens(line, new BlockState());
    String num = textOf(line, t, TokenKind.NUMBER);
    assertTrue(num.contains("42|"), num);
    assertTrue(num.contains("0xFF|"), num);
    assertTrue(num.contains("3.14|"), num);
    assertTrue(num.contains("1e-5|"), num);
  }

  @Test public void cPreprocessorDirective() {
    CHighlighter h = new CHighlighter();
    String line = "#include <stdio.h>";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.SECTION).contains("#include|"));
    // a '#' in the middle of a line is not a directive
    String mid = "int a = 1; // #include";
    assertFalse(has(h.tokens(mid, new BlockState()), TokenKind.SECTION));
  }

  @Test public void cEscapesInStrings() {
    CHighlighter h = new CHighlighter();
    String line = "char c = 'a'; char d = '\\n'; char e = '\\'';";
    List<Token> t = h.tokens(line, new BlockState());
    String s = textOf(line, t, TokenKind.STRING);
    assertTrue(s.contains("'a'|"), s);
    assertTrue(s.contains("'\\n'|"), s);
    assertTrue(s.contains("'\\''|"), s);
  }

  @Test public void javaKeywordsAndAnnotations() {
    JavaHighlighter h = new JavaHighlighter();
    String line = "@Override public void run() { return; }";
    List<Token> t = h.tokens(line, new BlockState());
    String kw = kwOf(line, t);
    assertTrue(kw.contains("public|"), kw);
    assertTrue(kw.contains("void|"), kw);
    assertTrue(kw.contains("return|"), kw);
    assertTrue(textOf(line, t, TokenKind.VAR).contains("@Override|"));
  }

  @Test public void javaStringAndCharLiterals() {
    JavaHighlighter h = new JavaHighlighter();
    String line = "String s = \"a\\\"b\"; char c = 'x';";
    List<Token> t = h.tokens(line, new BlockState());
    String s = textOf(line, t, TokenKind.STRING);
    assertTrue(s.contains("\"a\\\"b\"|"), s);
    assertTrue(s.contains("'x'|"), s);
  }

  @Test public void javaBlockCommentSpansLines() {
    JavaHighlighter h = new JavaHighlighter();
    BlockState st = new BlockState();
    h.tokens("/* one", st);
    assertTrue(st.inBlockComment);
    List<Token> t = h.tokens("two */ int x;", st);
    assertFalse(st.inBlockComment);
    assertTrue(textOf("two */ int x;", t, TokenKind.COMMENT).contains("two */|"));
  }

  @Test public void emptyLineIsPlain() {
    assertTrue(new CHighlighter().tokens("", new BlockState()).isEmpty());
    assertTrue(new CHighlighter().tokens(null, new BlockState()).isEmpty());
  }
}
