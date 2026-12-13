package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class PrimaryEngineTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }
  @Test public void findNext() {
    Buffer b = buf("hello", "world", "hello again");
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "FIND hello", 20, 72).message;
    assertTrue(m.contains("line"), m);
  }
  @Test public void saveClaimsNothingAndKeepsTheBufferModified() {
    // SAVE must not mark anything as saved by itself: only the adapter does it
    // after the bytes are verified on disk (a failed write must not fool END)
    Buffer b = buf("hello", "world");
    b.getLines().get(0).setText("hello edited");
    b.setDirty(true);
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "SAVE", 20, 72);
    assertTrue(o.ok);
    assertEquals("", o.message); // no premature "Saved": the controller writes the file
    assertTrue(b.isDirty());
    assertTrue(b.getLines().get(0).isChanged());
  }
  @Test public void findIsCaseInsensitive() {
    Buffer b = buf("Hello World", "nothing here");
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "F hello", 20, 72).message;
    assertTrue(m.contains("line 1"), m);
    m = e.exec(b, "F WORLD", 20, 72).message;
    assertTrue(m.contains("line 1"), m);
    m = e.exec(b, "F MISSING", 20, 72).message;
    assertTrue(m.contains("not found"), m);
  }
  @Test public void findPositionsCursorAtMatchStart() {
    Buffer b = buf("xxx ABC yyy", "zzz abc www");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND abc", 20, 72);
    assertEquals(0, b.getCursorRow());
    assertEquals(4, b.getCursorCol());
    assertEquals(0, e.lastHit);
    assertEquals(4, e.findCol);
    assertEquals(3, e.findLen);
  }
  @Test public void theHitRowFollowsItsLineWhenRowsShift() {
    Buffer b = buf("xxx", "abc yyy", "zzz");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND abc", 20, 72);
    assertEquals(1, e.hitRow(b));
    b.getLines().add(0, new Line("inserted above"));
    assertEquals(2, e.hitRow(b), "the anchor Line moved down with the text");
    assertEquals(2, e.lastHit, "lastHit is refreshed for RFIND/CHANGE");
    b.getLines().remove(0);
    assertEquals(1, e.hitRow(b));
    b.getLines().remove(1); // remove the line that holds the hit
    assertEquals(-1, e.hitRow(b), "a removed hit line has no position");
  }

  @Test public void findHighlightResetOnMissAndOtherCommands() {
    Buffer b1 = buf("abc def", "zzz");
    PrimaryEngine e1 = new PrimaryEngine();
    e1.exec(b1, "FIND abc", 20, 72);
    assertTrue(e1.findFresh);
    String m = e1.exec(b1, "RFIND", 20, 72).message;
    assertTrue(m.contains("Bottom of data"), m);
    assertFalse(e1.findFresh);
    // ...second F5 restarts from the top and finds it again
    m = e1.exec(b1, "RFIND", 20, 72).message;
    assertTrue(m.contains("line 1"), m);
    assertTrue(e1.findFresh);
    assertEquals(0, e1.findCol);
    // unrelated commands never carry a highlight
    e1.exec(b1, "FIND abc", 20, 72);
    e1.exec(b1, "TOP", 20, 72);
    assertFalse(e1.findFresh);
  }
  @Test public void rfindStepsThroughSameLineThenFile() {
    Buffer b = buf("abc abc", "zzz abc");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND abc", 20, 72);
    assertEquals(0, e.findCol);     // a fresh command starts at the top: col 1 included
    e.exec(b, "RFIND", 20, 72);     // next occurrence on the same line
    assertEquals(0, b.getCursorRow());
    assertEquals(4, b.getCursorCol());
    e.exec(b, "RFIND", 20, 72);     // next line
    assertEquals(1, b.getCursorRow());
    assertEquals(4, b.getCursorCol());
    String m = e.exec(b, "RFIND", 20, 72).message; // EOF: no wrap on first press
    assertEquals("Bottom of data reached", m);
    assertEquals(1, b.getCursorRow()); // cursor stays on the last match
    m = e.exec(b, "RFIND", 20, 72).message; // second press restarts from top
    assertTrue(m.contains("line 1"), m);
    assertEquals(0, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
  }
  @Test public void newNeedleDisarmsBottomRestart() {
    Buffer b = buf("aaa", "bbb");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND aaa", 20, 72);
    assertEquals("Bottom of data reached", e.exec(b, "RFIND", 20, 72).message);
    assertTrue(e.bottomArmed);
    String m = e.exec(b, "FIND bbb", 20, 72).message; // new search wraps normally
    assertTrue(m.contains("line 2"), m);
    assertFalse(e.bottomArmed);
  }
  @Test public void changeAll() {
    Buffer b = buf("aaa", "aaa bbb");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE aaa xxx ALL", 20, 72);
    assertTrue(b.line(0).getText().contains("xxx"));
    assertTrue(b.isDirty());
  }
  @Test public void locateResetSort() {
    Buffer b = buf("c", "a", "b");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "LOCATE 2", 20, 72);
    assertEquals(1, b.getCursorRow());
    e.exec(b, "SORT", 20, 72);
    assertTrue(b.line(0).getText().trim().equals("a"));
  }
  @Test public void invalid() {
    Buffer b = buf("x");
    assertFalse(new PrimaryEngine().exec(b, "FOOBAR", 20, 72).ok);
  }
  @Test public void locateLabel() {
    Buffer b = buf("aaa", "bbb", "ccc");
    b.line(2).setLabel("HERE"); // as a .here prefix would define
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "L .here", 20, 72).message; // case-insensitive
    assertTrue(m.contains(".HERE"), m);
    assertEquals(2, b.getCursorRow());
    assertEquals(2, b.getTopLine()); // view starts at the labeled line
    String miss = e.exec(b, "L .gone", 20, 72).message;
    assertTrue(miss.contains("not found"), miss);
  }
  @Test public void locateAliasAndLeftScroll() {
    Buffer b = buf("a", "b", "c", "d", "e");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "L 4", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals(3, b.getCursorRow());
    assertEquals(3, b.getTopLine()); // viewport starts at the located line
    PrimaryEngine.Outcome h = e.exec(b, "LEFT 2", 20, 72);
    assertTrue(h.ok, h.message); // LEFT still scrolls horizontally
    assertTrue(h.message.contains("000"), h.message);
    assertEquals(3, b.getCursorRow()); // locate position kept
  }
  @Test public void scrollOperands() {
    Buffer b = buf("a", "b", "c", "d", "e", "f");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "DOWN H", 2, 72);
    assertTrue(o.ok, o.message); // partial HALF accepted
    PrimaryEngine.Outcome bad = e.exec(b, "DOWN ZZZ", 2, 72);
    assertFalse(bad.ok);
    assertTrue(bad.message.contains("Invalid scroll amount"), bad.message);
  }
  @Test public void upDownMaxCommands() {
    Buffer b = buf("a", "b", "c", "d", "e", "f");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "DOWN MAX", 2, 72);
    assertEquals(5, b.getTopLine()); // last page: 1 riga dati + Bottom of Data (2 righe)
    e.exec(b, "UP MAX", 2, 72);
    assertEquals(0, b.getTopLine()); // top (what M+F7 runs)
  }
  @Test public void findAtColumn() {
    Buffer b = buf("ABCxxx", "xxxABC", "xxABCx");
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "FIND ABC 4", 20, 72).message;
    assertTrue(m.contains("line 2"), m); // row 1 skipped (ABC at col 1)
    assertEquals(1, b.getCursorRow());
    assertEquals(3, b.getCursorCol());
    assertEquals(3, e.findCol);
    assertTrue(e.findFresh);
    m = e.exec(b, "FIND ABC 2", 20, 72).message; // nowhere at column 2
    assertTrue(m.contains("not found at column 2"), m);
    assertFalse(e.findFresh);
  }
  @Test public void repeatKeepsColumn() {
    Buffer b = buf("yyyABC", "zzzABC", "ABCyyy");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND ABC 4", 20, 72);
    assertEquals(0, b.getCursorRow());
    e.exec(b, "RFIND", 20, 72);
    assertEquals(1, b.getCursorRow()); // same column, next line
    assertEquals(3, b.getCursorCol());
    String m = e.exec(b, "RFIND", 20, 72).message; // row 3 has ABC at col 1: bottom
    assertEquals("Bottom of data reached", m);
  }
  @Test public void findAllAtColumnAndReset() {
    Buffer b = buf("ABCxx", "xxABC", "ABCxx");
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "FIND ABC 1 ALL", 20, 72).message;
    assertEquals("2 occurrences", m);
    assertEquals(0, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
    e.exec(b, "RESET FIND", 20, 72);
    assertEquals(1, e.lastFindCol); // RESET FIND spegne l'highlight, non la ricerca
    m = e.exec(b, "FIND ABC", 20, 72).message; // unrestricted: fresh command from the top
    assertTrue(m.contains("line 1"), m);
    assertEquals(0, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
  }
  @Test public void resetRemovesColsRulers() {
    Buffer b = buf("A", "B", "C");
    b.line(1).setRulerAbove(true);
    b.line(2).setRulerAbove(true);
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "RESET", 20, 72).message;
    assertTrue(m.contains("reset"), m);
    assertFalse(b.line(1).isRulerAbove());
    assertFalse(b.line(2).isRulerAbove());
    // RESET X clears only excludes, leaving rulers alone
    b.line(0).setRulerAbove(true);
    e.exec(b, "RESET X", 20, 72);
    assertTrue(b.line(0).isRulerAbove());
  }
  @Test public void resetEndsThePendingInsertSequence() {
    Buffer b = buf("A", "B");
    b.line(1).setPendingInsert(true);
    b.line(1).setPendingMulti(true);
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("1 reset", e.exec(b, "RESET", 20, 72).message);
    assertFalse(b.line(1).isPendingInsert());
    assertFalse(b.line(1).isPendingMulti());
  }
  @Test public void resetAcceptsResShortcut() {
    Buffer b = buf("A", "B", "C");
    b.line(1).setRulerAbove(true);
    b.line(0).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    // RES is the usual abbreviation of RESET
    String m = e.exec(b, "RES", 20, 72).message;
    assertTrue(m.contains("reset"), m);
    assertFalse(b.line(1).isRulerAbove());
    assertFalse(b.line(0).isExcluded());
    // operands work through the abbreviation too
    b.line(2).setRulerAbove(true);
    b.line(0).setExcluded(true);
    e.exec(b, "RES X", 20, 72);
    assertFalse(b.line(0).isExcluded());
    assertTrue(b.line(2).isRulerAbove()); // RES X = excludes only
  }
  @Test public void invalidColumn() {
    Buffer b = buf("ABC");
    PrimaryEngine e = new PrimaryEngine();
    // miss-style message (FIND family never fails ok), no search performed
    String m = e.exec(b, "FIND ABC 0", 20, 72).message;
    assertTrue(m.contains("Invalid column"), m);
    assertFalse(e.findFresh);
  }
  @Test public void findAllCountsWholeFileAndSitsOnFirst() {
    Buffer b = buf("zz abc", "abc yy", "nope", "abc");
    PrimaryEngine e = new PrimaryEngine();
    b.setCursorRow(2); // mid-file: matches above AND below must all count
    String m = e.exec(b, "FIND abc ALL", 20, 72).message;
    assertEquals("3 occurrences", m);
    assertEquals(0, b.getCursorRow());
    assertEquals(3, b.getCursorCol());
    assertEquals(0, e.lastHit);
    assertEquals(3, e.findCol);
    assertEquals(3, e.findLen);
    assertTrue(e.findFresh); // controller highlights the first match
    // RFIND continues from the first occurrence
    e.exec(b, "RFIND", 20, 72);
    assertEquals(1, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
  }
  @Test public void findAllMiss() {
    Buffer b = buf("abc");
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "FIND zzz ALL", 20, 72).message;
    assertTrue(m.contains("not found"), m);
    assertFalse(e.findFresh);
  }
  @Test public void findUnhidesHitRow() {
    Buffer b = buf("keep", "needle here", "tail");
    b.line(1).setExcluded(true); // hidden row found by FIND -> leaves hiding
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND needle", 20, 72);
    assertFalse(b.line(1).isExcluded());
    assertEquals(1, b.getCursorRow());
  }
  @Test public void findXHidesRows() {
    Buffer b = buf("aaa", "bbb", "aaa");
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "X aaa ALL", 20, 72).message;
    assertTrue(m.contains("2"), m); // both occurrences excluded
    assertTrue(b.line(0).isExcluded() && b.line(2).isExcluded());
    assertFalse(b.line(1).isExcluded());
  }
  @Test public void xOnCursorRelocates() {
    Buffer b = buf("aaa", "bbb is cursor", "ccc");
    b.setCursorRow(1);
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "X bbb", 20, 72); // excludes the row the cursor sits on
    assertTrue(b.line(1).isExcluded());
    assertFalse(b.line(b.getCursorRow()).isExcluded()); // relocated off the hidden row
  }
  @Test public void locateUnhidesRow() {
    Buffer b = buf("one", "two", "three");
    b.line(2).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "LOCATE 3", 20, 72);
    assertFalse(b.line(2).isExcluded());
    assertEquals(2, b.getCursorRow());
  }

  @Test public void findFirstAndLastDirections() {
    Buffer b = buf("one", "needle", "two", "needle");
    PrimaryEngine e = new PrimaryEngine();
    b.setCursorRow(1);
    assertEquals("Found at line 2", e.exec(b, "FIND needle FIRST", 20, 72).message);
    assertEquals(1, b.getCursorRow()); // FIRST ignores the cursor: top of data down
    assertEquals("Found at line 4", e.exec(b, "FIND needle LAST", 20, 72).message);
    assertEquals(3, b.getCursorRow()); // LAST ignores the cursor: bottom of data up
  }

  @Test public void findPrevStartsAtTheBottomAndRfindGoesUp() {
    Buffer b = buf("needle one", "needle two");
    PrimaryEngine e = new PrimaryEngine();
    // a fresh command line PREV starts at the bottom of the data
    assertEquals("Found at line 2", e.exec(b, "FIND needle PREV", 20, 72).message);
    assertEquals(1, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
    // RFIND repeats in the original direction (backward), not forward
    assertEquals("Found at line 1", e.exec(b, "RFIND", 20, 72).message);
    assertEquals(0, b.getCursorRow());
    assertEquals("Top of data reached", e.exec(b, "RFIND", 20, 72).message);
    assertEquals("Found at line 2", e.exec(b, "RFIND", 20, 72).message); // wrap on the 2nd press
  }

  @Test public void findLabelRangeAndZFirstZLast() {
    Buffer b = buf("aaa", "needle", "bbb", "needle");
    b.line(1).setLabel("E");
    b.line(2).setLabel("S");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 2", e.exec(b, "FIND needle .e .s", 20, 72).message); // line 4 is past .S
    assertEquals("Found at line 4", e.exec(b, "FIND needle .s", 20, 72).message);   // labela alone runs to .ZLAST
    assertTrue(e.exec(b, "FIND zzz .e .s", 20, 72).message.contains("not found"));   // inside the range: no hit
    assertEquals("Found at line 4", e.exec(b, "FIND needle .zfirst .zlast LAST", 20, 72).message);
    assertTrue(e.exec(b, "FIND needle .zz", 20, 72).message.contains("Label .ZZ not found"));
  }

  @Test public void caseSensitiveCString() {
    Buffer b = buf("move abc to x", "MOVE ABC TO Y");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 1", e.exec(b, "FIND C'abc'", 20, 72).message);
    assertEquals(5, b.getCursorCol());
    assertEquals("Found at line 2", e.exec(b, "FIND C'ABC'", 20, 72).message); // exact case
    assertEquals(5, b.getCursorCol());
    assertEquals("Found at line 1", e.exec(b, "FIND 'abc'", 20, 72).message); // default: any case
    assertEquals(5, b.getCursorCol());
  }

  @Test public void hexXString() {
    Buffer b = buf("x", "AB", "ab");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 2", e.exec(b, "FIND X'4142'", 20, 72).message); // hex 4142 = "AB", exact
    assertEquals(0, b.getCursorCol());
    assertTrue(e.exec(b, "FIND X'4Z'", 20, 72).message.contains("Invalid hex string"));
  }

  @Test public void hexFindUsesTheCharsetFindSetting() {
    Buffer b = buf("@AAAA "); // '@' at col 1, first blank at col 6
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 1", e.exec(b, "FIND X'40'", 20, 72).message);
    assertEquals(0, e.findCol); // default ISO-8859-1: 0x40 is '@'
    e.setCharset(java.nio.charset.Charset.forName("IBM037"));
    assertEquals("Found at line 1", e.exec(b, "RFIND", 20, 72).message);
    assertEquals(5, e.findCol); // IBM037: 0x40 is a blank - the repeat re-decodes X'..'
    assertEquals("FIND highlight off", e.exec(b, "RESET FIND", 20, 72).message);
    // la ricerca resta: RFIND continua e arriva in fondo, non "Nothing to find"
    assertEquals("Bottom of data reached", e.exec(b, "RFIND", 20, 72).message);
  }

  @Test public void prefixSuffixAndWordRules() {
    Buffer b = buf("ZZZ ABC", "ZZZABC");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND ABC PREFIX", 20, 72); // start of a word only
    assertEquals(0, b.getCursorRow());
    assertEquals(4, b.getCursorCol());
    assertEquals("Bottom of data reached", e.exec(b, "RFIND", 20, 72).message); // line 2 has no prefix

    Buffer b2 = buf("ABC ZZZ", "ABCZZZ");
    PrimaryEngine e2 = new PrimaryEngine();
    e2.exec(b2, "FIND ABC SUFFIX", 20, 72); // end of a word only
    assertEquals(0, b2.getCursorCol());
    assertEquals("Bottom of data reached", e2.exec(b2, "RFIND", 20, 72).message);

    Buffer b3 = buf("XABC ABC");
    PrimaryEngine e3 = new PrimaryEngine();
    e3.exec(b3, "FIND ABC WORD", 20, 72); // delimited on both sides: the 2nd one only
    assertEquals(5, b3.getCursorCol());
    PrimaryEngine e4 = new PrimaryEngine();
    b3.setCursorRow(0); b3.setCursorCol(0);
    e4.exec(b3, "FIND ABC", 20, 72); // CHARS (default) matches inside a word too
    assertEquals(1, b3.getCursorCol());
  }

  @Test public void findAllCountsOccurrencesNotLines() {
    Buffer b = buf("ABC ABC", "nope");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("2 occurrences", e.exec(b, "FIND ABC ALL", 20, 72).message);
    assertEquals(0, b.getCursorRow());
    assertEquals(0, b.getCursorCol()); // cursor + highlight sit on the first one
  }

  @Test public void columnWindowRequiresTheWholeMatchInside() {
    Buffer b = buf("xxABC", "yyyABC");
    PrimaryEngine e = new PrimaryEngine();
    // ABC runs over cols 3-5: it does not fit in 3-4
    assertTrue(e.exec(b, "FIND ABC 3 4", 20, 72).message.contains("not found"));
    assertEquals("Found at line 1", e.exec(b, "FIND ABC 3 5", 20, 72).message); // fits exactly
    assertEquals(2, b.getCursorCol());
    assertEquals("Found at line 2", e.exec(b, "FIND ABC 4 6", 20, 72).message); // col 4 only at line 2
    assertEquals(3, b.getCursorCol());
    String m = e.exec(b, "FIND ABC 6 10", 20, 72).message;
    assertTrue(m.contains("between columns 6 and 10"), m); // window named on the miss
  }

  @Test public void xAndNxFilters() {
    Buffer b = buf("aaa", "bbb", "aaa");
    b.line(2).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 3", e.exec(b, "FIND aaa X", 20, 72).message); // only excluded lines
    assertFalse(b.line(2).isExcluded()); // a found row leaves hiding
    Buffer b2 = buf("aaa", "aaa");
    b2.line(0).setExcluded(true);
    PrimaryEngine e2 = new PrimaryEngine();
    assertEquals("Found at line 2", e2.exec(b2, "FIND aaa NX", 20, 72).message); // skips hidden lines
  }

  @Test public void repeatStepsForwardAndKeepsQualifications() {
    Buffer b = buf("ABC ABC", "ABC");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND ABC FIRST", 20, 72);
    assertEquals(0, e.findCol);
    assertEquals("Found at line 1", e.exec(b, "RFIND", 20, 72).message); // RFIND steps, never FIRST again
    assertEquals(4, e.findCol);
    // the column restriction survives the repeat too
    Buffer b2 = buf("xxxABC", "zzzABC");
    PrimaryEngine e2 = new PrimaryEngine();
    e2.exec(b2, "FIND ABC 4", 20, 72);
    assertEquals(3, e2.findCol);
    e2.exec(b2, "RFIND", 20, 72);
    assertEquals(1, b2.getCursorRow());
    assertEquals(3, b2.getCursorCol());
  }

  @Test public void invalidOperandAndResetFindKeepsTheSearch() {
    Buffer b = buf("ABC");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "FIND ABC FRIST", 20, 72); // typo in an operand
    assertTrue(o.ok, o.message); // FIND never fails the command
    assertTrue(o.message.contains("Invalid FIND operand"), o.message);
    e.exec(b, "FIND ABC", 20, 72);
    assertEquals("FIND highlight off", e.exec(b, "RESET FIND", 20, 72).message);
    // RESET FIND non cancella l'operando: RFIND riparte dalla ricerca precedente
    assertEquals("Bottom of data reached", e.exec(b, "RFIND", 20, 72).message);
  }

  @Test public void quotedKeywordsAreSearchableAndAllReusesTheLastString() {
    Buffer b = buf("x ALL", "ALL");
    PrimaryEngine e = new PrimaryEngine();
    // a quoted keyword is a literal search string
    assertEquals("Found at line 1", e.exec(b, "FIND 'ALL'", 20, 72).message);
    assertEquals(2, b.getCursorCol());
    // unquoted ALL stays a qualifier: with no string it reuses the last search
    assertEquals("2 occurrences", e.exec(b, "FIND ALL", 20, 72).message);
    assertEquals("Found at line 1", e.exec(b, "FIND 'X'", 20, 72).message);
    assertEquals(0, b.getCursorCol());
    // nothing to reuse: a clean miss, not an invalid operand
    assertEquals("Nothing to find", new PrimaryEngine().exec(buf("x"), "FIND ALL", 20, 72).message);
  }

  // ---- CHANGE: Enter replaces at once, F5 locates, F6 replaces the located hit ----

  @Test public void changeReplacesImmediately() {
    Buffer b = buf("xx aaa yy", "aaa zz");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "CHANGE aaa xxx", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("'aaa' changed to 'xxx'", o.message);
    assertEquals("xx xxx yy", b.line(0).getText().trim()); // first occurrence replaced at once
    assertEquals("aaa zz", b.line(1).getText().trim());    // the other one is untouched
    assertEquals(0, b.getCursorRow());
    assertEquals(6, b.getCursorCol());                     // end of the new text (manual)
    assertFalse(e.isChangePending());
    assertTrue(e.isChangeArmed());
    assertTrue(b.isDirty());
    assertTrue(b.undo());
    assertEquals("xx aaa yy", b.line(0).getText().trim());
  }

  @Test public void f5LocatesThenF6ReplacesOnlyTheLocatedHit() {
    Buffer b = buf("xx aaa yy", "aaa zz");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE aaa xxx", 20, 72);                    // immediate: line 1
    PrimaryEngine.Outcome n = e.exec(b, "RFIND", 20, 72);   // F5: locate line 2, change nothing
    assertTrue(n.message.contains("change pending"), n.message);
    assertEquals(1, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
    assertEquals("aaa zz", b.line(1).getText().trim());
    PrimaryEngine.Outcome r = e.exec(b, "RCHANGE", 20, 72); // F6: replace the located hit
    assertTrue(r.ok, r.message);
    assertEquals("'aaa' changed to 'xxx'", r.message);
    assertEquals("xxx zz", b.line(1).getText().trim());
    assertEquals(3, b.getCursorCol());                      // end of the new text
    assertFalse(e.isChangePending());
    assertTrue(e.isChangeArmed());
    assertTrue(b.undo());                                   // undoes the second change only
    assertEquals("aaa zz", b.line(1).getText().trim());
  }

  @Test public void rchangeWithoutAChainIsAnError() {
    Buffer b = buf("aaa");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "RCHANGE", 20, 72);
    assertFalse(o.ok);
    assertEquals("No change pending", o.message);
    e.exec(b, "CHANGE aaa xxx", 20, 72);                    // immediate: nothing pending
    PrimaryEngine.Outcome o2 = e.exec(b, "RCHANGE", 20, 72);
    assertTrue(o2.ok, o2.message);                          // no target left: bottom, not an error
    assertEquals("Bottom of data reached", o2.message);
    assertTrue(e.isChangeArmed());                          // the chain itself is not over
  }

  @Test public void f5WalksTheChangeChainThenWrapsToTheTop() {
    Buffer b = buf("a1 a2", "a3");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE a 'X'", 20, 72);                        // immediate: col 1
    assertEquals("X1 a2", b.line(0).getText().trim());
    assertTrue(e.exec(b, "RFIND", 20, 72).message.contains("change pending")); // locate col 4
    assertEquals(0, b.getCursorRow());
    assertEquals(3, b.getCursorCol());
    assertTrue(e.exec(b, "RFIND", 20, 72).message.contains("change pending")); // locate line 2
    assertEquals(1, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
    assertEquals("Bottom of data reached", e.exec(b, "RFIND", 20, 72).message);
    assertTrue(e.isChangePending());                        // the last target stays usable
    PrimaryEngine.Outcome w = e.exec(b, "RFIND", 20, 72);   // 2nd press restarts from the top
    assertTrue(w.message.contains("change pending"), w.message);
    assertEquals(0, b.getCursorRow());
    assertEquals(3, b.getCursorCol());
  }

  @Test public void aFindDisarmsTheChangeChain() {
    Buffer b = buf("a1", "a2");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE a 'X'", 20, 72);
    assertTrue(e.isChangeArmed());
    assertFalse(e.isChangePending());        // immediate change: nothing pending
    e.exec(b, "FIND a", 20, 72);
    assertFalse(e.isChangeArmed());
    assertFalse(e.isChangePending());
    PrimaryEngine.Outcome r = e.exec(b, "RFIND", 20, 72);   // plain RFIND again
    assertFalse(r.message.contains("change pending"), r.message);
    assertTrue(r.message.contains("Bottom of data"), r.message); // no more "a" after line 2
  }

  @Test public void resetFindKeepsTheChangeChain() {
    Buffer b = buf("a1", "a2");
    PrimaryEngine e = new PrimaryEngine();
    e.locateChange(b, "CHANGE a 'X'", 20); // locate, non replace: catena in sospeso
    assertTrue(e.isChangeArmed());
    assertTrue(e.isChangePending());
    PrimaryEngine.Outcome o = e.exec(b, "RESET FIND", 20, 72);
    assertTrue(o.findHighlightOff);
    assertTrue(e.isChangeArmed(), "RESET FIND non chiude la catena");
    assertTrue(e.isChangePending(), "RESET FIND non cancella il cambio in sospeso");
    // il prossimo RFIND riprende la catena CHANGE dal cursore
    assertTrue(e.exec(b, "RFIND", 20, 72).message.contains("change pending"));
  }

  @Test public void changeInheritsTheLabelRange() {
    Buffer b = buf("aa", "aa", "aa");
    b.line(1).setLabel("A");
    b.line(2).setLabel("B");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "CHANGE aa zz .A .B FIRST", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("zz", b.line(1).getText().trim());     // range starts at .A: immediate
    assertEquals("aa", b.line(0).getText().trim());     // outside the range
    assertEquals("aa", b.line(2).getText().trim());     // inside, not reached yet
    assertTrue(e.isChangeArmed());
    assertTrue(e.exec(b, "RFIND", 20, 72).message.contains("change pending")); // F5: line 3
    assertEquals(2, b.getCursorRow());
    e.exec(b, "RCHANGE", 20, 72);
    assertEquals("zz", b.line(2).getText().trim());
  }

  @Test public void changeInheritsTheWordRule() {
    Buffer b = buf("xabc y", "abcd");   // "abc" only ever occurs inside a word
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "CHANGE abc zz WORD", 20, 72);
    assertFalse(e.isChangePending());
    assertTrue(o.message.contains("not found"), o.message);
    assertEquals("xabc y", b.line(0).getText().trim());
    PrimaryEngine.Outcome c = e.exec(b, "CHANGE abc zz", 20, 72);   // CHARS: matches anyway
    assertTrue(c.message.contains("changed"), c.message);
    assertFalse(e.isChangePending());
    assertEquals("xzz y", b.line(0).getText().trim());
  }

  @Test public void changeMatchesCaseLikeFindAndReplacesLiteralText() {
    Buffer b = buf("Hello WORLD");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE world earth", 20, 72);              // default: any case
    assertEquals("Hello earth", b.line(0).getText().trim()); // the typed replacement wins

    Buffer exact = buf("Hello WORLD");
    PrimaryEngine e2 = new PrimaryEngine();
    assertTrue(e2.exec(exact, "CHANGE C'WORLD' earth", 20, 72).message.contains("changed"));
    assertEquals("Hello earth", exact.line(0).getText().trim());
    Buffer other = buf("Hello world");
    PrimaryEngine e3 = new PrimaryEngine();
    assertTrue(e3.exec(other, "CHANGE C'WORLD' earth", 20, 72).message.contains("not found"));
    assertEquals("Hello world", other.line(0).getText().trim()); // C'...' is case-sensitive
  }

  @Test public void changeKeepsTheRestOfTheLine() {
    Buffer b = buf("a=1; b=2;");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE a VALUE", 20, 72);       // string2 longer than string1
    assertEquals("VALUE=1; b=2;", b.line(0).getText().trim());

    Buffer drop = buf("keepDROPme");
    PrimaryEngine e2 = new PrimaryEngine();
    e2.exec(drop, "CHANGE DROP ''", 20, 72);   // empty string2 deletes the match
    assertEquals("keepme", drop.line(0).getText().trim());
    assertFalse(e2.isChangePending());
  }

  @Test public void f6RelocatesWhenTheLineChangedUnderTheMark() {
    Buffer b = buf("aaa one", "aaa two");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE aaa zzz", 20, 72);        // immediate: line 1
    e.exec(b, "RFIND", 20, 72);                 // F5: locate line 2
    assertEquals(1, b.getCursorRow());
    b.line(1).setText(">> aaa two");            // typed after the locate: the hit moved
    PrimaryEngine.Outcome o = e.exec(b, "RCHANGE", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals(">> zzz two", b.line(1).getText().trim());   // found again, never blind-replaced
    assertFalse(e.isChangePending());
  }

  @Test public void changeAllNeverRewritesItsOwnReplacement() {
    Buffer b = buf("a a");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "CHANGE a ab ALL", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("ab ab", b.line(0).getText().trim());   // not "ababab..." and not one shot
    assertEquals("2 occurrences changed", o.message);
    assertTrue(b.isDirty());
    assertFalse(e.isChangePending());                   // bulk leaves nothing pending
    assertTrue(e.isChangeArmed());                      // F5 still walks what is left over
  }

  @Test public void changeAllOverTheUndoBudgetSaysTheHistoryWasDropped() {
    Buffer b = buf("a", "a", "a");
    b.setUndoBudget(500); // two pre-images fit, the third exceeds it
    PrimaryEngine e = new PrimaryEngine();
    String repl = "x".repeat(100);
    PrimaryEngine.Outcome o = e.exec(b, "CHANGE a " + repl + " ALL", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("3 occurrences changed - too large for UNDO", o.message);
    assertEquals(repl, b.text(0)); // the replacement is kept, only undo is gone
    assertEquals(repl, b.text(2));
    assertTrue(b.isDirty());
    assertFalse(b.undo(), "the oversized step is not undoable");
  }

  @Test public void changeHonoursTheStartColumn() {
    Buffer b = buf("ab ab ab");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "CHANGE ab XY 7", 20, 72); // 1-based col 7 = the third "ab"
    assertTrue(o.ok, o.message);
    assertEquals("ab ab XY", b.line(0).getText().trim());
    assertEquals(6, e.findCol);
    assertEquals(8, b.getCursorCol());     // cursor at the end of the new text
    assertFalse(e.isChangePending());
    assertTrue(e.isChangeArmed());
  }

  @Test public void changeErrorsAreReportedInRed() {
    Buffer b = buf("a");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome miss = e.exec(b, "CHANGE a", 20, 72);
    assertFalse(miss.ok);
    assertEquals("CHANGE needs string1 and string2", miss.message);
    assertFalse(e.isChangeArmed());                     // never armed
    PrimaryEngine.Outcome bad = e.exec(b, "CHANGE a b NOPE", 20, 72);
    assertFalse(bad.ok);
    assertEquals("Invalid CHANGE operand 'NOPE'", bad.message);
  }

  @Test public void rchangeAliasesAndAbbreviations() {
    Buffer b = buf("ab", "ab", "ab");
    PrimaryEngine e = new PrimaryEngine();
    assertTrue(e.exec(b, "CHG ab xy", 20, 72).message.contains("changed")); // immediate
    assertEquals("xy", b.line(0).getText().trim());
    assertTrue(e.exec(b, "RCHA", 20, 72).ok);           // abbreviated F6: next target
    assertEquals("xy", b.line(1).getText().trim());
    assertEquals("ab", b.line(2).getText().trim());
    // one-letter CHANGE on a fresh search, then RCHG
    Buffer b2 = buf("ab");
    PrimaryEngine e2 = new PrimaryEngine();
    assertTrue(e2.exec(b2, "C ab pq", 20, 72).message.contains("changed"));
    assertEquals("pq", b2.line(0).getText().trim());
    assertTrue(e2.exec(b2, "RCHG", 20, 72).ok);          // no target left: bottom
  }

  // ---- EXCLUDE per il riferimento ISPF: alias, FLIP, RESET EXCLUDED ----
  @Test public void excludeCommandAliases() {
    Buffer b = buf("aaa", "bbb", "aaa");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("2 lines excluded", e.exec(b, "EXC aaa ALL", 20, 72).message);
    assertTrue(b.line(0).isExcluded() && b.line(2).isExcluded());
    e.exec(b, "RESET", 20, 72);
    assertEquals("2 lines excluded", e.exec(b, "EX aaa ALL", 20, 72).message);
    e.exec(b, "RESET", 20, 72);
    assertEquals("2 lines excluded", e.exec(b, "EXCLUDED aaa ALL", 20, 72).message);
    e.exec(b, "RESET", 20, 72);
    assertEquals("2 lines excluded", e.exec(b, "EXCLUDE aaa ALL", 20, 72).message);
  }

  @Test public void resetExcludedAliases() {
    Buffer b = buf("a", "b");
    b.line(0).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("1 reset", e.exec(b, "RESET EXCLUDED", 20, 72).message);
    assertFalse(b.line(0).isExcluded());
    b.line(1).setExcluded(true);
    e.exec(b, "RESET EXC", 20, 72);
    assertFalse(b.line(1).isExcluded());
    b.line(0).setExcluded(true);
    e.exec(b, "RESET EX", 20, 72);
    assertFalse(b.line(0).isExcluded());
  }

  @Test public void flipWholeFile() {
    Buffer b = buf("a", "b", "c");
    b.line(1).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("3 lines flipped", e.exec(b, "FLIP", 20, 72).message);
    assertTrue(b.line(0).isExcluded());
    assertFalse(b.line(1).isExcluded());
    assertTrue(b.line(2).isExcluded());
    assertFalse(b.isDirty()); // stato di visualizzazione: mai dirty, mai undo
  }

  @Test public void flipRangeAndSingleLabel() {
    Buffer b = buf("a", "b", "c", "d");
    b.line(1).setLabel("E");
    b.line(2).setLabel("S");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("2 lines flipped", e.exec(b, "FLIP .e .s", 20, 72).message);
    assertTrue(b.line(1).isExcluded());
    assertTrue(b.line(2).isExcluded());
    assertFalse(b.line(0).isExcluded());
    // labelb assente = UNA SOLA riga (diverso da FIND, dove labela apre un range)
    assertEquals("1 line flipped", e.exec(b, "FLIP .s", 20, 72).message);
    assertFalse(b.line(2).isExcluded());
    assertTrue(b.line(1).isExcluded());
    // label ignota = errore rosso, niente invertimenti
    Buffer b2 = buf("x");
    PrimaryEngine e2 = new PrimaryEngine();
    PrimaryEngine.Outcome bad = e2.exec(b2, "FLIP .nope", 20, 72);
    assertFalse(bad.ok);
    assertEquals("Label .NOPE not found", bad.message);
    assertFalse(b2.line(0).isExcluded());
    // range invertito (.s sta DOPO .e)
    Buffer b3 = buf("a", "b");
    b3.line(0).setLabel("E");
    b3.line(1).setLabel("S");
    assertFalse(new PrimaryEngine().exec(b3, "FLIP .s .e", 20, 72).ok);
  }

  @Test public void excludeSkipsAlreadyExcludedLines() {
    // ALL: contate e nascoste solo le righe visibili -> conteggio corretto
    Buffer b = buf("aaa here", "aaa hidden", "aaa tail");
    b.line(1).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("2 lines excluded", e.exec(b, "EXCLUDE aaa ALL", 20, 72).message);
    assertTrue(b.line(0).isExcluded() && b.line(2).isExcluded());
    // NEXT: "the first non-excluded line" -> la riga gia' nascosta e' ignorata
    Buffer b2 = buf("aaa", "aaa", "keep");
    b2.line(0).setExcluded(true);
    PrimaryEngine e2 = new PrimaryEngine();
    assertEquals("Line 2 excluded", e2.exec(b2, "X aaa", 20, 72).message);
    assertTrue(b2.line(1).isExcluded());  // quella visibile e' stata esclusa
    assertTrue(b2.line(0).isExcluded());  // gia' esclusa: intatta
    assertFalse(b2.line(2).isExcluded());
  }

  // "Unlike FIND and CHANGE, it does not require a search string if you use the
  //  ALL operand" (z/OS ISPF, cap. 3): X ALL nasconde l'intero file
  @Test public void excludeAllNeedsNoSearchString() {
    Buffer b = buf("aaa", "bbb", "ALL here", "ccc");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("4 lines excluded", e.exec(b, "X ALL", 20, 72).message);
    for (Line l : b.getLines()) assertTrue(l.isExcluded());
    assertFalse(b.isDirty()); // solo visualizzazione, come ogni EXCLUDE
    // ripeterla non nasconde nulla di nuovo: le righe gia' escluse sono saltate
    assertEquals("No lines to exclude", e.exec(b, "EXC ALL", 20, 72).message);
    e.exec(b, "RESET EXCLUDED", 20, 72);
    // gli altri alias valgono lo stesso
    assertEquals("4 lines excluded", e.exec(b, "EXCLUDED ALL", 20, 72).message);
    e.exec(b, "RESET", 20, 72);
    assertEquals("4 lines excluded", e.exec(b, "EX ALL", 20, 72).message);
    e.exec(b, "RESET", 20, 72);
    assertEquals("4 lines excluded", e.exec(b, "EXCLUDE ALL", 20, 72).message);
    e.exec(b, "RESET", 20, 72);
    assertEquals("4 lines excluded", e.exec(b, "ex all", 20, 72).message); // minuscolo uguale
  }

  @Test public void excludeAllHonoursTheLabelRange() {
    Buffer b = buf("a", "b", "c", "d");
    b.line(1).setLabel("S");
    b.line(2).setLabel("E");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("2 lines excluded", e.exec(b, "X ALL .S .E", 20, 72).message);
    assertFalse(b.line(0).isExcluded());
    assertTrue(b.line(1).isExcluded() && b.line(2).isExcluded());
    assertFalse(b.line(3).isExcluded());
    // etichetta ignota = errore, niente esclusioni (come per FIND)
    PrimaryEngine.Outcome bad = new PrimaryEngine().exec(buf("x"), "X ALL .NOPE", 20, 72);
    assertEquals("Label .NOPE not found", bad.message);
  }

  @Test public void excludeLiteralAllStillSearchesTheWord() {
    Buffer b = buf("aaa", "ALL here", "ccc");
    PrimaryEngine e = new PrimaryEngine();
    // la stringa delimitata resta una ricerca letterale della parola ALL
    assertEquals("1 lines excluded", e.exec(b, "X C'ALL' ALL", 20, 72).message);
    assertFalse(b.line(0).isExcluded());
    assertTrue(b.line(1).isExcluded());
    assertFalse(b.line(2).isExcluded());
    e.exec(b, "RESET EXCLUDED", 20, 72);
    assertEquals("1 lines excluded", e.exec(b, "X 'ALL' ALL", 20, 72).message);
    assertTrue(b.line(1).isExcluded());
  }

  @Test public void changeRedisplaysChangedLines() {
    Buffer b = buf("abc x", "abc y", "none");
    for (int i = 0; i < b.size(); i++) b.line(i).setExcluded(true); // stile X99999
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "CHANGE abc zz ALL", 20, 72).message;
    assertTrue(m.contains("2 occurrences changed"), m);
    assertFalse(b.line(0).isExcluded()); // le righe cambiate tornano visibili
    assertFalse(b.line(1).isExcluded());
    assertTrue(b.line(2).isExcluded());  // quelle intatte restano nascoste
  }

  @Test public void f6RedisplaysTheChangedLine() {
    Buffer b = buf("abc", "abc");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE abc zz", 20, 72);   // immediate: line 1
    e.exec(b, "RFIND", 20, 72);           // F5: locate line 2
    b.line(1).setExcluded(true);          // nascosta dopo la localizzazione
    assertTrue(e.exec(b, "RCHANGE", 20, 72).ok);
    assertEquals("zz", b.line(1).getText().trim());
    assertFalse(b.line(1).isExcluded());  // il change la riporta in vista
  }

  // ---- picture strings, regular expressions, ==CHG>, '*' ----

  @Test public void pictureFindAndChange() {
    Buffer b = buf("xx12ab yy", "no digits here");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 1", e.exec(b, "FIND P'##@@'", 20, 72).message);
    assertEquals(2, b.getCursorCol());
    assertEquals(4, e.findLen); // the picture defines the match length

    Buffer c = buf("abc123", "def456");
    PrimaryEngine e2 = new PrimaryEngine();
    assertEquals("'P'@@@###'' changed to 'P'>>><<<''",
        e2.exec(c, "CHANGE P'@@@###' P'>>><<<'", 20, 72).message);
    assertEquals("ABC123", c.line(0).getText().trim()); // > upper, < lower
    e2.exec(c, "RFIND", 20, 72);
    assertEquals(1, c.getCursorRow());
    e2.exec(c, "RCHANGE", 20, 72);
    assertEquals("DEF456", c.line(1).getText().trim());
  }

  @Test public void pictureString2KeepsMatchedCharacters() {
    Buffer b = buf("a1b2c3");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE P'=#=#=#' P'===XXX'", 20, 72);
    assertEquals("a1bXXX", b.line(0).getText().trim()); // '=' copies, literals overwrite
  }

  @Test public void regularExpressionFindAndChange() {
    Buffer b = buf("ab1 cd2");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 1", e.exec(b, "FIND R'[a-z]+[0-9]'", 20, 72).message);
    assertEquals(3, e.findLen); // variable-length match
    Buffer c = buf("ab1 cd2");
    PrimaryEngine e2 = new PrimaryEngine();
    e2.exec(c, "CHANGE R'[a-z]+[0-9]' ZZ", 20, 72);
    assertEquals("ZZ cd2", c.line(0).getText().trim());
    // a regex cannot be string2
    PrimaryEngine.Outcome bad = e2.exec(c, "CHANGE abc R'x|y'", 20, 72);
    assertFalse(bad.ok);
    assertTrue(bad.message.contains("string2"), bad.message);
  }

  @Test public void regularExpressionChangeExpandsGroupReferences() {
    Buffer b = buf("date 2026-12-13 end");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o =
        e.exec(b, "CHANGE R'(\\d{4})-(\\d{2})-(\\d{2})' '$3/$2/$1'", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("date 13/12/2026 end", b.line(0).getText().trim());
    assertEquals(15, b.getCursorCol()); // end of the expanded text, not of the template
    assertTrue(b.isDirty());
  }

  @Test public void changeAllExpandsGroupsAtEveryOccurrence() {
    Buffer b = buf("2026-12-13", "2025-01-02 2024-03-04", "none");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o =
        e.exec(b, "CHANGE R'(\\d{4})-(\\d{2})-(\\d{2})' '$3/$2/$1' ALL", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("3 occurrences changed", o.message);
    assertEquals("13/12/2026", b.line(0).getText().trim());
    assertEquals("02/01/2025 04/03/2024", b.line(1).getText().trim());
    assertEquals(0, b.getCursorRow());
    assertEquals(10, b.getCursorCol()); // end of the first expanded replacement
    assertEquals("==CHG>", b.line(0).getChangeFlag());
    assertEquals("==CHG>", b.line(1).getChangeFlag());
    assertNull(b.line(2).getChangeFlag());
  }

  @Test public void theChangeChainExpandsGroupsToo() {
    Buffer b = buf("x1 y2");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE R'([a-z])([0-9])' '$2$1'", 20, 72); // x1 -> 1x
    assertEquals("1x y2", b.line(0).getText().trim());
    assertTrue(e.exec(b, "RFIND", 20, 72).message.contains("change pending")); // locate y2
    PrimaryEngine.Outcome r = e.exec(b, "RCHANGE", 20, 72);
    assertTrue(r.ok, r.message);
    assertEquals("1x 2y", b.line(0).getText().trim());
  }

  @Test public void dollarZeroAndDoubleDollarInARegexChange() {
    Buffer b = buf("abc12");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE R'[0-9]+' '<$0> $$'", 20, 72);
    assertEquals("abc<12> $", b.line(0).getText().trim());
  }

  @Test public void anInvalidGroupReferenceChangesNothing() {
    Buffer b = buf("ab");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "CHANGE R'(a)(b)' '$3'", 20, 72);
    assertFalse(o.ok, o.message);
    assertTrue(o.message.contains("Invalid replacement group $3"), o.message);
    assertEquals("ab", b.line(0).getText().trim());
    assertFalse(b.isDirty());
  }

  @Test public void groupReferencesNeedARegexSearchString() {
    Buffer b = buf("ab");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "CHANGE ab '$1'", 20, 72);
    assertEquals("$1", b.line(0).getText().trim()); // literal, as before
  }


  @Test public void changeAllMarksLinesAndSitsAtTheEndOfTheFirstHit() {
    Buffer b = buf("aaa bbb", "aaa", "none");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("2 occurrences changed", e.exec(b, "CHANGE aaa xxx ALL", 20, 72).message);
    assertEquals("xxx bbb", b.line(0).getText().trim());
    assertEquals("xxx", b.line(1).getText().trim());
    assertEquals(0, b.getCursorRow());
    assertEquals(3, b.getCursorCol());           // end of the first replacement
    assertEquals("==CHG>", b.line(0).getChangeFlag());
    assertEquals("==CHG>", b.line(1).getChangeFlag());
    assertNull(b.line(2).getChangeFlag());
    e.exec(b, "RESET CHANGE", 20, 72);
    assertNull(b.line(0).getChangeFlag());       // RESET clears the flags
    // LOCATE CHG finds the first flagged line (manual: the flag is used by LOCATE)
    e.exec(b, "CHANGE xxx yyy ALL", 20, 72);
    b.setCursorRow(2);                            // from the last line: wraps to the top
    assertEquals("Line 1 ==CHG>", e.exec(b, "LOCATE CHG", 20, 72).message);
    assertEquals(0, b.getCursorRow());
  }

  @Test public void starRepeatsTheLastSearchAndReplacement() {
    Buffer b = buf("aaa bbb aaa");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 1", e.exec(b, "FIND 'aaa'", 20, 72).message);
    assertEquals("Found at line 1", e.exec(b, "FIND *", 20, 72).message); // same string, from the top
    assertTrue(e.exec(b, "CHANGE * xxx", 20, 72).message.contains("changed to 'xxx'"));
    // the replacement is remembered too
    assertEquals("Found at line 1", e.exec(b, "FIND 'aaa'", 20, 72).message);
    assertTrue(e.exec(b, "CHANGE * *", 20, 72).message.contains("xxx"));
    // no previous string at all: a clean error
    assertEquals("No previous search string", new PrimaryEngine().exec(buf("x"), "FIND *", 20, 72).message);
  }

  // ---- F5 with a command on the command line (manual: press PF5, not Enter) ----

  @Test public void f5OnACommandLineChangeLocatesWithoutReplacing() {
    Buffer b = buf("xx aaa yy", "aaa zz");
    PrimaryEngine e = new PrimaryEngine();
    // CHANGE aaa xxx + F5 locates the FIRST hit and changes nothing
    PrimaryEngine.Outcome o = e.locateChange(b, "CHANGE aaa xxx", 20);
    assertTrue(o.ok, o.message);
    assertTrue(o.message.startsWith("Found at line 1"), o.message);
    assertTrue(o.message.contains("change pending"), o.message);
    assertEquals("xx aaa yy", b.line(0).getText().trim()); // nothing replaced yet
    assertFalse(b.isDirty());
    assertTrue(e.isChangePending());
    assertTrue(e.isChangeArmed());
    assertFalse(e.cursorAtEnd);                            // cursor on string1, not past it
    // F6 replaces the located hit
    PrimaryEngine.Outcome r = e.exec(b, "RCHANGE", 20, 72);
    assertTrue(r.ok, r.message);
    assertEquals("xx xxx yy", b.line(0).getText().trim());
    // the next F5 locates the FOLLOWING occurrence, not the first again
    PrimaryEngine.Outcome n = e.exec(b, "RFIND", 20, 72);
    assertTrue(n.message.contains("change pending"), n.message);
    assertEquals(1, b.getCursorRow());
    assertEquals(0, b.getCursorCol());
    assertEquals("aaa zz", b.line(1).getText().trim());
  }

  @Test public void commandLineChangeOverridesTheLastFind() {
    Buffer b = buf("yyy aaa");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND yyy", 20, 72);                 // last search string is yyy
    PrimaryEngine.Outcome o = e.locateChange(b, "CHANGE aaa zzz", 20);
    assertEquals("Found at line 1 - change pending (F6 change, F5 next)", o.message);
    assertEquals(4, b.getCursorCol());             // aaa (col 5), not the previous yyy
    assertTrue(e.exec(b, "RCHANGE", 20, 72).message.contains("changed"));
    assertEquals("yyy zzz", b.line(0).getText().trim());
  }

  @Test public void commandLineChangeAllLocatesThenChangesAllOnF6() {
    Buffer b = buf("aaa", "aaa");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.locateChange(b, "CHANGE ALL aaa xxx", 20);
    assertTrue(o.message.contains("2 occurrences"), o.message);
    assertTrue(o.message.contains("change pending"), o.message);
    assertEquals("aaa", b.line(0).getText().trim());  // locate only
    assertEquals("aaa", b.line(1).getText().trim());
    PrimaryEngine.Outcome r = e.exec(b, "RCHANGE", 20, 72);
    assertTrue(r.ok, r.message);
    assertEquals("2 occurrences changed", r.message);
    assertEquals("xxx", b.line(0).getText().trim());
    assertEquals("xxx", b.line(1).getText().trim());
  }

  // ---- viewport: no scroll when the hit is already on screen ----

  @Test public void findKeepsTheViewportWhenTheHitIsAlreadyVisible() {
    Buffer b = buf("aaa", "bbb", "ccc", "ddd", "eee");
    b.setTopLine(1); // the view starts at line 2
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 3", e.exec(b, "FIND ccc", 20, 72).message);
    assertEquals(2, b.getCursorRow());
    assertEquals(1, b.getTopLine()); // ccc was visible: no scroll
  }

  @Test public void findScrollsOnlyWhenTheHitIsOffScreen() {
    Buffer b = buf("aaa", "bbb", "ccc", "ddd", "eee");
    b.setTopLine(0);
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 5", e.exec(b, "FIND eee", 3, 72).message); // 3 lines visible
    assertEquals(4, b.getCursorRow());
    assertEquals(3, b.getTopLine()); // off screen: the hit becomes the 2nd displayed line
  }

  @Test public void findScrollsWhenHexRowsPushTheHitBelowTheWindow() {
    // 22 screen rows: 20 data rows + 2 markers. Line 20 is shown in hex (its
    // record + 2 hex rows), so the painted window ends at line 21 even though
    // the page capacity would still "hold" line 22: the found line must scroll.
    String[] rows = new String[22];
    for (int i = 0; i < rows.length; i++) rows[i] = i == 21 ? "needle" : "line" + (i + 1);
    Buffer b = buf(rows);
    b.line(19).setHex(true);
    b.setTopLine(1); // no Top of Data marker: capacity 22 screen rows
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 22", e.exec(b, "FIND needle", 22, 72).message);
    assertEquals(21, b.getCursorRow());
    assertEquals(20, b.getTopLine()); // line 22 becomes the 2nd painted line
  }

  @Test public void findScrollsWhenAVirtualRowPushesTheHitBelowTheWindow() {
    // A =COLS> ruler above a line costs an extra screen row too: with 3 rows of
    // page capacity, line 3 does not fit (line 1 + ruler + line 2 = 3 rows).
    Buffer b = buf("line1", "line2", "needle");
    b.line(2).setRulerAbove(true);
    b.setTopLine(0);
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 3", e.exec(b, "FIND needle", 3, 72).message);
    assertEquals(2, b.getCursorRow());
    assertEquals(1, b.getTopLine()); // scrolled: the hit is now painted
  }

  @Test public void repeatedFindDoesNotScrollWhileHitsAreOnScreen() {
    Buffer b = buf("aaa", "aaa", "aaa", "aaa");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND aaa", 2, 72);  // row 0, already visible
    assertEquals(0, b.getTopLine());
    e.exec(b, "RFIND", 2, 72);     // row 1, still the 2 visible lines
    assertEquals(1, b.getCursorRow());
    assertEquals(0, b.getTopLine());
    e.exec(b, "RFIND", 2, 72);     // row 2, outside the window: scroll
    assertEquals(2, b.getCursorRow());
    assertEquals(1, b.getTopLine()); // hit becomes the 2nd visible data line
  }

  @Test public void changeKeepsTheViewportWhenTheHitIsVisible() {
    Buffer b = buf("aaa", "bbb", "ccc");
    b.setTopLine(0);
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND bbb", 3, 72);               // row 1 visible, no scroll
    assertEquals(0, b.getTopLine());
    assertTrue(e.exec(b, "CHANGE aaa zzz", 3, 72).message.contains("changed"));
    assertEquals(0, b.getTopLine());            // row 0 was visible too: view stays
    assertEquals("zzz", b.line(0).getText().trim());
  }

  @Test public void findBelowHiddenLinesCountsThemAsNotVisible() {
    Buffer b = buf("aaa", "x", "x", "bbb");
    b.line(1).setExcluded(true);
    b.line(2).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("Found at line 4", e.exec(b, "FIND bbb", 4, 72).message);
    // rows 0 and 3 are the visible data rows (1-2 collapse into one gap): no scroll
    assertEquals(3, b.getCursorRow());
    assertEquals(0, b.getTopLine());
  }

  // ---- empty new file (argument-less launch): commands must not blow up ----

  @Test public void emptyBufferCommandsAreSafe() {
    Buffer b = new Buffer(); // 0 lines: only the Top/Bottom markers
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("String 'zzz' not found", e.exec(b, "FIND zzz", 20, 72).message);
    assertEquals("No ==CHG> lines", e.exec(b, "LOCATE CHG", 20, 72).message);
    assertEquals("No data", e.exec(b, "LOCATE 1", 20, 72).message);
    assertEquals("No data", e.exec(b, "DELETE 1 1", 20, 72).message);
    assertEquals("Top of data", e.exec(b, "TOP", 20, 72).message);
    assertEquals("Bottom of data", e.exec(b, "BOTTOM", 20, 72).message);
    assertEquals("Sorted", e.exec(b, "SORT", 20, 72).message);
    assertEquals(0, b.size());
  }

  // ---- .ZFIRST/.ZLAST: virtual system labels (first/last data line) ----

  @Test public void virtualSystemLabelsWorkInEveryLabelCommand() {
    Buffer b = buf("one", "two", "three", "four");
    PrimaryEngine e = new PrimaryEngine();

    // LOCATE: no row carries .ZFIRST/.ZLAST, yet they resolve to the edges
    assertEquals("Located .ZFIRST", e.exec(b, "LOCATE .zfirst", 20, 72).message);
    assertEquals(0, b.getCursorRow());
    assertEquals("Located .ZLAST", e.exec(b, "LOCATE .zlast", 20, 72).message);
    assertEquals(3, b.getCursorRow());

    // FIND/CHANGE/EXCLUDE/SHOW share the same range resolver
    assertEquals("Found at line 2", e.exec(b, "FIND two .zfirst .zlast", 20, 72).message);

    // FLIP accepts them too (the dot is optional there)
    assertEquals("4 lines flipped", e.exec(b, "FLIP .zfirst .zlast", 20, 72).message);
    assertTrue(b.line(0).isExcluded());
    assertTrue(b.line(3).isExcluded());
    assertEquals("4 lines flipped", e.exec(b, "FLIP zfirst zlast", 20, 72).message);
    assertFalse(b.line(0).isExcluded());

    // DELETE resolves the same range
    assertEquals("4 deleted", e.exec(b, "DELETE .zfirst .zlast", 20, 72).message);
    assertEquals(0, b.size());

    // empty file: the virtual labels do not point at an existing line
    assertEquals("Label .ZFIRST not found", e.exec(b, "LOCATE .zfirst", 20, 72).message);
    assertEquals("No data", e.exec(b, "DELETE .zfirst .zlast", 20, 72).message);
  }

  // ---- .ZF/.ZL: gli alias ISPF delle system label ----

  @Test public void zfAndZlAliasesResolveInEveryLabelCommand() {
    Buffer b = buf("one", "two", "three", "four");
    PrimaryEngine e = new PrimaryEngine();

    assertEquals("Located .ZF", e.exec(b, "LOCATE .zf", 20, 72).message);
    assertEquals(0, b.getCursorRow());
    assertEquals("Located .ZL", e.exec(b, "LOCATE .zl", 20, 72).message);
    assertEquals(3, b.getCursorRow());

    // con o senza il punto, come .ZFIRST/.ZLAST
    assertEquals(0, Positions.findLabel(b, ".zf"));
    assertEquals(3, Positions.findLabel(b, "zl"));

    // FIND usa lo stesso resolver: il range .ZF/.ZL copre tutto il file
    assertEquals("Found at line 3", e.exec(b, "FIND three .zf .zl", 20, 72).message);
    assertEquals("4 lines flipped", e.exec(b, "FLIP .zf .zl", 20, 72).message);
    assertEquals("4 deleted", e.exec(b, "DELETE .zf .zl", 20, 72).message);
    assertEquals(0, b.size());
  }

  @Test public void theAliasesAreNotUserLabels() {
    Buffer b = buf("one", "two");
    b.line(0).setLabel("ZL");
    b.line(1).setLabel("ZF");
    // .ZF/.ZL restano le system label: la prima e l'ultima riga, non i bookmark
    assertEquals(0, Positions.findLabel(b, ".ZF"));
    assertEquals(1, Positions.findLabel(b, ".ZL"));
  }

  // ---- REDO: estensione del clone, riapplica l'ultimo undo ----

  @Test public void redoReappliesTheLastUndoneChange() {
    Buffer b = buf("one");
    PrimaryEngine e = new PrimaryEngine();
    b.snapshot();
    b.setText(0, "two");
    b.touch();
    assertTrue(b.isDirty());
    assertTrue(b.undo());
    assertEquals("one", b.line(0).getText());
    assertFalse(b.isDirty());

    PrimaryEngine.Outcome o = e.exec(b, "REDO", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("Redone", o.message);
    assertEquals("two", b.line(0).getText());
    assertTrue(b.isDirty());
    // niente da rifare: un messaggio, non un errore
    PrimaryEngine.Outcome none = e.exec(b, "REDO", 20, 72);
    assertTrue(none.ok);
    assertEquals("Nothing to redo", none.message);
  }

  // ---- DELETE per il riferimento ISPF: ALL, X/NX, range di default ----

  @Test public void deleteAllRemovesEveryLineInOneUndoStep() {
    Buffer b = buf("uno", "due", "tre", "quattro");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "DELETE ALL", 20, 72);
    assertTrue(o.ok);
    assertEquals("4 deleted", o.message);
    assertEquals(0, b.size());
    assertTrue(b.isDirty());
    assertTrue(b.undo()); // un solo passo per tutto il blocco
    assertEquals(4, b.size());
    assertEquals("uno", b.line(0).getText());
    assertEquals("quattro", b.line(3).getText());
  }

  @Test public void delAllZfirstZlastIsTheDocumentedDeleteEverything() {
    Buffer b = buf("a", "b", "c");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "DEL ALL .ZFIRST .ZLAST", 20, 72);
    assertTrue(o.ok);
    assertEquals("3 deleted", o.message);
    assertEquals(0, b.size());
  }

  @Test public void deleteAllTakesTheExcludedLinesToo() {
    Buffer b = buf("a", "b", "c");
    b.line(1).setExcluded(true);
    assertEquals("3 deleted", new PrimaryEngine().exec(b, "DELETE ALL", 20, 72).message);
    assertEquals(0, b.size());
  }

  @Test public void deleteAllXRemovesOnlyTheExcludedLines() {
    Buffer b = buf("a", "b", "c", "d");
    b.line(1).setExcluded(true);
    b.line(3).setExcluded(true);
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "DELETE ALL X", 20, 72);
    assertTrue(o.ok);
    assertEquals("2 deleted", o.message);
    assertEquals(2, b.size());
    assertEquals("a", b.line(0).getText());
    assertEquals("c", b.line(1).getText());
  }

  @Test public void resetThenDeleteAllNxIsTheDocumentedDeleteEverything() {
    Buffer b = buf("a", "b", "c");
    b.line(1).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    // con la riga 2 ancora esclusa NX salva proprio quella
    assertEquals("2 deleted", e.exec(b, "DELETE ALL NX", 20, 72).message);
    assertEquals(1, b.size());
    assertEquals("b", b.line(0).getText());
    assertTrue(b.line(0).isExcluded()); // il flag viaggia con la riga
    // ricetta del manuale: RESET (niente piu' escluse) + DELETE ALL NX = tutto
    Buffer b2 = buf("a", "b", "c");
    b2.line(1).setExcluded(true);
    e.exec(b2, "RESET", 20, 72);
    assertEquals("3 deleted", e.exec(b2, "DELETE ALL NX", 20, 72).message);
    assertEquals(0, b2.size());
  }

  @Test public void deleteRangeIsInclusiveAndHonoursXAndNx() {
    Buffer b = buf("a", "b", "c", "d");
    b.line(0).setLabel("A");
    b.line(2).setLabel("B");
    b.line(1).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    // X: dentro .A .B sparisce solo la riga esclusa
    assertEquals("1 deleted", e.exec(b, "DELETE .A .B X", 20, 72).message);
    assertEquals(3, b.size());
    assertEquals("a", b.line(0).getText());
    assertEquals("c", b.line(1).getText());
    assertEquals("d", b.line(2).getText());

    // NX: restano le escluse (.A e .B sono inclusi: 2 righe non escluse)
    Buffer n = buf("a", "b", "c", "d");
    n.line(0).setLabel("A");
    n.line(2).setLabel("B");
    n.line(1).setExcluded(true);
    assertEquals("2 deleted", e.exec(n, "DELETE .A .B NX", 20, 72).message);
    assertEquals(2, n.size());
    assertEquals("b", n.line(0).getText());
    assertTrue(n.line(0).isExcluded());
    assertEquals("d", n.line(1).getText());
  }

  @Test public void deleteSameLabelTwiceDeletesOneLineAndHyphenRangeWorks() {
    Buffer b = buf("a", "b", "c", "d");
    b.line(1).setLabel("A");
    b.line(3).setLabel("B");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("1 deleted", e.exec(b, "DELETE .A .A", 20, 72).message);
    assertEquals(3, b.size());
    assertEquals("a", b.line(0).getText());
    assertEquals("c", b.line(1).getText());
    // la forma col trattino, come in SORT (buffer nuovo: .A e' stato cancellato)
    Buffer h = buf("a", "b", "c", "d");
    h.line(0).setLabel("A");
    h.line(2).setLabel("B");
    assertEquals("3 deleted", e.exec(h, "DELETE .A-.B", 20, 72).message);
    assertEquals(1, h.size());
    assertEquals("d", h.line(0).getText());
    // numero di riga (estensione del clone), anche misto a una label
    Buffer m = buf("a", "b", "c", "d");
    m.line(0).setLabel("A");
    assertEquals("3 deleted", new PrimaryEngine().exec(m, "DELETE .A 3", 20, 72).message);
    assertEquals(1, m.size());
    assertEquals("d", m.line(0).getText());
  }

  @Test public void deleteRefusesBareDeleteAndASingleLabel() {
    Buffer b = buf("a", "b");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome bare = e.exec(b, "DELETE", 20, 72);
    assertFalse(bare.ok);
    assertEquals("DELETE needs a range (e.g. DELETE .A .B) or ALL", bare.message);
    // un solo operando: il manuale dice di scrivere la stessa label due volte
    b.line(0).setLabel("A");
    PrimaryEngine.Outcome one = e.exec(b, "DELETE .A", 20, 72);
    assertFalse(one.ok);
    assertEquals("DELETE needs labela labelb (enter the same label twice to delete one line)",
        one.message);
    PrimaryEngine.Outcome oneAll = e.exec(b, "DELETE ALL .A", 20, 72);
    assertFalse(oneAll.ok);
    assertEquals("DELETE needs labela labelb (enter the same label twice to delete one line)",
        oneAll.message);
    assertEquals(2, b.size()); // nessuna riga toccata
    assertFalse(b.undo());
  }

  @Test public void deleteRefusesTheFindOnlyOperandsAndExtraOperands() {
    Buffer b = buf("a", "b", "c");
    b.line(0).setLabel("A");
    b.line(2).setLabel("B");
    PrimaryEngine e = new PrimaryEngine();
    for (String verb : new String[] { "NEXT", "FIRST", "PREV", "LAST" }) {
      PrimaryEngine.Outcome o = e.exec(b, "DELETE " + verb, 20, 72);
      assertFalse(o.ok, verb);
      assertEquals("DELETE does not accept " + verb, o.message);
    }
    PrimaryEngine.Outcome tail = e.exec(b, "DELETE .A .B FIRST", 20, 72);
    assertFalse(tail.ok);
    assertEquals("DELETE does not accept FIRST", tail.message);
    PrimaryEngine.Outcome extra = e.exec(b, "DELETE 1 2 3", 20, 72);
    assertFalse(extra.ok);
    assertEquals("Too many operands in DELETE", extra.message);
    PrimaryEngine.Outcome junk = e.exec(b, "DELETE FOO", 20, 72);
    assertFalse(junk.ok);
    assertEquals("Invalid DELETE operand 'FOO'", junk.message);
    PrimaryEngine.Outcome both = e.exec(b, "DELETE ALL X NX", 20, 72);
    assertFalse(both.ok);
    assertEquals("Specify either X or NX", both.message);
    assertEquals(3, b.size());
    assertFalse(b.undo());
  }

  @Test public void deleteRangeErrorsAreRedAndChangeNothing() {
    Buffer b = buf("a", "b");
    b.line(0).setLabel("B");
    b.line(1).setLabel("A");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome missing = e.exec(b, "DELETE .NOPE .A", 20, 72);
    assertFalse(missing.ok);
    assertEquals("Label .NOPE not found", missing.message);
    PrimaryEngine.Outcome reversed = e.exec(b, "DELETE .A .B", 20, 72);
    assertFalse(reversed.ok);
    assertEquals("Label range is reversed", reversed.message);
    PrimaryEngine.Outcome far = e.exec(b, "DELETE 1 99", 20, 72);
    assertFalse(far.ok);
    assertEquals("Line 99 out of range", far.message);
    PrimaryEngine.Outcome zero = e.exec(b, "DELETE 0 1", 20, 72);
    assertFalse(zero.ok);
    assertEquals("Line 0 out of range", zero.message);
    assertEquals(2, b.size());
    assertFalse(b.undo()); // nessuno snapshot su un range rifiutato
  }

  @Test public void deleteWithNothingMatchingTheFilterDeletesNothing() {
    Buffer b = buf("a", "b");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "DELETE ALL X", 20, 72);
    assertTrue(o.ok); // nessuna riga esclusa: non e' un errore, come EXCLUDE
    assertEquals("No lines to delete", o.message);
    assertEquals(2, b.size());
    assertFalse(b.undo());
  }

  @Test public void deleteOnAnEmptyBufferSaysNoData() {
    Buffer b = new Buffer();
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("No data", e.exec(b, "DELETE ALL", 20, 72).message);
    assertEquals("No data", e.exec(b, "DELETE .ZFIRST .ZLAST", 20, 72).message);
    assertEquals("No data", e.exec(b, "DEL ALL NX", 20, 72).message);
  }

  @Test public void deleteUndoRestoresTheRemovedRowsInPlace() {
    Buffer b = buf("r0", "r1", "r2", "r3", "r4");
    b.line(1).setExcluded(true);
    b.line(3).setExcluded(true);
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("3 deleted", e.exec(b, "DELETE ALL NX", 20, 72).message);
    assertEquals(2, b.size());
    assertEquals("r1", b.line(0).getText());
    assertEquals("r3", b.line(1).getText());
    assertTrue(b.undo());
    assertEquals(5, b.size());
    for (int i = 0; i < 5; i++) assertEquals("r" + i, b.line(i).getText());
    assertFalse(b.line(0).isExcluded());
    assertTrue(b.line(1).isExcluded());
    assertFalse(b.line(2).isExcluded());
    assertTrue(b.line(3).isExcluded());
  }

  // ---- CANCEL: the engine only asks to close; the controller asks the user ----

  @Test public void theCancelCommandAsksTheControllerToClose() {
    Buffer b = buf("una riga");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "CANCEL", 20, 72);
    assertTrue(o.ok);
    assertTrue(o.cancelExit, "the controller must close the editor");
    assertEquals("", o.message);
    // the command itself never touches the file
    assertEquals(1, b.size());
    assertFalse(b.isDirty());
  }

  @Test public void theCanAliasAsksTheControllerToClose() {
    Buffer b = buf("una riga");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "CAN", 20, 72);
    assertTrue(o.cancelExit);
    assertFalse(b.isDirty());
  }
}
