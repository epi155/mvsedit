package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The {@code TS} prefix command (ISPF Text Split): the marked line is cut at
 * the cursor, n pending blank lines go between the two halves, the tail becomes
 * the following line and the caret stays on the head at the cut.
 */
public class TsCommandTest {

  private static final String SRC = "* crea lista giacenza_magazzino";

  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  private PrefixEngine.Result ts(Buffer b, String mark, int splitRow, int splitCol) {
    Map<Integer, String> m = new HashMap<>();
    m.put(0, mark);
    return new PrefixEngine().apply(b, m, splitRow, splitCol);
  }

  @Test public void splitsTheLineAtTheCaret() {
    Buffer b = buf(SRC, "seconda riga");
    PrefixEngine.Result r = ts(b, "TS", 0, 13);
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertEquals("* crea lista ", b.line(0).getText());
    assertEquals("", b.line(1).getText());
    assertEquals("giacenza_magazzino", b.line(2).getText());
    assertEquals("seconda riga", b.line(3).getText()); // the rest of the file follows
    assertEquals(0, r.cursorRow);
    assertEquals(13, r.cursorCol);
    assertEquals("Text split at column 14", r.message);
  }

  @Test public void theBlankRowBetweenTheHalvesIsAPendingBatch() {
    Buffer b = buf(SRC);
    ts(b, "TS", 0, 13);
    assertTrue(b.line(1).isPendingInsert());
    assertTrue(b.line(1).isPendingMulti());
    assertFalse(b.line(2).isPendingInsert());
    assertTrue(InsertPending.hasMulti(b));
  }

  @Test public void theHeadIsChanged() {
    Buffer b = buf(SRC);
    ts(b, "TS", 0, 13);
    assertTrue(b.line(0).isChanged());
    assertTrue(b.isDirty());
  }

  @Test public void theNextEnterDropsAnUntouchedBlankRow() {
    Buffer b = buf(SRC);
    ts(b, "TS", 0, 13);
    InsertPending.MultiResult m = InsertPending.finalizeMulti(b, 0, 13);
    assertNotNull(m);
    assertEquals(2, b.size());
    assertEquals("* crea lista ", b.line(0).getText());
    assertEquals("giacenza_magazzino", b.line(1).getText());
    assertEquals(0, m.row);
    assertEquals(13, m.col);
  }

  @Test public void theNextEnterKeepsTextTypedOnTheBlankRow() {
    Buffer b = buf(SRC);
    ts(b, "TS", 0, 13);
    b.line(1).setText("nuovo materiale");
    InsertPending.finalizeMulti(b, 1, 0);
    assertEquals(3, b.size());
    assertEquals("* crea lista ", b.line(0).getText());
    assertEquals("nuovo materiale", b.line(1).getText());
    assertFalse(b.line(1).isPendingInsert());
    assertEquals("giacenza_magazzino", b.line(2).getText());
  }

  @Test public void ts3InsertsThreeBlankRows() {
    Buffer b = buf(SRC);
    PrefixEngine.Result r = ts(b, "TS3", 0, 13);
    assertTrue(r.ok, r.message);
    assertEquals(5, b.size());
    assertEquals("* crea lista ", b.line(0).getText());
    for (int i = 1; i <= 3; i++) {
      assertTrue(b.line(i).isPendingInsert(), "row " + i);
      assertEquals("", b.line(i).getText());
    }
    assertEquals("giacenza_magazzino", b.line(4).getText());
    assertEquals(13, r.cursorCol);
  }

  @Test public void ts0StillKeepsOneBlankRow() {
    Buffer b = buf(SRC);
    ts(b, "TS0", 0, 13);
    assertEquals(3, b.size());
    assertTrue(b.line(1).isPendingInsert());
  }

