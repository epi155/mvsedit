package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Prefix cell layout: a typed line command stays left-aligned until Enter or
 *  a PF key closes the typing phase; then it right-aligns like a 3270 field. */
public class PrefixShowTest {
  private EditPanel panel() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("one"));
    b.getLines().add(new Line("two"));
    return new EditPanel(b);
  }

  @Test public void lineNumbersAndMarksRightAlign() {
    EditPanel p = panel();
    try {
      assertEquals("000001", p.prefixShow(0));
      p.getPrefixEdits().put(0, "C2");
      assertEquals("    C2", p.prefixShow(0));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void cursorMovesDoNotRightAlignATypedCommand() {
    EditPanel p = panel();
    try {
      p.getPrefixEdits().put(0, "C");
      p.setInPrefix(true);
      p.setPrefixTyping(true);
      assertEquals("C     ", p.prefixShow(0)); // still where it was typed
      // arrows/TAB/click only place the prefix cursor: the text does not move
      p.setPrefixCol(2);
      assertEquals("C     ", p.prefixShow(0));
      // leaving the prefix zone does not end the typing phase either
      p.setInPrefix(false);
      assertEquals("C     ", p.prefixShow(0));
      // Enter/PF: now it right-aligns
      p.setPrefixTyping(false);
      assertEquals("     C", p.prefixShow(0));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void everyTypedRowKeepsItsOwnLayoutUntilThePhaseEnds() {
    EditPanel p = panel();
    try {
      p.getPrefixEdits().put(1, "M");
      p.setGridRow(1);
      p.setInPrefix(true);
      p.setPrefixTyping(true);
      assertEquals("M     ", p.prefixShow(1));
      // a command typed on another row stays left-aligned too
      p.getPrefixEdits().put(0, "DD");
      p.setGridRow(0);
      p.setInPrefix(true);
      p.setPrefixTyping(true);
      assertEquals("DD    ", p.prefixShow(0));
      assertEquals("M     ", p.prefixShow(1));
      // moving the cursor back and forth changes nothing
      p.setGridRow(1);
      p.setPrefixCol(4);
      assertEquals("DD    ", p.prefixShow(0));
      assertEquals("M     ", p.prefixShow(1));
      // Enter/PF closes the phase for all of them
      p.setPrefixTyping(false);
      assertEquals("    DD", p.prefixShow(0));
      assertEquals("     M", p.prefixShow(1));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void changeFlagTakesTheFieldUnlessThereIsALabel() {
    EditPanel p = panel();
    try {
      p.getBuffer().line(0).setChangeFlag("==CHG>");
      assertEquals("==CHG>", p.prefixShow(0));
      assertEquals("000002", p.prefixShow(1));       // untouched rows keep the number
      p.getBuffer().line(0).setLabel("LOOP");        // the user's bookmark wins
      assertEquals(" .LOOP", p.prefixShow(0));
      p.getPrefixEdits().put(0, "D");                // a typed command wins over everything
      assertEquals("     D", p.prefixShow(0));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void pendingInsertShowsSixApostrophes() {
    EditPanel p = panel();
    try {
      p.getBuffer().line(1).setPendingInsert(true);
      p.getBuffer().line(1).setPendingMulti(true);    // I[n] batch: same marker
      assertEquals("''''''", p.prefixShow(1));       // no number while pending
      assertEquals("000001", p.prefixShow(0));
      p.getBuffer().line(1).setLabel("HERE");        // the pending mark wins over a bookmark
      assertEquals("''''''", p.prefixShow(1));
      p.getPrefixEdits().put(1, "d");                // a typed command still wins
      assertEquals("     D", p.prefixShow(1));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void pendingLineDoesNotShiftTheNumbersBelowIt() {
    EditPanel p = panel();
    try {
      p.getBuffer().getLines().add(new Line("three"));
      p.getBuffer().line(1).setPendingInsert(true);
      assertEquals("000001", p.prefixShow(0));
      assertEquals("''''''", p.prefixShow(1));
      assertEquals("000002", p.prefixShow(2));       // the pending line is not counted
      p.getBuffer().line(1).setPendingInsert(false); // committed: the next line shifts
      assertEquals("000003", p.prefixShow(2));
    } finally {
      p.stopBlink();
    }
  }
}
