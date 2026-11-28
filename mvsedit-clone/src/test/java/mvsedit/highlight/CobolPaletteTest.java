package mvsedit.highlight;

import mvsedit.view.ColorTheme3270;
import mvsedit.view.EditPanel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** COBOL palette: only quoted strings are white, unquoted text is plain green. */
public class CobolPaletteTest {
  static String textOf(String line, List<Token> toks, TokenKind kind) {
    StringBuilder sb = new StringBuilder();
    for (Token t : toks) if (t.kind == kind) sb.append(line, t.start, t.end()).append('|');
    return sb.toString();
  }
  static boolean hasKind(List<Token> toks, TokenKind kind) {
    for (Token t : toks) if (t.kind == kind) return true;
    return false;
  }
  static String plainOf(String line, List<Token> toks) {
    return textOf(line, toks, TokenKind.PLAIN);
  }

  @Test public void unquotedNamesArePlainGreen() {
    CobolHighlighter h = new CobolHighlighter();
    String line = "       MOVE W-DT-OGGI-MM TO W-DT10-MM.";
    List<Token> t = h.tokens(line, new BlockState());
    String plain = plainOf(line, t);
    assertTrue(plain.contains("W-DT-OGGI-MM"), plain);
    assertTrue(plain.contains("W-DT10-MM"), plain);
    assertTrue(textOf(line, t, TokenKind.KEYWORD).contains("TO|"));
    assertEquals(ColorTheme3270.NUM_GREEN, EditPanel.colorFor(TokenKind.PLAIN, Language.COBOL));
  }

  @Test public void theStringVerbsAreReservedWords() {
    CobolHighlighter h = new CobolHighlighter();
    String line = "           STRING W-A DELIMITED BY SIZE INTO W-B END-STRING";
    List<Token> t = h.tokens(line, new BlockState());
    String kw = textOf(line, t, TokenKind.KEYWORD);
    assertTrue(kw.contains("STRING|"), kw);
    assertTrue(kw.contains("DELIMITED|"), kw);
    assertTrue(kw.contains("INTO|"), kw);
    assertTrue(kw.contains("END-STRING|"), "END-STRING is one token: " + kw);
    assertTrue(plainOf(line, t).contains("W-A"), "the operands stay plain green");
  }

