package mvsedit.prefix;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ShiftOpsTest {
  private String trim(String s) { return s.stripTrailing(); }

  @Test public void columnShiftLeftMovesOnlyTheBoundedWindow() {
    // bounds 2..6: BCDEF -> DEF + two blanks; A and anything past col 6 stay put.
    assertEquals("ADEF", trim(ShiftOps.columnShift("ABCDEF", 2, 6, 2, false, 72)));
    assertEquals("abde fgh", trim(ShiftOps.columnShift("abcdefgh", 3, 5, 1, false, 72)));
  }

  @Test public void columnShiftRightDeletesAtTheRightBound() {
    assertEquals("A  BCD", trim(ShiftOps.columnShift("ABCDEF", 2, 6, 2, true, 72)));
    assertEquals("ab  cfgh", trim(ShiftOps.columnShift("abcdefgh", 3, 5, 2, true, 72)));
  }

  @Test public void columnShiftKeepsTextOutsideBounds() {
    assertEquals("XY  cdZ", trim(ShiftOps.columnShift("XYabcdZ", 3, 4, 2, true, 72)));
  }

  @Test public void dataShiftLeftKeepsLabelAndCommentColumns() {
    String in = "LOOP1:        while (i < 10) {        /* add j and i       */";
    ShiftOps.DataResult r = ShiftOps.dataShift(in, 1, 72, 7, false, 72);
    assertFalse(r.incomplete);
    assertTrue(r.text.startsWith("LOOP1: while (i < 10) {"), r.text);
    assertEquals(in.indexOf("/*"), r.text.indexOf("/*"));
  }

  @Test public void dataShiftLeftPullsIndentedBodyLeft() {
    String in = "              k = j + i;              /* running total      */";
    ShiftOps.DataResult r = ShiftOps.dataShift(in, 1, 72, 7, false, 72);
    assertFalse(r.incomplete);
    assertTrue(r.text.startsWith("       k = j + i;"), r.text);
    assertEquals(in.indexOf("/*"), r.text.indexOf("/*"));
  }

  @Test public void dataShiftRightIndentsBodyAndKeepsComment() {
    String in = "LOOP1:        while (i < 10) {        /* add j and i       */";
    ShiftOps.DataResult r = ShiftOps.dataShift(in, 1, 72, 7, true, 72);
    assertFalse(r.incomplete);
    assertTrue(r.text.startsWith("LOOP1:               while"), r.text);
    assertEquals(in.indexOf("/*"), r.text.indexOf("/*"));
  }

  @Test public void dataShiftLeftStopsAtTheLabelAndFlagsTheLine() {
    ShiftOps.DataResult r = ShiftOps.dataShift("LABEL: BODY", 1, 72, 5, false, 72);
    assertTrue(r.incomplete);
    assertEquals("LABEL: BODY", trim(r.text));
  }

  @Test public void dataShiftStopsBeforeCrossingTheRightBound() {
    ShiftOps.DataResult r = ShiftOps.dataShift("    BODY", 1, 8, 4, true, 72);
    assertTrue(r.incomplete);
    assertEquals("    BODY", trim(r.text));

    ShiftOps.DataResult ok = ShiftOps.dataShift("    BODY", 1, 10, 2, true, 72);
    assertFalse(ok.incomplete);
    assertEquals("      BODY", trim(ok.text));
  }

  @Test public void dataShiftLeavesWholeCommentLinesAlone() {
    ShiftOps.DataResult r = ShiftOps.dataShift("      * a comment", 1, 72, 2, false, 72);
    assertFalse(r.incomplete);
    assertEquals("      * a comment", trim(r.text));

    ShiftOps.DataResult atBound = ShiftOps.dataShift("* a comment", 1, 72, 2, false, 72);
    assertFalse(atBound.incomplete);
    assertEquals("* a comment", trim(atBound.text));

    // "//STEP" is JCL, not a comment: it must still be shifted.
    ShiftOps.DataResult jcl = ShiftOps.dataShift("//STEP1  EXEC PGM=X", 1, 72, 1, false, 72);
    assertFalse(jcl.incomplete);
    assertEquals("//STEP1 EXEC PGM=X", trim(jcl.text));
  }

  @Test public void dataShiftQuotedBlanksAreNotACommentSeparator() {
    String in = "    MOVE 'A  B' TO C";
    ShiftOps.DataResult r = ShiftOps.dataShift(in, 1, 72, 2, true, 72);
    assertFalse(r.incomplete);
    assertEquals("      MOVE 'A  B' TO C", trim(r.text));
  }

  @Test public void theRecordIsNotPaddedToTheRecordWidth() {
    // variable length records: the shift must not add trailing blanks
    ShiftOps.DataResult r = ShiftOps.dataShift("  CODE", 1, 80, 2, true, 80);
    assertFalse(r.incomplete);
    assertEquals("    CODE", r.text);
    assertEquals(8, r.text.length());
  }

  @Test public void theTextAfterTheRightBoundIsKept() {
    // bounds 1..5: the body does not fit until the right bound, so nothing moves
    // (the data shift never loses data) and the line is flagged
    ShiftOps.DataResult r = ShiftOps.dataShift("  AB   CDEFGH", 1, 5, 1, true, 40);
    assertTrue(r.incomplete);
    assertEquals("  AB   CDEFGH", r.text); // the tail is untouched
  }

  @Test public void theTextAfterTheRightBoundSurvivesAShiftThatFits() {
    // bounds 1..14: the body (columns 3..13) fits, the tail is copied unchanged
    ShiftOps.DataResult r = ShiftOps.dataShift("  AB   CDEFGH", 1, 14, 1, true, 40);
    assertFalse(r.incomplete);
    assertTrue(r.text.endsWith("CDEFGH"), r.text); // the tail is untouched
  }

  @Test public void theRecordWidthIsTheOuterLimit() {
    // the record is 3 chars wide: the body cannot move right
    ShiftOps.DataResult r = ShiftOps.dataShift("  A", 1, 80, 1, true, 3);
    assertTrue(r.incomplete);
    assertEquals("  A", r.text);
  }

  // ---- the BOUNDS window: only the data inside it takes part in the shift ----

  /** The example of the report: a COBOL comment marker in column 7 and a title. */
  private static final String TITLE = "      *            F U N Z I O N E   D E L  P R O G R A M M A    ";

  @Test public void aCommentLineIsNeverShifted() {
    // the '*' is in column 7, inside the window: the line is a comment
    ShiftOps.DataResult r = ShiftOps.dataShift(TITLE, 1, 80, 10, true, 80);
    assertFalse(r.incomplete);
    assertEquals(TITLE, r.text);
    ShiftOps.DataResult l = ShiftOps.dataShift(TITLE, 1, 80, 10, false, 80);
    assertFalse(l.incomplete);
    assertEquals(TITLE, l.text);
  }

  @Test public void aMarkerOutsideTheWindowStaysAndTheBodyMovesRigidly() {
    // BOUNDS 8..80: the '*' (column 7) is outside the window, so the line is not
    // a comment: the title is the body and it moves as a rigid block
    ShiftOps.DataResult r = ShiftOps.dataShift(TITLE, 8, 80, 10, true, 80);
    assertFalse(r.incomplete);
    assertEquals(6, r.text.indexOf('*'));            // the marker stays in column 7
    assertEquals(19 + 10, r.text.indexOf('F'));      // the body moved right by 10
    // the inner spacing of the title is untouched: "F U N Z I O N E   D E L"
    assertEquals(3, r.text.indexOf("D E L") - r.text.indexOf("N E") - 3);
  }

  @Test public void shiftingRightWithoutRoomMovesNothingAndFlagsTheLine() {
    // the limits 15..45 leave no room for the body (it starts in column 20)
    ShiftOps.DataResult r = ShiftOps.dataShift(TITLE, 15, 45, 10, true, 80);
    assertTrue(r.incomplete);
    assertEquals(TITLE, r.text); // nothing moved
  }

  @Test public void shiftingLeftStopsAtTheLeftBoundAndFlagsTheLine() {
    // the body starts in column 20, the left limit is column 15: only 5 columns
    // are available, so the shift is partial
    ShiftOps.DataResult r = ShiftOps.dataShift(TITLE, 15, 45, 10, false, 80);
    assertTrue(r.incomplete);
    assertEquals(14, r.text.indexOf('F'));           // the body reached the limit
    assertEquals(6, r.text.indexOf('*'));            // the marker did not move
    assertEquals(3, r.text.indexOf("D E L") - r.text.indexOf("N E") - 3);
  }

  @Test public void theBodyNeverCrossesTheLeftBound() {
    ShiftOps.DataResult r = ShiftOps.dataShift("        BODY", 4, 20, 10, false, 72);
    assertTrue(r.incomplete);
    assertTrue(r.text.indexOf("BODY") >= 3, r.text); // column 4 or later
  }

  @Test public void theLabelNeverMoves() {
    // LOOP1: is the label, the body follows it
    String in = "LOOP1:        while (i < 10) {";
    ShiftOps.DataResult r = ShiftOps.dataShift(in, 1, 72, 7, true, 72);
    assertFalse(r.incomplete);
    assertTrue(r.text.startsWith("LOOP1:"), r.text);
    assertTrue(r.text.indexOf("while") == 14 + 7, r.text);
  }

  @Test public void aLabelOutsideTheWindowStaysToo() {
    // the label is in column 1, the window starts at column 10
    String in = "LOOP1:        while (i < 10) {";
    ShiftOps.DataResult r = ShiftOps.dataShift(in, 10, 72, 7, true, 72);
    assertFalse(r.incomplete);
    assertTrue(r.text.startsWith("LOOP1:"), r.text);
    assertEquals(14 + 7, r.text.indexOf("while"), r.text);
  }

  @Test public void theInlineCommentKeepsItsColumn() {
    String in = "    k = j + i;        /* running total */";
    ShiftOps.DataResult r = ShiftOps.dataShift(in, 1, 72, 4, true, 72);
    assertFalse(r.incomplete);
    assertEquals(in.indexOf("/*"), r.text.indexOf("/*"));
    assertTrue(r.text.startsWith("        k = j + i;"), r.text);
  }

  @Test public void aRunOfBlanksInsideTheBodyIsNotAComment() {
    // "F U N Z I O N E   D E L": the three blanks are part of the title
    String in = "      *            F U N Z I O N E   D E L  P R O G R A M M A    ";
    ShiftOps.DataResult r = ShiftOps.dataShift(in, 8, 80, 10, true, 80);
    assertEquals(3, r.text.indexOf("D E L") - r.text.indexOf("N E") - 3);
  }
}
