package mvsedit.prefix;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Line commands on the "n Line(s) not Displayed" message row run on the whole
 *  collapsed block: each expands into the row forms PrefixEngine understands. */
public class GapCommandsTest {
  // block = rows 2..4 (3 lines), like "EXCLUDE 3 4"
  private Map<Integer, String> ops(String raw) {
    GapCommands.Expansion x = GapCommands.expand(2, 4, raw);
    assertTrue(x.ok, "expected ok for '" + raw + "': " + x.message);
    return x.ops;
  }

  private void rejected(String raw) {
    GapCommands.Expansion x = GapCommands.expand(2, 4, raw);
    assertFalse(x.ok, "expected rejection for '" + raw + "'");
    assertTrue(x.message.contains("not valid on excluded block"), x.message);
  }

  @Test public void deleteRunsOnEveryRowOfTheBlock() {
    assertEquals("D", ops("D").get(2));
    assertEquals("D", ops("D").get(3));
    assertEquals("D", ops("D").get(4));
    assertEquals(3, ops("D").size());
    // the count on the message row is the block itself: rows deleted all the same
    assertEquals("D", ops("D3").get(4));
    assertEquals("D", ops("DD").get(3)); // block form reads the same
  }

  @Test public void showRunsOnEveryRowOfTheBlock() {
    for (String raw : new String[]{"S", "SS", " s"}) {
      Map<Integer, String> m = ops(raw);
      assertEquals(3, m.size(), raw);
      assertEquals("S", m.get(2), raw);
      assertEquals("S", m.get(4), raw);
    }
  }

  @Test public void firstShowsTheFirstRowsOfTheBlock() {
    assertEquals(1, ops("F").size());        // no count: one line, like ISPF
    assertEquals("S", ops("F").get(2));
    assertEquals(Map.of(2, "S", 3, "S"), ops("F2"));
    assertEquals(Map.of(2, "S", 3, "S", 4, "S"), ops("F3"));
    assertEquals(3, ops("F9").size());       // past the block: the whole block
  }

  @Test public void lastShowsTheLastRowsOfTheBlock() {
    assertEquals(1, ops("L").size());
    assertEquals("S", ops("L").get(4));      // last hidden row, not the first
    assertEquals(Map.of(3, "S", 4, "S"), ops("L2"));
    assertEquals(Map.of(2, "S", 3, "S", 4, "S"), ops("L3"));
    assertEquals(3, ops("L9").size());
  }

  @Test public void excludeOnTheMessageIsANoOp() {
    assertTrue(ops("X").isEmpty());
    assertTrue(ops("XX").isEmpty());
  }

  @Test public void copyBecomesCountedSourceForOneTarget() {
    Map<Integer, String> m = ops("C");
    assertEquals(1, m.size());
    assertEquals("C3", m.get(2)); // C[n] on the first row: n = block size
    assertEquals("C3", ops("CC").get(2)); // the block form expands identically
  }

  @Test public void moveBecomesCountedSourceForOneTarget() {
    assertEquals("M3", ops("M").get(2));
    assertEquals("M3", ops("MM").get(2));
  }

  @Test public void copyFallsBackToBlockPairWhenTooBigForSixCells() {
    GapCommands.Expansion x = GapCommands.expand(0, 99999, "C"); // "C100000" > 6 cells
    assertTrue(x.ok);
    assertEquals("CC", x.ops.get(0));
    assertEquals("CC", x.ops.get(99999));
  }

  @Test public void repeatBecomesBlockPairNeverLineByLine() {
    Map<Integer, String> m = ops("R");
    assertEquals("RR", m.get(2)); // block duplicated whole...
    assertEquals("RR", m.get(4)); // ...between its two ends
    assertEquals(2, m.size());
    assertEquals("RR", ops("RR").get(2));
    // the count is the number of copies: it must reach both marks
    assertEquals(Map.of(2, "RR3", 4, "RR3"), ops("R3"));
    assertEquals(Map.of(2, "RR2", 4, "RR2"), ops("RR2"));
  }

