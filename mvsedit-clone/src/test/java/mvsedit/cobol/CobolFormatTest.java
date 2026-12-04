package mvsedit.cobol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Classification of a COBOL source line: fixed format indicators and code area. */
public class CobolFormatTest {
  /** Columns 1-6 (sequence area) plus a blank column 7. */
  private static final String AREA = "       ";

  @Test public void aBlankIndicatorIsCode() {
    assertTrue(CobolFormat.isFixed(AREA + "MOVE A TO B."));
    assertEquals(CobolFormat.Kind.CODE, CobolFormat.kind(AREA + "MOVE A TO B."));
    assertEquals("MOVE A TO B.", CobolFormat.codeArea(AREA + "MOVE A TO B."));
  }

  @Test public void bothCaseOfTheDebugIndicatorAreCode() {
    for (char d : new char[] { 'D', 'd' }) {
      String line = "      " + d + "DISPLAY 'X'.";
      assertTrue(CobolFormat.isFixed(line));
      assertEquals(CobolFormat.Kind.CODE, CobolFormat.kind(line));
      assertEquals("DISPLAY 'X'.", CobolFormat.codeArea(line));
      assertEquals("DISPLAY 'X'.", CobolFormat.codeAreaFixed(line));
    }
  }

  @Test public void starAndSlashAreCommentLines() {
    for (char c : new char[] { '*', '/' }) {
      String line = "      " + c + " 05 A PIC X(2).";
      assertTrue(CobolFormat.isComment(line));
      assertEquals(CobolFormat.Kind.COMMENT, CobolFormat.kind(line));
      assertEquals("", CobolFormat.codeArea(line));
      assertEquals("", CobolFormat.codeAreaFixed(line));
    }
  }

  @Test public void dashIsAContinuation() {
    String line = "      -       4).";
    assertTrue(CobolFormat.isFixed(line));
    assertEquals(CobolFormat.Kind.CONTINUATION, CobolFormat.kind(line));
    assertFalse(CobolFormat.isComment(line));
  }

  @Test public void anUnknownIndicatorIgnoresTheWholeLine() {
    String line = "      X 05 A PIC X(2).";
    assertTrue(CobolFormat.isFixed(line));
    assertEquals(CobolFormat.Kind.INVALID, CobolFormat.kind(line));
    assertEquals("", CobolFormat.codeArea(line));
    assertEquals("", CobolFormat.codeAreaFixed(line));
  }

  @Test public void aFixedLineWithAWrongIndicatorIsNotFreeFormat() {
    // The sequence area holds only blanks and digits: it can only be fixed.
    String line = "000100X05 A PIC X(2).";
    assertTrue(CobolFormat.isFixed(line));
    assertEquals(CobolFormat.Kind.INVALID, CobolFormat.kind(line));
  }

  @Test public void columnsOneToSixAndSeventyThreeAndBeyondAreIgnored() {
    StringBuilder sb = new StringBuilder("000100 05 A PIC X(2).");
    while (sb.length() < 72) sb.append(' ');
    sb.append(" 05 TAIL PIC X(9).");
    String code = CobolFormat.codeArea(sb.toString());
    assertEquals("05 A PIC X(2).", code);
    assertFalse(code.contains("TAIL"));
  }

  @Test public void anInlineCommentIsRemoved() {
    assertEquals("MOVE 1 TO A.", CobolFormat.codeArea(AREA + "MOVE 1 TO A. *> note"));
  }

  @Test public void aStarInsideALiteralIsNotAnInlineComment() {
    assertEquals("MOVE '*>' TO A.", CobolFormat.codeArea(AREA + "MOVE '*>' TO A."));
  }

  @Test public void aStarInTheSequenceAreaDoesNotCommentTheLine() {
    // Column 7 is blank: the entry starts at column 8, the '*' is sequence area.
    String line = "     * 05 A PIC X(2).";
    assertTrue(CobolFormat.isFixed(line));
    assertFalse(CobolFormat.isComment(line));
    assertEquals("05 A PIC X(2).", CobolFormat.codeAreaFixed(line));
  }

  @Test public void aFreeFormatLineHasNoIndicatorAndNoColumnLimit() {
    String line = "DISPLAY 'A VERY LONG FREE FORMAT LINE THAT GOES PAST COLUMN SEVENTY-TWO'.";
    assertFalse(CobolFormat.isFixed(line));
    assertEquals(CobolFormat.Kind.CODE, CobolFormat.kind(line));
    assertTrue(CobolFormat.codeArea(line).endsWith("SEVENTY-TWO'."));
  }

  @Test public void aFreeFormatCommentStartsWithAStar() {
    assertFalse(CobolFormat.isFixed("* free format comment"));
    assertTrue(CobolFormat.isComment("* free format comment"));
    assertFalse(CobolFormat.isComment("DISPLAY 'X'."));
  }

  @Test public void aShortLineIsFreeFormat() {
    assertFalse(CobolFormat.isFixed("MAIN."));
    assertEquals("MAIN.", CobolFormat.codeArea("MAIN."));
  }

  @Test public void aNullLineIsAComment() {
    assertTrue(CobolFormat.isComment(null));
    assertEquals("", CobolFormat.codeArea(null));
    assertFalse(CobolFormat.isFixed(null));
  }
}