  @Test public void endExecIsSingleToken() {
    CobolHighlighter h = new CobolHighlighter();
    String line = "       EXEC SQL INCLUDE CPI00000 END-EXEC.";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.EXEC_BLK).contains("EXEC SQL INCLUDE CPI00000 END-EXEC|"));
  }

  @Test public void col7CommentsAreCyanWithYellowSeq() {
    CobolHighlighter h = new CobolHighlighter();
    for (String line : new String[] {"000001* comment line", "123456/ comment line"}) {
      List<Token> t = h.tokens(line, new BlockState());
      // sequence area first (always yellow), then the cyan comment
      assertEquals(2, t.size(), line);
      assertEquals(TokenKind.SEQ, t.get(0).kind, line);
      assertEquals(TokenKind.COMMENT, t.get(1).kind, line);
    }
    String fl = "       MOVE A *> done";
    List<Token> t = h.tokens(fl, new BlockState());
    assertTrue(textOf(fl, t, TokenKind.COMMENT).contains("*> done|"));
    assertTrue(hasKind(t, TokenKind.KEYWORD)); // MOVE still red before the comment
    assertEquals(TokenKind.SEQ, t.get(0).kind); // seq stays yellow
  }

  @Test public void commentAtCol7RegardlessOfSeq() {
    CobolHighlighter h = new CobolHighlighter();
    // col 7 is the indicator: cols 7..end cyan, cols 1-6 yellow, whatever they hold
    for (String line : new String[] {
        "      / Copyright (C) Insurance",
        "      * crea lista giacenza_magazzino",
        "      /*/*/*/*/*/*/*/*/*/*/*/*/*/*/*/*/*",
        "      ****** in allineamento"}) {
      List<Token> t = h.tokens(line, new BlockState());
      assertEquals(2, t.size(), line);
      assertEquals(TokenKind.SEQ, t.get(0).kind, line);
      assertEquals(0, t.get(0).start, line);
      assertEquals(6, t.get(0).end(), line);
      assertEquals(TokenKind.COMMENT, t.get(1).kind, line);
      assertEquals(6, t.get(1).start, line);
    }
  }

  @Test public void blankSeqCodeGetsYellowSeq() {
    CobolHighlighter h = new CobolHighlighter();
    // blank sequence area is still yellow, code starts at col 8
    String line = "      IDENTIFICATION DIVISION.";
    List<Token> t = h.tokens(line, new BlockState());
    assertEquals(TokenKind.SEQ, t.get(0).kind);
    assertEquals(0, t.get(0).start);
    assertEquals(6, t.get(0).end());
    assertTrue(hasKind(t, TokenKind.KEYWORD)); // IDENTIFICATION / DIVISION red
    assertTrue(textOf(line, t, TokenKind.PLAIN).contains(" ")); // col 7 green
  }

  @Test public void seqAlwaysYellow() {
    CobolHighlighter h = new CobolHighlighter();
    // sequence area yellow on code lines too, whatever it contains, and
    // independent of the loaded layout flag
    {
      BlockState st = new BlockState();
      List<Token> t = h.tokens("000001 MOVE X.", st);
      assertEquals(TokenKind.SEQ, t.get(0).kind);
      assertEquals(0, t.get(0).start);
      assertEquals(6, t.get(0).end());
      assertTrue(hasKind(t, TokenKind.KEYWORD));
    }
  }

  @Test public void operatorStarIsNotAComment() {
    CobolHighlighter h = new CobolHighlighter();
    // '*' inside code (not at col 7) lexes normally
    List<Token> t = h.tokens("       MOVE A*B TO C.", new BlockState());
    assertFalse(hasKind(t, TokenKind.COMMENT));
    assertTrue(hasKind(t, TokenKind.KEYWORD)); // MOVE + TO still red
  }

  @Test public void col7CommentAnySeq() {
    // col 7 '*' or '/': comment from col 7, regardless of cols 1-6
    CobolHighlighter h = new CobolHighlighter();
    {
      BlockState st = new BlockState();
      List<Token> t = h.tokens("ABCDEF* hello", st);
      assertEquals(2, t.size());
      assertEquals(TokenKind.SEQ, t.get(0).kind);
      assertEquals(0, t.get(0).start);
      assertEquals(6, t.get(0).end());
      assertEquals(TokenKind.COMMENT, t.get(1).kind);
      assertEquals(6, t.get(1).start);
    }
  }

  @Test public void col7IsGreenOnCodeLines() {
    // code line: col 7 green (plain), COBOL syntax from col 8 on
    CobolHighlighter h = new CobolHighlighter();
    String line = "ABCDEF MOVE X.";
    List<Token> t = h.tokens(line, new BlockState());
    assertEquals(TokenKind.SEQ, t.get(0).kind);
    assertTrue(textOf(line, t, TokenKind.PLAIN).startsWith(" "), plainOf(line, t));
    assertTrue(hasKind(t, TokenKind.KEYWORD));
    assertFalse(hasKind(t, TokenKind.COMMENT));
  }

  @Test public void userSampleLines() {
    // exact shapes from the report: seq yellow, keywords red, rest green
    CobolHighlighter h = new CobolHighlighter();
    BlockState st = new BlockState();
    String l1 = "TIZZI  01 ACSP30BT                PIC  X(08)    VALUE 'ACSP30BT'.";
    List<Token> t1 = h.tokens(l1, st);
    assertEquals(TokenKind.SEQ, t1.get(0).kind);
    assertTrue(hasKind(t1, TokenKind.KEYWORD)); // PIC, VALUE red
    assertTrue(hasKind(t1, TokenKind.STRING)); // quoted only
    String l2 = "vale       SET  NO-PROMOZIONE                 TO TRUE.";
    List<Token> t2 = h.tokens(l2, st);
    assertEquals(TokenKind.SEQ, t2.get(0).kind);
    assertTrue(textOf(l2, t2, TokenKind.KEYWORD).contains("SET|"));
    String l3 = "dd ddd        IF NO-SCRITTA-TEST-NEW";
    List<Token> t3 = h.tokens(l3, st);
    assertEquals(TokenKind.SEQ, t3.get(0).kind);
    assertTrue(textOf(l3, t3, TokenKind.KEYWORD).contains("IF|"));
  }

  @Test public void numberedFreeText() {
    // ragged records like "000100 ..." (BTTP0001.cbl style): seq yellow,
    // col-7 and Area-A work without fixed layout
    CobolHighlighter h = new CobolHighlighter();
    BlockState st = new BlockState();
    List<Token> c = h.tokens("000100* comment", st);
    assertEquals(2, c.size());
    assertEquals(TokenKind.SEQ, c.get(0).kind);
    assertEquals(TokenKind.COMMENT, c.get(1).kind);
    List<Token> code = h.tokens("000100 MOVE X.", st);
    assertEquals(TokenKind.SEQ, code.get(0).kind);
    assertTrue(hasKind(code, TokenKind.KEYWORD));
    assertFalse(hasKind(code, TokenKind.COMMENT));
    List<Token> def = h.tokens("000100 RT0821.", st);
    assertTrue(textOf("000100 RT0821.", def, TokenKind.PARA_DEF).contains("RT0821|"));
  }

  @Test public void numberedCodeUnaffected() {
    CobolHighlighter h = new CobolHighlighter();
    // numbered code: seq yellow, col 7 green, syntax from col 8
    List<Token> numbered = h.tokens("000001 MOVE X.", new BlockState());
    assertEquals(TokenKind.SEQ, numbered.get(0).kind);
    assertTrue(hasKind(numbered, TokenKind.KEYWORD));
    assertFalse(hasKind(numbered, TokenKind.COMMENT));
    List<Token> code = h.tokens("       MOVE X.", new BlockState());
    assertTrue(hasKind(code, TokenKind.KEYWORD));
    assertFalse(hasKind(code, TokenKind.COMMENT));
    // the line-number prefix is green in every language, even on comment lines
    assertEquals(ColorTheme3270.NUM_GREEN,
        EditPanel.prefixColor("* comment", false, Language.COBOL));
  }

  @Test public void execBlockMultiline() {
    CobolHighlighter h = new CobolHighlighter();
    BlockState st = new BlockState();
    List<Token> l1 = h.tokens("       EXEC SQL", st);
    assertTrue(st.inExec);
    assertTrue(hasKind(l1, TokenKind.EXEC_BLK));
    List<Token> l2 = h.tokens("       SET X", st);
    assertTrue(st.inExec);
    assertEquals(TokenKind.SEQ, l2.get(0).kind); // sequence area stays yellow
    assertEquals(TokenKind.EXEC_BLK, l2.get(1).kind);
    List<Token> l3 = h.tokens("       END-EXEC.", st);
    assertFalse(st.inExec);
    assertTrue(hasKind(l3, TokenKind.EXEC_BLK));
  }

  @Test public void execInStringIgnored() {
    CobolHighlighter h = new CobolHighlighter();
    BlockState st = new BlockState();
    String line = "       MOVE 'EXEC' TO X.";
    List<Token> t = h.tokens(line, st);
    assertFalse(st.inExec);
    assertFalse(hasKind(t, TokenKind.EXEC_BLK));
    assertTrue(hasKind(t, TokenKind.STRING));
  }

  @Test public void areaADefinitions() {
    CobolHighlighter h = new CobolHighlighter();
    List<Token> t = h.tokens("       RT0821.", new BlockState());
    assertTrue(textOf("       RT0821.", t, TokenKind.PARA_DEF).contains("RT0821|"));
    List<Token> low = h.tokens("       rt0821.", new BlockState());
    assertTrue(hasKind(low, TokenKind.PARA_DEF));
    // keywords win over definitions
    List<Token> proc = h.tokens("       PROCEDURE DIVISION.", new BlockState());
    assertTrue(textOf("       PROCEDURE DIVISION.", proc, TokenKind.KEYWORD).contains("PROCEDURE|"));
    assertFalse(hasKind(proc, TokenKind.PARA_DEF));
    // SECTION clause counts as a definition too
    List<Token> sec = h.tokens("       MY-SECT SECTION.", new BlockState());
    assertTrue(textOf("       MY-SECT SECTION.", sec, TokenKind.PARA_DEF).contains("MY-SECT|"));
    // Area-B words are plain green text, never definitions
    List<Token> code = h.tokens("           MOVE X.", new BlockState());
    assertFalse(hasKind(code, TokenKind.PARA_DEF));
    // a paragraph name may start with digits: 000-Main-Logic is valid COBOL
    String numName = "       000-Main-Logic.";
    List<Token> num = h.tokens(numName, new BlockState());
    assertTrue(textOf(numName, num, TokenKind.PARA_DEF).contains("000-Main-Logic|"),
        "numbered paragraph definition: " + textOf(numName, num, TokenKind.PARA_DEF));
    // a plain number stays a number, not a definition
    String level = "       05 WS-FIELD PIC X.";
    assertTrue(textOf(level, h.tokens(level, new BlockState()), TokenKind.NUMBER).contains("05|"));
    assertFalse(hasKind(h.tokens(level, new BlockState()), TokenKind.PARA_DEF));
  }

  @Test public void operandsArePlainGreen() {
    CobolHighlighter h = new CobolHighlighter();
    String p = "       PERFORM LEGGI-SESSION-AREA";
    List<Token> t = h.tokens(p, new BlockState());
    assertTrue(textOf(p, t, TokenKind.KEYWORD).contains("PERFORM|"));
    assertTrue(plainOf(p, t).contains("LEGGI-SESSION-AREA"));
    String g = "       GO TO EXIT-RTN";
    List<Token> t2 = h.tokens(g, new BlockState());
    assertTrue(textOf(g, t2, TokenKind.KEYWORD).contains("GO|"));
    assertTrue(textOf(g, t2, TokenKind.KEYWORD).contains("TO|"));
    assertTrue(plainOf(g, t2).contains("EXIT-RTN"));
    String n = "       SET NESSUN-ERRORE TO TRUE.";
    List<Token> t3 = h.tokens(n, new BlockState());
    assertTrue(plainOf(n, t3).contains("NESSUN-ERRORE"));
    assertTrue(textOf(n, t3, TokenKind.KEYWORD).contains("SET|"));
    assertTrue(textOf(n, t3, TokenKind.KEYWORD).contains("TRUE|"));
  }

  @Test public void usingSpacesSpaceFromAreRed() {
    CobolHighlighter h = new CobolHighlighter();
    String line = "       PROCEDURE DIVISION USING CMIO.";
    List<Token> t = h.tokens(line, new BlockState());
    assertTrue(textOf(line, t, TokenKind.KEYWORD).contains("USING|"));
    String s = "       MOVE SPACES TO X. SPACE FROM Y.";
    List<Token> t2 = h.tokens(s, new BlockState());
    String kw = textOf(s, t2, TokenKind.KEYWORD);
    assertTrue(kw.contains("SPACES|"), kw);
    assertTrue(kw.contains("SPACE|"), kw);
    assertTrue(kw.contains("FROM|"), kw);
  }

  @Test public void numbersKeepKind() {
    CobolHighlighter h = new CobolHighlighter();
    assertTrue(hasKind(h.tokens("       MOVE 01 TO X.", new BlockState()), TokenKind.NUMBER));
  }

  @Test public void colorMappingCobol() {
    assertEquals(ColorTheme3270.HL_COBOL_RED, EditPanel.colorFor(TokenKind.KEYWORD, Language.COBOL));
    assertEquals(ColorTheme3270.HL_COBOL_CYAN, EditPanel.colorFor(TokenKind.COMMENT, Language.COBOL));
    assertEquals(ColorTheme3270.HEADER_WHITE, EditPanel.colorFor(TokenKind.STRING, Language.COBOL));
    assertEquals(ColorTheme3270.NUM_GREEN, EditPanel.colorFor(TokenKind.NUMBER, Language.COBOL));
    assertEquals(ColorTheme3270.NUM_GREEN, EditPanel.colorFor(TokenKind.PLAIN, Language.COBOL));
    assertEquals(ColorTheme3270.STATUS_YELLOW, EditPanel.colorFor(TokenKind.SEQ, Language.COBOL));
    assertEquals(ColorTheme3270.HL_COBOL_BLUE, EditPanel.colorFor(TokenKind.PARA_DEF, Language.COBOL));
    assertEquals(ColorTheme3270.HL_COBOL_EXEC, EditPanel.colorFor(TokenKind.EXEC_BLK, Language.COBOL));
  }

  @Test public void colorMappingOthersUnchanged() {
    assertEquals(ColorTheme3270.HL_KEYWORD, EditPanel.colorFor(TokenKind.KEYWORD, Language.REXX));
    assertEquals(ColorTheme3270.DATA, EditPanel.colorFor(TokenKind.PLAIN, Language.BMS));
    assertEquals(ColorTheme3270.HL_STRING, EditPanel.colorFor(TokenKind.STRING, Language.ISPF_PANEL));
  }

  @Test public void compAndLowValueAreRed() {
    CobolHighlighter h = new CobolHighlighter();
    String line = "       01 WS-X COMP-1 COMP-2 COMP-3 COMP-4 COMP-5 LOW-VALUE LOW-VALUES.";
    List<Token> t = h.tokens(line, new BlockState());
    String kw = textOf(line, t, TokenKind.KEYWORD);
    for (String w : new String[] {"COMP-1|", "COMP-2|", "COMP-3|", "COMP-4|",
        "COMP-5|", "LOW-VALUE|", "LOW-VALUES|"}) {
      assertTrue(kw.contains(w), w + " in " + kw);
    }
  }

  @Test public void figurativeConstantsAreRed() {
    CobolHighlighter h = new CobolHighlighter();
    String l1 = "       MOVE ZERO ZEROES ZEROS SPACE SPACES HIGH-VALUE HIGH-VALUES";
    String l2 = "       LOW-VALUE LOW-VALUES QUOTE QUOTES NULL NULLS ALL TO X.";
    String kw = textOf(l1, h.tokens(l1, new BlockState()), TokenKind.KEYWORD)
        + textOf(l2, h.tokens(l2, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"ZERO|", "ZEROES|", "ZEROS|", "SPACE|", "SPACES|",
        "HIGH-VALUE|", "HIGH-VALUES|", "LOW-VALUE|", "LOW-VALUES|",
        "QUOTE|", "QUOTES|", "NULL|", "NULLS|", "ALL|"}) {
      assertTrue(kw.contains(w), w + " in " + kw);
    }
  }

  @Test public void newReservedWordsAreRed() {
    CobolHighlighter h = new CobolHighlighter();
    String line = "       SET TRUE INITIALIZE OR AND EXIT OTHER SEARCH";
    String line2 = "       ALL AT END NOT ZEROES OF X.";
    List<Token> t = h.tokens(line, new BlockState());
    List<Token> t2 = h.tokens(line2, new BlockState());
    String kw = textOf(line, t, TokenKind.KEYWORD) + textOf(line2, t2, TokenKind.KEYWORD);
    for (String w : new String[] {"SET|", "TRUE|", "INITIALIZE|", "OR|", "AND|", "EXIT|",
        "OTHER|", "SEARCH|", "ALL|", "AT|", "END|", "NOT|", "ZEROES|", "OF|"}) {
      assertTrue(kw.contains(w), w + " in " + kw);
    }
    assertTrue(plainOf(line2, t2).contains("X."), plainOf(line2, t2));
    // hyphenated lookalikes stay single words, never split keywords
    String e = "       EXEC SQL X END-EXEC.";
    assertFalse(textOf(e, h.tokens(e, new BlockState()), TokenKind.KEYWORD).contains("END|"));
  }

  @Test public void arithmeticAndStatementWordsAreRed() {
    CobolHighlighter h = new CobolHighlighter();
    for (String w : new String[] {"USAGE", "INDEX", "GIVING", "OVERFLOW",
        "REMAINDER", "ROUNDED", "END-DIVIDE", "ERROR", "GOBACK", "END-MULTIPLY",
        "END-ADD", "END-SUBTRACT", "DELIMITER", "COUNT", "WITH", "END-UNSTRING",
        "NEXT", "SENTENCE", "END-SEARCH", "EQUAL", "INVALID", "END-REWRITE",
        "BINARY", "REPLACING", "NULL", "CONTINUE", "TALLY", "INSPECT",
        "PROGRAM", "FUNCTION", "ZEROS"}) {
      String line = "       " + w + " X.";
      String kw = textOf(line, h.tokens(line, new BlockState()), TokenKind.KEYWORD);
      assertTrue(kw.contains(w + "|"), w + " not reserved: " + kw);
    }
    // hyphenated words stay single tokens (END-ADD is not ADD after END-)
    String e = "       ADD A TO B GIVING C END-ADD.";
    String kw = textOf(e, h.tokens(e, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"ADD|", "GIVING|", "END-ADD|"})
      assertTrue(kw.contains(w), w + " in " + kw);
  }

  @Test public void environmentDivisionWordsAreRed() {
    CobolHighlighter h = new CobolHighlighter();
    String l1 = "       OCCURS 5 TIMES DEPENDING ON WS-N.";
    String kw1 = textOf(l1, h.tokens(l1, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"OCCURS|", "TIMES|", "DEPENDING|", "ON|"}) {
      assertTrue(kw1.contains(w), w + " in " + kw1);
    }
    String l2 = "       RECORD CONTAINS 80 CHARACTERS.";
    String kw2 = textOf(l2, h.tokens(l2, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"RECORD|", "CONTAINS|"}) {
      assertTrue(kw2.contains(w), w + " in " + kw2);
    }
    String l3 = "       LABEL RECORDS ARE STANDARD.";
    String kw3 = textOf(l3, h.tokens(l3, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"LABEL|", "RECORDS|", "STANDARD|"}) {
      assertTrue(kw3.contains(w), w + " in " + kw3);
    }
    String l4 = "       PERFORM PARA-1 THRU PARA-9.";
    String kw4 = textOf(l4, h.tokens(l4, new BlockState()), TokenKind.KEYWORD);
    assertTrue(kw4.contains("PERFORM|") && kw4.contains("THRU|"), kw4);
    assertTrue(plainOf(l4, h.tokens(l4, new BlockState())).contains("PARA-1"));
    String l5 = "       ASCENDING KEY IS BY MODE.";
    String kw5 = textOf(l5, h.tokens(l5, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"ASCENDING|", "KEY|", "IS|", "BY|", "MODE|"}) {
      assertTrue(kw5.contains(w), w + " in " + kw5);
    }
    String l6 = "       SPECIAL-NAMES DECIMAL-POINT IS COMMA.";
    String kw6 = textOf(l6, h.tokens(l6, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"SPECIAL-NAMES|", "DECIMAL-POINT|", "COMMA|"}) {
      assertTrue(kw6.contains(w), w + " in " + kw6);
    }
    String l7 = "       RECORDING MODE BLOCK DEBUGGING END-PERFORM.";
    String kw7 = textOf(l7, h.tokens(l7, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"RECORDING|", "BLOCK|", "DEBUGGING|", "END-PERFORM|"}) {
      assertTrue(kw7.contains(w), w + " in " + kw7);
    }
    String l8 = "       CALL \"PROG\" USING WS-AREA END-CALL.";
    String kw8 = textOf(l8, h.tokens(l8, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"CALL|", "USING|", "END-CALL|"}) {
      assertTrue(kw8.contains(w), w + " in " + kw8);
    }
  }

  @Test public void fileControlAndSizeWordsAreRed() {
    CobolHighlighter h = new CobolHighlighter();
    String l1 = "       ORGANIZATION IS LINE SEQUENTIAL ACCESS MODE IS SEQUENTIAL.";
    String kw1 = textOf(l1, h.tokens(l1, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"ORGANIZATION|", "LINE|", "SEQUENTIAL|", "ACCESS|", "MODE|"}) {
      assertTrue(kw1.contains(w), w + " in " + kw1);
    }
    String l2 = "       RECORD CONTAINS 80 CHARACTERS SIZE 80 IN AREA.";
    String kw2 = textOf(l2, h.tokens(l2, new BlockState()), TokenKind.KEYWORD);
    for (String w : new String[] {"CHARACTERS|", "SIZE|", "IN|"}) {
      assertTrue(kw2.contains(w), w + " in " + kw2);
    }
    // whole-word only: a name containing these spellings stays plain green
    String l3 = "       MOVE W-INNER TO W-LINEA.";
    assertFalse(textOf(l3, h.tokens(l3, new BlockState()), TokenKind.KEYWORD).contains("IN|"));
  }

  @Test public void prefixNeverYellow() {
    // the line-number prefix is not file content: green in every language, white on edit
    assertEquals(ColorTheme3270.NUM_GREEN,
        EditPanel.prefixColor("000001* comment", false, Language.COBOL));
    assertEquals(ColorTheme3270.NUM_GREEN,
        EditPanel.prefixColor("* stripped comment", false, Language.COBOL));
    assertEquals(ColorTheme3270.NUM_GREEN,
        EditPanel.prefixColor("       MOVE X.", false, Language.COBOL));
    assertEquals(ColorTheme3270.HEADER_WHITE,
        EditPanel.prefixColor("       MOVE X.", true, Language.COBOL));
    assertEquals(ColorTheme3270.NUM_GREEN,
        EditPanel.prefixColor("hello", false, Language.REXX));
  }

  @Test public void spaceLeadingSeqComments() {
    // report shapes: right-aligned sequence + col-7 indicator, free text
    CobolHighlighter h = new CobolHighlighter();
    for (String line : new String[] {
        "012019* modifiche nuovo contratto telepass",
        " 12019* modifiche nuovo contratto telepass",
        "  2019* modifiche nuovo contratto telepass",
        "   019* modifiche nuovo contratto telepass",
        "    19* modifiche nuovo contratto telepass",
        "     9* modifiche nuovo contratto telepass"}) {
      BlockState st = new BlockState();
        List<Token> t = h.tokens(line, st);
      assertEquals(2, t.size(), line);
      assertEquals(TokenKind.SEQ, t.get(0).kind, line);
      assertEquals(0, t.get(0).start, line);
      assertEquals(6, t.get(0).end(), line);
      assertEquals(TokenKind.COMMENT, t.get(1).kind, line);
    }
  }

  @Test public void tailCols73PlusAreAlwaysYellow() {
    // cols 73..end of record are yellow on any COBOL line longer than 72
    CobolHighlighter h = new CobolHighlighter();
    {
      BlockState st = new BlockState();
      String lined = "000100 MOVE X TO Y. " + "Z".repeat(70);
      assertTrue(lined.length() > 72);
      List<Token> t = h.tokens(lined, st);
      Token tail = t.get(t.size() - 1);
      assertEquals(TokenKind.SEQ, tail.kind);
      assertEquals(72, tail.start);
      assertEquals(lined.length(), tail.end());
      // also on a plain (blank sequence area) code line
      String plain = "       MOVE " + "X".repeat(80) + ".";
      List<Token> p = h.tokens(plain, st);
      Token pTail = p.get(p.size() - 1);
      assertEquals(TokenKind.SEQ, pTail.kind);
      assertEquals(72, pTail.start);
      assertEquals(plain.length(), pTail.end());
    }
  }

  @Test public void commentTailYellowAfter72() {
    // a long comment line: cyan up to col 72, then the yellow tail
    CobolHighlighter h = new CobolHighlighter();
    String line = "      * " + "x".repeat(80);
    List<Token> t = h.tokens(line, new BlockState());
    Token tail = t.get(t.size() - 1);
    assertEquals(TokenKind.SEQ, tail.kind);
    assertEquals(72, tail.start);
    assertEquals(line.length(), tail.end());
    assertTrue(textOf(line, t, TokenKind.COMMENT).contains("x".repeat(10)));
  }
}
