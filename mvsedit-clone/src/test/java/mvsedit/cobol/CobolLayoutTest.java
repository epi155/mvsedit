package mvsedit.cobol;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Parser and layout of a fixed-format COBOL copybook. */
public class CobolLayoutTest {

  /** Columns 1-6 (sequence/comment area) plus the blank column 7. */
  static final String AREA = "       ";

  private static CobolLayout parse(String... codes) {
    List<String> lines = new ArrayList<>();
    for (String c : codes) lines.add(AREA + c);
    return CobolLayout.parse(lines);
  }

  private static CobolLayout parseLines(String... lines) {
    return CobolLayout.parse(Arrays.asList(lines));
  }

  /** A line whose code area stops at column 72 and whose tail starts at 73. */
  private static String at73(String code, String tail) {
    StringBuilder sb = new StringBuilder(AREA).append(code);
    while (sb.length() < 72) sb.append(' ');
    return sb.append(tail).toString();
  }

  private static CobolLayout.Field field(CobolLayout l, String name) {
    for (CobolLayout.Field f : l.allFields()) {
      if (f.name.equalsIgnoreCase(name)) return f;
    }
    return null;
  }

  @Test public void positionsAndTypesOfTheExampleRecord() {
    CobolLayout l = parse(
        "01 CUSTOMER-RECORD.",
        "   05 CUST-ID PIC X(08).",
        "   05 CUST-NAME PIC X(30).",
        "   05 ADDRESS.",
        "      10 STREET PIC X(25).",
        "      10 CITY PIC X(20).",
        "      10 ZIP PIC X(05).",
        "   05 BALANCE PIC S9(7)V99 COMP-3.",
        "   05 ITEM-COUNT PIC 9(03) COMP.",
        "   05 ITEM-TABLE OCCURS 5.",
        "      10 ITEM-CODE PIC X(04).",
        "      10 ITEM-QTY PIC 9(05).",
        "   05 ALT-ID REDEFINES CUST-ID.",
        "      10 ALT-PREFIX PIC X(02).",
        "      10 ALT-NUMBER PIC X(06).");
    assertEquals(1, l.roots.size());
    CobolLayout.Field rec = l.roots.get(0);
    assertEquals("CUSTOMER-RECORD", rec.name);
    assertEquals(1, rec.start);
    assertEquals(140, rec.length);
    assertEquals(140, rec.end);
    assertEquals(15, l.fieldCount(rec));

    assertEquals(1, field(l, "CUST-ID").start);
    assertEquals(8, field(l, "CUST-ID").length);
    assertEquals("AN", field(l, "CUST-ID").type());
    assertEquals(9, field(l, "CUST-NAME").start);
    assertEquals(38, field(l, "CUST-NAME").end);
    assertEquals(39, field(l, "ADDRESS").start);
    assertEquals(50, field(l, "ADDRESS").length);
    assertEquals(39, field(l, "STREET").start);
    assertEquals(64, field(l, "CITY").start);
    assertEquals(84, field(l, "ZIP").start);
    assertEquals(89, field(l, "BALANCE").start);
    assertEquals(5, field(l, "BALANCE").length); // (9 + 2) / 2
    assertEquals("PD", field(l, "BALANCE").type());
    assertEquals(94, field(l, "ITEM-COUNT").start);
    assertEquals(2, field(l, "ITEM-COUNT").length);
    assertEquals(96, field(l, "ITEM-TABLE").start);
    assertEquals(9, field(l, "ITEM-TABLE").length);
    assertEquals(45, field(l, "ITEM-TABLE").totalLength);
    assertEquals(140, field(l, "ITEM-TABLE").end);
    assertEquals(96, field(l, "ITEM-CODE").start);
    assertEquals(100, field(l, "ITEM-QTY").start);
    // REDEFINES restarts at the redefined item and does not advance the record
    assertEquals(1, field(l, "ALT-ID").start);
    assertEquals(8, field(l, "ALT-ID").length);
    assertEquals(1, field(l, "ALT-PREFIX").start);
    assertEquals(3, field(l, "ALT-NUMBER").start);
    assertEquals(140, rec.end);
  }

