package mvsedit.highlight;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Markup and data languages: XML, HTML, YAML, JSON, SQL, Bash, Batch, Properties. */
public class ScriptHighlighterTest {
  static String textOf(String line, List<Token> toks, TokenKind kind) {
    StringBuilder sb = new StringBuilder();
    for (Token t : toks) if (t.kind == kind) sb.append(line, t.start, t.end()).append('|');
    return sb.toString();
  }
  static boolean has(List<Token> toks, TokenKind kind) {
    for (Token t : toks) if (t.kind == kind) return true;
    return false;
  }

  // ---- XML / HTML ----
  @Test public void xmlTagsAttributesAndValues() {
    XmlHighlighter h = new XmlHighlighter();
    String line = "<note id=\"1\">text</note>";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.SECTION).contains("note|"));
    assertTrue(textOf(line, t, TokenKind.ATTR).contains("id|"));
    assertTrue(textOf(line, t, TokenKind.STRING).contains("\"1\"|"));
  }

  @Test public void xmlCommentSpansLines() {
    XmlHighlighter h = new XmlHighlighter();
    BlockState st = new BlockState();
    h.tokens("<!-- start", st);
    assertTrue(st.inBlockComment);
    List<Token> t = h.tokens("end --> <a/>", st);
    assertFalse(st.inBlockComment);
    assertTrue(textOf("end --> <a/>", t, TokenKind.COMMENT).contains("end -->|"));
  }

  @Test public void htmlUsesTheSameRules() {
    XmlHighlighter h = new XmlHighlighter(true);
    String line = "<html lang=\"it\">";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.SECTION).contains("html|"));
    assertTrue(textOf(line, t, TokenKind.ATTR).contains("lang|"));
  }

  // ---- YAML ----
  @Test public void yamlKeysValuesAndComments() {
    YamlHighlighter h = new YamlHighlighter();
    String line = "name: mvsedit  # the editor";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.VAR).contains("name|"));
    assertTrue(textOf(line, t, TokenKind.COMMENT).contains("# the editor|"));
    // a colon inside a value is not a key separator
    String url = "url: http://host/path";
    List<Token> u = h.tokens(url, new BlockState());
    assertTrue(textOf(url, u, TokenKind.VAR).contains("url|"));
  }

  @Test public void yamlSequenceDash() {
    YamlHighlighter h = new YamlHighlighter();
    String line = "- first item";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.ATTR).contains("-"));
  }

  // ---- JSON ----
  @Test public void jsonKeysValuesAndLiterals() {
    JsonHighlighter h = new JsonHighlighter();
    String line = "{\"name\": \"mvsedit\", \"n\": 42, \"ok\": true}";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.VAR).contains("\"name\"|"));
    assertTrue(textOf(line, t, TokenKind.STRING).contains("\"mvsedit\"|"));
    assertTrue(textOf(line, t, TokenKind.NUMBER).contains("42|"));
    assertTrue(textOf(line, t, TokenKind.KEYWORD).contains("true|"));
  }

  // ---- SQL ----
  @Test public void sqlKeywordsStringsAndComments() {
    SqlHighlighter h = new SqlHighlighter();
    String line = "SELECT * FROM t WHERE a = 'x' -- note";
    List<Token> t = h.tokens(line, new BlockState());
    String kw = textOf(line, t, TokenKind.KEYWORD);
    assertTrue(kw.contains("SELECT|"), kw);
    assertTrue(kw.contains("FROM|"), kw);
    assertTrue(kw.contains("WHERE|"), kw);
    assertTrue(textOf(line, t, TokenKind.STRING).contains("'x'|"));
    assertTrue(textOf(line, t, TokenKind.COMMENT).contains("-- note|"));
  }

  @Test public void sqlBlockCommentSpansLines() {
    SqlHighlighter h = new SqlHighlighter();
    BlockState st = new BlockState();
    h.tokens("/* start", st);
    assertTrue(st.inBlockComment);
    List<Token> t = h.tokens("end */ SELECT 1", st);
    assertFalse(st.inBlockComment);
    assertTrue(has(t, TokenKind.COMMENT));
    assertTrue(textOf("end */ SELECT 1", t, TokenKind.KEYWORD).contains("SELECT|"));
  }

  // ---- Bash ----
  @Test public void bashVariablesKeywordsAndComments() {
    BashHighlighter h = new BashHighlighter();
    String line = "if [ -f $FILE ]; then echo \"done\" # comment";
    List<Token> t = h.tokens(line, new BlockState());
    String kw = textOf(line, t, TokenKind.KEYWORD);
    assertTrue(kw.contains("if|"), kw);
    assertTrue(kw.contains("then|"), kw);
    assertTrue(textOf(line, t, TokenKind.VAR).contains("$FILE|"));
    assertTrue(textOf(line, t, TokenKind.STRING).contains("\"done\"|"));
    assertTrue(textOf(line, t, TokenKind.COMMENT).contains("# comment|"));
  }

  @Test public void bashBracedVariable() {
    BashHighlighter h = new BashHighlighter();
    String line = "cp ${SOURCE} /tmp/x";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.VAR).contains("${SOURCE}|"));
  }

  // ---- Batch ----
  @Test public void batchRemCommentVariables() {
    BatchHighlighter h = new BatchHighlighter();
    String line = "REM a comment";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.COMMENT).contains("REM a comment|"));
    String v = "SET PATH=%ROOT%\\bin";
    List<Token> vt = h.tokens(v, new BlockState());
    assertTrue(textOf(v, vt, TokenKind.VAR).contains("%ROOT%|"));
  }

  @Test public void batchForVariable() {
    BatchHighlighter h = new BatchHighlighter();
    String line = "for %%f in (*.txt) do @echo %%f";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.VAR).contains("%%f|"));
  }

  // ---- JCL ----
  @Test public void jclNameFieldOperatorAndOperands() {
    JclHighlighter h = new JclHighlighter();
    String line = "//STEP1  EXEC PGM=IEFBR14,DSN='X.Y'";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.SECTION).contains("//STEP1|"));
    assertTrue(textOf(line, t, TokenKind.KEYWORD).contains("EXEC|"));
    assertTrue(textOf(line, t, TokenKind.ATTR).contains("PGM|"), textOf(line, t, TokenKind.ATTR));
    assertTrue(textOf(line, t, TokenKind.STRING).contains("'X.Y'|"));
  }

  /**
   * Regressione: il ramo dei nomi accettava {@code $} e {@code @} come
   * <b>primo</b> carattere ma non come continuazione, quindi il tokenizer non
   * avanzava: un js/css minimizzato (pieno di {@code $} nei template literal)
   * lo mandava in ciclo infinito.
   */
  @Test public void jclAdvancesOnDollarAndAt() {
    JclHighlighter h = new JclHighlighter();
    for (String s : new String[] { "a${b}", "x@y", "$", "@", "//A$B EXEC PGM='X'" }) {
      assertNotNull(h.tokens(s, new BlockState()), s);
    }
    List<Token> t = h.tokens("//A$B EXEC PGM='X'", new BlockState());
    assertTrue(textOf("//A$B EXEC PGM='X'", t, TokenKind.SECTION).contains("//A$B|"));
  }

  // ---- Properties ----
  @Test public void propertiesKeyValueAndComment() {
    PropertiesHighlighter h = new PropertiesHighlighter();
    String line = "server.port = 8080";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.VAR).contains("server.port|"), textOf(line, t, TokenKind.VAR));
    assertTrue(textOf(line, t, TokenKind.STRING).contains("8080|"), textOf(line, t, TokenKind.STRING));
    String c = "# a comment";
    List<Token> ct = h.tokens(c, new BlockState());
    assertTrue(textOf(c, ct, TokenKind.COMMENT).contains("# a comment|"));
  }
}