  @Test public void caseAndShiftRepeatPerRow() {
    assertEquals("UC", ops("UC").get(3));
    assertEquals("UC", ops("UC").get(4));
    assertEquals("LC", ops("lc").get(2));
    // the block spellings convert the whole hidden block, one row at a time
    assertEquals("UC", ops("UCC").get(3));
    assertEquals("UC", ops("ucuc").get(3));
    assertEquals("LC", ops("LCC").get(2));
    assertEquals("LC", ops("lclc").get(2));
    assertEquals(3, ops("UCC").size());
    assertEquals("<", ops("<").get(3));
    assertEquals("<2", ops("<<").get(3)); // << moves 2 columns in the engine
    assertEquals("<1", ops("<<1").get(3)); // explicit 1 must not fall back to default 2
    assertEquals(">4", ops(">4").get(2));
    assertEquals(">2", ops(">>").get(4));
    assertEquals("(", ops("(").get(3)); // column shift
    assertEquals("(2", ops("((").get(3));
    assertEquals(")3", ops(")3").get(4));
    assertEquals(")2", ops("))").get(2));
    assertEquals(3, ops("<").size());
  }

  @Test public void targetsAimAtTheBlock() {
    assertEquals("A", ops("A").get(4));    // after the last hidden row
    assertEquals("A2", ops("A2").get(4));  // count = times, kept
    assertEquals("B", ops("B").get(2));    // before the first hidden row
    assertEquals("O", ops("O").get(2));    // overlay starts at the block
    assertEquals("OO", ops("OO").get(2));
    assertEquals("OO", ops("OO").get(4)); // OO is a block: first and last receiving line
    assertEquals(2, ops("OO").size());
    assertEquals(1, ops("A").size());
  }

  @Test public void unsupportedCommandsAreRejected() {
    rejected("I");
    rejected("I5");
    rejected("TE");
    rejected("TF");
    rejected("TS");
    rejected("COLS");
    rejected("MASK");
    rejected(".LAB");
    GapCommands.Expansion x = GapCommands.expand(2, 4, "I5");
    assertTrue(x.message.contains("I5"), x.message); // shows what was typed
    assertTrue(x.ops.isEmpty());
  }

  @Test public void invalidPrefixKeepsEngineWording() {
    GapCommands.Expansion x = GapCommands.expand(2, 4, "Z");
    assertFalse(x.ok);
    assertEquals("Invalid prefix 'Z'", x.message);
  }

  @Test public void blankAndStaleMarksExpandToNothing() {
    assertTrue(GapCommands.expand(2, 4, "").ok);
    assertTrue(GapCommands.expand(2, 4, "   ").ok);
    assertTrue(GapCommands.expand(2, 4, " ").ops.isEmpty());
    assertTrue(GapCommands.expand(2, 4, null).ok);
    // block gone (undo/RESET un-excluded the rows): nothing runs, no error
    assertTrue(GapCommands.expand(-1, -1, "D").ok);
    assertTrue(GapCommands.expand(-1, -1, "D").ops.isEmpty());
    assertTrue(GapCommands.expand(4, 2, "D").ok);
    assertTrue(GapCommands.expand(4, 2, "D").ops.isEmpty());
  }

  @Test public void singleRowBlockBehavesLikeTheMessageItIs() {
    GapCommands.Expansion x = GapCommands.expand(7, 7, "C");
    assertTrue(x.ok);
    assertEquals("C1", x.ops.get(7));
    GapCommands.Expansion r = GapCommands.expand(7, 7, "R");
    assertEquals("R", r.ops.get(7)); // one line: the engine repeats it in place
    assertEquals("R2", GapCommands.expand(7, 7, "R2").ops.get(7)); // count kept
    GapCommands.Expansion d = GapCommands.expand(7, 7, "D");
    assertEquals(1, d.ops.size());
  }
}