  @Test public void nestedOccursMultiply() {
    CobolLayout l = parse(
        "01 R.",
        "   05 G OCCURS 2.",
        "      10 H OCCURS 3.",
        "         15 F PIC X(02).");
    CobolLayout.Field g = field(l, "G");
    assertEquals(6, g.length);       // 3 * 2
    assertEquals(12, g.totalLength); // * 2 occurrences
    assertEquals(1, field(l, "F").start);
    assertEquals(12, q(l).length);
  }

  private static CobolLayout.Field q(CobolLayout l) { return l.roots.get(0); }

  @Test public void longRedefinesWidensTheGroup() {
    CobolLayout l = parse(
        "01 R.",
        "   05 SHORT PIC X(2).",
        "   05 LONGER REDEFINES SHORT PIC X(6).");
    assertEquals(6, l.roots.get(0).length);
    assertEquals(1, field(l, "LONGER").start);
    assertEquals(6, field(l, "LONGER").length);
  }

  @Test public void computationalSizes() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC 9(4) COMP.",
        "   05 B PIC 9(9) COMP.",
        "   05 C PIC 9(18) COMP.",
        "   05 D PIC S9(7)V99 COMP-3.",
        "   05 E COMP-1.",
        "   05 F COMP-2.",
        "   05 G PIC X(02) BINARY-CHAR.",
        "   05 H PIC X(02) BINARY-SHORT.",
        "   05 I PIC X(02) BINARY-LONG.",
        "   05 J PIC X(02) BINARY-DOUBLE.");
    assertEquals(2, field(l, "A").length);
    assertEquals(4, field(l, "B").length);
    assertEquals(8, field(l, "C").length);
    assertEquals(5, field(l, "D").length);
    assertEquals(4, field(l, "E").length);
    assertEquals(8, field(l, "F").length);
    assertEquals(1, field(l, "G").length);
    assertEquals(2, field(l, "H").length);
    assertEquals(4, field(l, "I").length);
    assertEquals(8, field(l, "J").length);
  }

  @Test public void displayNationalAndPointerSizes() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC X(10).",
        "   05 B PIC N(10).",
        "   05 C PIC X(10) NATIONAL.",
        "   05 D PIC X(10) DISPLAY-1.",
        "   05 E POINTER.",
        "   05 F INDEX.",
        "   05 G PIC S9(4) SIGN SEPARATE.",
        "   05 H PIC 9(3) DISPLAY.");
    assertEquals(10, field(l, "A").length);
    assertEquals(20, field(l, "B").length);
    assertEquals(20, field(l, "C").length);
    assertEquals(20, field(l, "D").length);
    assertEquals(4, field(l, "E").length);
    assertEquals(4, field(l, "F").length);
    assertEquals(5, field(l, "G").length);
    assertEquals(3, field(l, "H").length);
    assertEquals("NA", field(l, "B").type());
    assertEquals("NA", field(l, "C").type());
    assertEquals("DB", field(l, "D").type());
  }

  @Test public void signLeadingAndTrailingSeparate() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC S9999 DISPLAY SIGN LEADING SEPARATE.",
        "   05 B PIC S9999 SIGN LEADING SEPARATE.",
        "   05 C PIC S9999 DISPLAY SIGN TRAILING SEPARATE.",
        "   05 D PIC S9999 SIGN TRAILING SEPARATE.",
        "   05 E PIC S9999.",
        "   05 F PIC S9(4) SIGN SEPARATE.",
        "   05 G PIC S9(4) SIGN IS LEADING SEPARATE.");
    // SEPARATE adds the sign byte in either position; an embedded sign does not.
    assertEquals(5, field(l, "A").length);
    assertEquals(5, field(l, "B").length);
    assertEquals(5, field(l, "C").length);
    assertEquals(5, field(l, "D").length);
    assertEquals(4, field(l, "E").length);
    assertEquals(5, field(l, "F").length);
    assertEquals(5, field(l, "G").length);
    assertEquals("S9(4) SIGN LEADING SEPARATE", field(l, "A").clausesText());
    assertEquals("S9(4) SIGN LEADING SEPARATE", field(l, "B").clausesText());
    assertEquals("S9(4) SIGN TRAILING SEPARATE", field(l, "C").clausesText());
    assertEquals("S9(4) SIGN TRAILING SEPARATE", field(l, "D").clausesText());
    assertEquals("S9(4)", field(l, "E").clausesText());
    assertEquals("S9(4) SIGN TRAILING SEPARATE", field(l, "F").clausesText());
    assertEquals("S9(4) SIGN LEADING SEPARATE", field(l, "G").clausesText());
  }

  @Test public void computationalAliases() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC 9(10) COMPUTATIONAL-1.",
        "   05 B COMPUTATIONAL-2.",
        "   05 C PIC 9(5) COMPUTATIONAL-3.",
        "   05 D PIC 9(5) COMPUTATIONAL-4.",
        "   05 E PIC 9(5) COMPUTATIONAL-5.");
    assertEquals(4, field(l, "A").length);
    assertEquals(8, field(l, "B").length);
    assertEquals(3, field(l, "C").length);
    assertEquals(4, field(l, "D").length);
    assertEquals(4, field(l, "E").length);
    assertEquals("FP", field(l, "A").type());
    assertEquals("FP", field(l, "B").type());
  }

  @Test public void bitAndObjectReferenceAreUnsupported() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A USAGE BIT.",
        "   05 B OBJECT REFERENCE.");
    assertTrue(field(l, "A").unsupported);
    assertTrue(field(l, "B").unsupported);
    assertEquals("BIT", field(l, "A").usage);
    assertEquals("OBJECT REFERENCE", field(l, "B").usage);
    assertEquals("??", field(l, "A").type());
    assertEquals("??", field(l, "B").type());
  }

  @Test public void fileManagerTypeCodes() {
    CobolLayout l = parse(
        "01 R.",
        "   05 X1 PIC X(10).",
        "   05 A1 PIC A(10).",
        "   05 X2 PIC X(39).",
        "   05 A2 PIC A(9).",
        "   05 Z2 PIC 9(39).",
        "   05 Z1 PIC S9(4)V99.",
        "   05 BI1 PIC S9(4) COMP.",
        "   05 PD1 PIC S9(4)V99 COMP-3.",
        "   05 FP1 COMP-1.",
        "   05 FP2 COMP-2.",
        "   05 DB1 PIC G(10).",
        "   05 DB2 PIC X(10) DISPLAY-1.",
        "   05 NA1 PIC N(10).",
        "   05 NA2 PIC X(10) NATIONAL.",
        "   05 PT1 POINTER.",
        "   05 IX1 INDEX.");
    assertEquals("GR", l.roots.get(0).type());
    assertEquals("AN", field(l, "X1").type());
    assertEquals("AN", field(l, "A1").type());
    assertEquals("AN", field(l, "X2").type(), "the 9 in X(39) is a count, not a digit");
    assertEquals("AN", field(l, "A2").type(), "the 9 in A(9) is a count, not a digit");
    assertEquals("ZD", field(l, "Z2").type());
    assertEquals("ZD", field(l, "Z1").type());
    assertEquals("BI", field(l, "BI1").type());
    assertEquals("PD", field(l, "PD1").type());
    assertEquals("FP", field(l, "FP1").type());
    assertEquals("FP", field(l, "FP2").type());
    assertEquals("DB", field(l, "DB1").type());
    assertEquals("DB", field(l, "DB2").type());
    assertEquals("NA", field(l, "NA1").type());
    assertEquals("NA", field(l, "NA2").type());
    assertEquals("PT", field(l, "PT1").type());
    assertEquals("IX", field(l, "IX1").type());
    // PIC G is DBCS: two bytes per position.
    assertEquals(20, field(l, "DB1").length);
  }

  /** A 9 inside a repeat count (X(039)) is a count, not a decimal position. */
  @Test public void fillerWithNineInTheCountStaysAlphanumeric() {
    CobolLayout l = parse(
        "01 ORANGE.",
        "   05 SILVER PIC 9(003).",
        "   05 GOLD.",
        "      10 GOLDENROD PIC 9(001).",
        "      10 FILLER PIC X(039).");
    CobolLayout.Field filler = field(l, "FILLER");
    assertEquals("AN", filler.type());
    assertEquals("X(39)", filler.picture);
    assertEquals(39, filler.length);
    assertEquals("ZD", field(l, "SILVER").type());
    assertEquals("ZD", field(l, "GOLDENROD").type());
  }

  @Test public void editedPicturesCountTheirPositions() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC ZZZ,ZZZ.99.",
        "   05 B PIC +9(5).",
        "   05 C PIC 9(3)CR.",
        "   05 D PIC 9(3)DB.");
    assertEquals(10, field(l, "A").length);
    assertEquals(6, field(l, "B").length);
    assertEquals(5, field(l, "C").length);
    assertEquals(5, field(l, "D").length);
  }

  @Test public void conditionsAndRenamesAreNotStorage() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC X.",
        "      88 A-ON VALUE 'Y'.",
        "   66 ALIAS RENAMES A.");
    assertEquals(2, l.fieldCount(l.roots.get(0)));
    assertNull(field(l, "A-ON"));
    assertNull(field(l, "ALIAS"));
    assertEquals(2, l.conditionLine("A-ON"));
  }

  @Test public void aLevel77IsARecordOfItsOwn() {
    CobolLayout l = parse(
        "77 TOTAL PIC 9(5) COMP-3.",
        "01 R.",
        "   05 A PIC X.");
    assertEquals(2, l.roots.size());
    assertEquals("TOTAL", l.roots.get(0).name);
    assertEquals(1, l.roots.get(0).start);
    assertEquals(3, l.roots.get(0).length); // (5 + 2) / 2
  }

  @Test public void copyIsReportedAndSyncIsIgnored() {
    CobolLayout l = parse(
        "01 R.",
        "   COPY OTHER-REC.",
        "   05 A PIC X(2) SYNC.");
    assertEquals(1, l.copyLine); // 0-based: second line
    assertTrue(l.syncIgnored);
    assertEquals(2, field(l, "A").length); // no alignment applied
  }

  @Test public void copyIsReportedOnlyInsideTheParsedRange() {
    List<String> lines = List.of(
        AREA + "01 FIRST.",
        AREA + "   COPY BEFORE.",
        AREA + "01 SECOND.",
        AREA + "   05 A PIC X(2).",
        AREA + "   COPY AFTER.");
    assertEquals(4, CobolLayout.parseRange(lines, 2, 5).copyLine);
    assertEquals(-1, CobolLayout.parseRange(lines, 2, 3).copyLine);
  }

  @Test public void execSqlBlocksAreSkipped() {
    CobolLayout l = parse(
        "EXEC SQL DECLARE T TABLE",
        "  (A CHAR(10)) END-EXEC.",
        "01 R.",
        "   05 A PIC X(3).");
    assertEquals(1, l.roots.size());
    assertEquals(3, field(l, "A").length);
  }

  @Test public void fixedFormatWithSequenceNumbersAndContinuation() {
    CobolLayout l = parseLines(
        "000100 01 R.",
        "000200     05 A PIC X(",
        "000300-       4).");
    assertEquals(4, field(l, "A").length);
  }

  @Test public void aWholeProgramIsScannedBetweenTheDivisions() {
    CobolLayout l = parse(
        "IDENTIFICATION DIVISION.",
        "PROGRAM-ID. DEMO.",
        "DATA DIVISION.",
        "WORKING-STORAGE SECTION.",
        "01 R.",
        "   05 A PIC X(7).",
        "PROCEDURE DIVISION.",
        "01 NOT-DATA PIC X(99).");
    assertEquals(1, l.roots.size());
    assertEquals(7, field(l, "A").length);
    assertNull(field(l, "NOT-DATA"));
  }

  @Test public void columnsOneToSixAreIgnored() {
    // "JUNK01" is a sequence/comment area; the entry is the level 05 at col 8.
    CobolLayout l = parseLines("JUNK01 05 A PIC X(2).");
    assertNull(field(l, "JUNK01"));
    assertEquals(2, field(l, "A").length);
  }

  @Test public void commentIndicatorInColumnSevenSkipsTheLine() {
    CobolLayout l = parseLines(
        AREA + "01 R.",
        "      * 05 FAKE PIC X(99).",
        "      / 05 ALSO-FAKE PIC X(99).",
        AREA + "   05 A PIC X(2).");
    assertNull(field(l, "FAKE"));
    assertNull(field(l, "ALSO-FAKE"));
    assertEquals(2, field(l, "A").length);
    assertEquals(1, l.roots.size());
  }

  @Test public void debugIndicatorLinesAreCode() {
    for (char d : new char[] { 'D', 'd' }) {
      CobolLayout l = parseLines(
          AREA + "01 R.",
          "      " + d + "   05 A PIC X(4).",
          "      " + d + "   05 B PIC 9(2).");
      assertEquals(4, field(l, "A").length);
      assertEquals(2, field(l, "B").length);
    }
  }

  @Test public void aWrongIndicatorIgnoresTheWholeLine() {
    CobolLayout l = parseLines(
        AREA + "01 R.",
        "      X   05 FAKE PIC X(99).",
        AREA + "   05 A PIC X(2).");
    assertNull(field(l, "FAKE"));
    assertEquals(2, field(l, "A").length);
  }

  @Test public void aStarInColumnsOneToSixIsNotAComment() {
    // Only column 7 marks a comment: the '*' below is sequence area.
    CobolLayout l = parseLines(
        AREA + "01 R.",
        "     *   05 A PIC X(3).");
    assertEquals(3, field(l, "A").length);
  }

  @Test public void columnsSeventyThreeAndBeyondAreIgnored() {
    CobolLayout l = parseLines(
        AREA + "01 R.",
        at73("   05 A PIC X(2).", " 05 FAKE PIC X(99)."));
    assertNull(field(l, "FAKE"));
    assertEquals(2, field(l, "A").length);
  }

  @Test public void aLineWithoutTheCodeAreaIsIgnored() {
    // Only five columns: the whole line is in the sequence/comment area.
    CobolLayout l = parseLines("01 R.", AREA + "01 REAL.", AREA + "   05 A PIC X.");
    assertEquals(1, l.roots.size());
    assertEquals("REAL", l.roots.get(0).name);
  }

  @Test public void recordOfAnItemIsItsLevel01() {
    CobolLayout l = parse(
        "01 REC-A.",
        "   05 COMMON PIC X(2).",
        "01 REC-B.",
        "   05 COMMON PIC X(3).");
    CobolLayout.Field common = field(l, "COMMON");
    assertEquals("REC-A", l.recordOf(common).name);
  }

  // ------------------------------------------------- picture normalization

  @Test public void aPlainPictureUsesTheParenthesizedNotation() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC 9999999999999V99.",
        "   05 B PIC XXXX.",
        "   05 C PIC S9999.",
        "   05 D PIC A(00005).");
    assertEquals("9(13)V9(2)", field(l, "A").picture);
    assertEquals(15, field(l, "A").length);
    assertEquals("X(4)", field(l, "B").picture);
    assertEquals("S9(4)", field(l, "C").picture);
    assertEquals("A(5)", field(l, "D").picture);
  }

  @Test public void pictureRepeatCountsLoseTheirLeadingZeros() {
    CobolLayout l = parse("01 R.", "   05 A PIC 9(00013)V9(00002).");
    assertEquals("9(13)V9(2)", field(l, "A").picture);
    assertEquals(15, field(l, "A").length);
  }

  @Test public void spacesInsideAPictureAreIgnored() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC 9(   5).",
        "   05 B PIC 9(5).",
        "   05 C PIC 9(005).",
        "   05 D PIC 9 (  5  ).",
        "   05 E PIC S 9(5).",
        "   05 F PIC X ( 3 ).");
    assertEquals("9(5)", field(l, "A").picture);
    assertEquals(5, field(l, "A").length);
    assertEquals("9(5)", field(l, "B").picture);
    assertEquals("9(5)", field(l, "C").picture);
    assertEquals("9(5)", field(l, "D").picture);
    assertEquals("S9(5)", field(l, "E").picture);
    assertEquals("X(3)", field(l, "F").picture);
    assertEquals(3, field(l, "F").length);
  }

  @Test public void aSpacedPictureDoesNotSwallowTheNextClause() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC 9 ( 5 ) COMP-3.",
        "   05 B PIC X ( 3 ) VALUE 'ABC'.",
        "   05 C PIC 9(5) OCCURS 2 TIMES.");
    assertEquals("9(5)", field(l, "A").picture);
    assertEquals(3, field(l, "A").length);
    assertEquals("X(3)", field(l, "B").picture);
    assertEquals(3, field(l, "B").length);
    assertEquals("9(5)", field(l, "C").picture);
    assertEquals(2, field(l, "C").occurrences);
  }

  @Test public void anEditedPictureKeepsItsSymbolsButNotTheLeadingZeros() {
    CobolLayout l = parse(
        "01 R.",
        "   05 A PIC 9,999,999,999,999.99.",
        "   05 B PIC 9.999.999.999.999,99.",
        "   05 C PIC Z(003)9.",
        "   05 D PIC ZZZ99.");
    assertEquals("9,999,999,999,999.99", field(l, "A").picture);
    assertEquals("9.999.999.999.999,99", field(l, "B").picture);
    assertEquals("Z(3)9", field(l, "C").picture);
    assertEquals("ZZZ99", field(l, "D").picture);
  }

  @Test public void aRunFollowedByACountIsOneGroup() {
    CobolLayout l = parse("01 R.", "   05 A PIC 999(3).");
    assertEquals("9(5)", field(l, "A").picture);
    assertEquals(5, field(l, "A").length);
  }

  @Test public void pictureNormalizationIsIdempotent() {
    String[] pictures = {
        "9999999999999V99", "9(00013)V9(00002)", "X(008)", "9,999,999,999,999.99", "Z(003)9" };
    for (String p : pictures) {
      String once = CobolLayout.normalizePicture(p);
      assertEquals(once, CobolLayout.normalizePicture(once), p);
    }
  }

  @Test public void aNullPictureStaysNull() {
    assertNull(CobolLayout.normalizePicture(null));
    assertEquals("", CobolLayout.normalizePicture(""));
  }

  @Test public void aPathologicalPictureDoesNotOverflowTheSize() {
    // Un copybook costruito ad arte non deve avvolgere l'int e mostrare una
    // dimensione negativa (o assurda) nella tabella STRUCT.
    CobolLayout l = parse(
        "01 BIG-REC.",
        "   05 A PIC X(2000000000).",
        "   05 B OCCURS 2000000000.",
        "      10 C PIC X(10).");
    CobolLayout.Field rec = l.roots.get(0);
    assertTrue(rec.totalLength >= 0, "totalLength=" + rec.totalLength);
    assertTrue(rec.end >= rec.start, "end=" + rec.end + " start=" + rec.start);
    for (CobolLayout.Field f : l.allFields()) {
      assertTrue(f.length >= 0, f.name + " length=" + f.length);
      assertTrue(f.totalLength >= 0, f.name + " totalLength=" + f.totalLength);
    }
  }

  @Test public void saturatingArithmeticNeverWraps() {
    assertEquals(Integer.MAX_VALUE, CobolLayout.addSat(Integer.MAX_VALUE, 1));
    assertEquals(Integer.MAX_VALUE, CobolLayout.mulSat(2_000_000_000, 2));
    assertEquals(6, CobolLayout.addSat(2, 4));
    assertEquals(8, CobolLayout.mulSat(2, 4));
  }
}