  @Test public void theWholeLineMovesDownWhenTheCaretIsNotInTheText() {
    Buffer b = buf(SRC);
    PrefixEngine.Result r = ts(b, "TS", -1, 13); // caret in the prefix area
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size());
    assertEquals("", b.line(0).getText());
    assertTrue(b.line(1).isPendingInsert());
    assertEquals(SRC, b.line(2).getText());
    assertEquals(0, r.cursorCol);
  }

  @Test public void onlyTheMarkedRowUsesTheCaretColumn() {
    Buffer b = buf(SRC, "seconda");
    PrefixEngine.Result r = ts(b, "TS", 1, 2); // caret on another line
    assertTrue(r.ok, r.message);
    assertEquals("", b.line(0).getText());
    assertEquals(SRC, b.line(2).getText());
    assertEquals("seconda", b.line(3).getText());
    assertEquals(0, r.cursorCol);
  }

  @Test public void splittingPastTheEndLeavesAnEmptyTail() {
    Buffer b = buf("abc", "x");
    PrefixEngine.Result r = ts(b, "TS", 0, 99);
    assertTrue(r.ok, r.message);
    assertEquals("abc", b.line(0).getText());
    assertTrue(b.line(1).isPendingInsert());
    assertEquals("", b.line(2).getText());
    assertEquals(3, r.cursorCol);
  }

  @Test public void thePlainApplyUsesTheBufferCaret() {
    Buffer b = buf(SRC);
    b.setCursorRow(0);
    b.setCursorCol(13);
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "TS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m);
    assertEquals("* crea lista ", b.line(0).getText());
    assertEquals("giacenza_magazzino", b.line(2).getText());
    assertEquals(13, r.cursorCol);
  }

  @Test public void tsAndInsertOnAnotherRowBothRun() {
    Buffer b = buf("A", "B", "C");
    Map<Integer, String> m = new HashMap<>();
    m.put(2, "TS");
    m.put(0, "I");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m, 2, 0);
    assertTrue(r.ok, r.message);
    assertEquals(6, b.size());
    assertEquals("A", b.line(0).getText());
    assertTrue(b.line(1).isPendingInsert());  // the I pending line
    assertEquals("B", b.line(2).getText());
    assertEquals("", b.line(3).getText());    // the split head
    assertTrue(b.line(4).isPendingInsert());  // the TS blank row
    assertEquals("C", b.line(5).getText());   // the split tail
  }

  @Test public void theCaretGoesOnTheHeadAtTheCut() {
    Buffer b = buf("prima", SRC);
    Map<Integer, String> m = new HashMap<>();
    m.put(1, "TS");
    PrefixEngine.Result r = new PrefixEngine().apply(b, m, 1, 6);
    assertTrue(r.ok, r.message);
    assertEquals(1, r.cursorRow);
    assertEquals(6, r.cursorCol);
    assertEquals("* crea", b.line(1).getText());
  }

  @Test public void closingTheTextSplitRestoresTheLineNumbers() {
    // il caso segnalato: TS e poi Enter sulla riga pendente vuota. La riga
    // sparisce dalla lista senza toccare nessun flag, quindi il numero del
    // prefisso (e il contatore della status bar) non deve restare "consumato":
    // due righe con lo stesso numero
    Buffer b = buf("/ Copyright (C)", "/ INSURANCE ONLINE S.p.A.", "/ Via traversagna 48");
    Map<Integer, String> m = new HashMap<>();
    m.put(1, "TS");
    new PrefixEngine().apply(b, m, 1, 12);
    assertEquals(1, b.displayNumber(0));
    assertEquals(2, b.displayNumber(1));
    assertEquals(2, b.displayNumber(2)); // la riga pendente non consuma il numero
    assertEquals(3, b.displayNumber(3)); // la coda ha gia' il suo numero
    InsertPending.MultiResult r = InsertPending.finalizeMulti(b, 2, 0);
    assertNotNull(r);
    assertEquals(1, r.removed);
    assertEquals(4, b.size());
    assertEquals(2, b.displayNumber(1)); // head
    assertEquals(3, b.displayNumber(2)); // la coda: 3, non 2
    assertEquals(4, b.displayNumber(3));
    assertNoDuplicateNumbers(b);
  }

  @Test public void aTextSplitWithTwoBlanksOneFilledKeepsTheNumbersInOrder() {
    Buffer b = buf("head tail", "after");
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "TS2");
    new PrefixEngine().apply(b, m, 0, 4);
    // 0 head, 1 pendente, 2 pendente, 3 " tail", 4 "after"
    assertEquals(5, b.size());
    assertEquals(1, b.displayNumber(0));
    assertEquals(1, b.displayNumber(1));
    assertEquals(1, b.displayNumber(2));
    assertEquals(2, b.displayNumber(3));
    assertEquals(3, b.displayNumber(4));
    b.line(1).setText("scritto");            // la prima riga pendente tiene il testo
    InsertPending.MultiResult r = InsertPending.finalizeMulti(b, 1, 0);
    assertNotNull(r);
    assertEquals(1, r.kept);
    assertEquals(1, r.removed);
    assertEquals(4, b.size());
    assertEquals("head", b.line(0).getText());
    assertEquals("scritto", b.line(1).getText());
    assertEquals(" tail", b.line(2).getText());
    assertEquals("after", b.line(3).getText());
    assertNoDuplicateNumbers(b);
    assertEquals(1, b.displayNumber(0));
    assertEquals(2, b.displayNumber(1));
    assertEquals(3, b.displayNumber(2));
    assertEquals(4, b.displayNumber(3));
  }

  private static void assertNoDuplicateNumbers(Buffer b) {
    Set<Integer> seen = new HashSet<>();
    for (int i = 0; i < b.size(); i++) {
      int n = b.displayNumber(i);
      assertTrue(seen.add(n), "numero " + n + " duplicato alla riga " + i);
    }
  }
}
