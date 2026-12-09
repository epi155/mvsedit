package mvsedit.cobol;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Selection and delimitation of a STRUCT/STRUCTURE record. */
public class StructureSelectTest {

  private static final String AREA = "       ";

  private static List<String> src(String... codes) {
    List<String> lines = new ArrayList<>();
    for (String c : codes) lines.add(AREA + c);
    return lines;
  }

  private static final List<String> TWO = src(
      "01 REC-A.",
      "   05 A PIC X(2).",
      "01 REC-B.",
      "   05 B PIC X(3).");

  @Test public void singleRecordWithoutName() {
    StructureSelect.Result r = StructureSelect.find(TWO, 0, 1, null);
    assertTrue(r.found());
    assertEquals(0, r.start);
    assertEquals(2, r.stop);
    assertEquals("REC-A", r.name);
  }

  @Test public void twoRecordsWithoutNameNeedTheName() {
    StructureSelect.Result r = StructureSelect.find(TWO, 0, 3, null);
    assertFalse(r.found());
    assertEquals("STRUCT: name required (2 level-01 records)", r.error);
  }

  @Test public void noRecords() {
    StructureSelect.Result r = StructureSelect.find(src("   05 A PIC X."), 0, 0, null);
    assertFalse(r.found());
    assertEquals("STRUCT: no level-01 record found", r.error);
  }

  @Test public void emptySource() {
    StructureSelect.Result r = StructureSelect.find(List.of(), 0, 0, null);
    assertFalse(r.found());
    assertEquals("STRUCT: no level-01 record found", r.error);
  }

  @Test public void nameSelectsTheRecord() {
    StructureSelect.Result r = StructureSelect.find(TWO, 0, 3, "REC-B");
    assertTrue(r.found());
    assertEquals(2, r.start);
    assertEquals(4, r.stop);
    assertEquals("REC-B", r.name);
  }

  @Test public void nameIsCaseInsensitive() {
    StructureSelect.Result r = StructureSelect.find(TWO, 0, 3, "rec-a");
    assertTrue(r.found());
    assertEquals("REC-A", r.name);
  }

  @Test public void firstOccurrenceWins() {
    List<String> lines = src(
        "01 DUP.",
        "   05 A PIC X.",
        "01 DUP.",
        "   05 B PIC X.");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 3, "DUP");
    assertTrue(r.found());
    assertEquals(0, r.start);
    assertEquals(2, r.stop);
  }

  @Test public void aNonLevel01NameIsRefused() {
    StructureSelect.Result r = StructureSelect.find(TWO, 0, 3, "A");
    assertFalse(r.found());
    assertEquals("STRUCT: 'A' is not a level-01 name (line 2)", r.error);
  }

  @Test public void aLevel77NameIsRefused() {
    List<String> lines = src(
        "01 R.",
        "   05 A PIC X.",
        "77 TOTAL PIC 9(5).");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 2, "TOTAL");
    assertFalse(r.found());
    assertEquals("STRUCT: 'TOTAL' is not a level-01 name (line 3)", r.error);
  }

  @Test public void aConditionNameIsRefused() {
    List<String> lines = src(
        "01 R.",
        "   05 A PIC X.",
        "      88 YES VALUE 'Y'.");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 2, "YES");
    assertFalse(r.found());
    assertEquals("STRUCT: 'YES' is a condition name (88)", r.error);
  }

  @Test public void aMissingNameIsNotFound() {
    StructureSelect.Result r = StructureSelect.find(TWO, 0, 3, "NOPE");
    assertFalse(r.found());
    assertEquals("STRUCT: 'NOPE' not found", r.error);
  }

  @Test public void structureEndsAtTheNextRecord() {
    StructureSelect.Result r = StructureSelect.find(TWO, 0, 3, "REC-A");
    assertEquals(2, r.stop);
  }

  @Test public void structureEndsAtASection() {
    List<String> lines = src(
        "01 R.",
        "   05 A PIC X.",
        "WORKING-STORAGE SECTION.",
        "01 OTHER.",
        "   05 B PIC X.");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 4, "R");
    assertTrue(r.found());
    assertEquals(2, r.stop);
  }

  @Test public void structureEndsAtADivision() {
    List<String> lines = src(
        "01 R.",
        "   05 A PIC X.",
        "PROCEDURE DIVISION.",
        "01 OTHER.",
        "   05 B PIC X.");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 4, "R");
    assertEquals(2, r.stop);
  }

  @Test public void structureEndsAtALevel77() {
    List<String> lines = src(
        "01 R.",
        "   05 A PIC X.",
        "77 TOTAL PIC 9(5).",
        "01 OTHER.",
        "   05 B PIC X.");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 4, "R");
    assertEquals(2, r.stop);
  }

  @Test public void labelRangeLimitsTheSearch() {
    StructureSelect.Result r = StructureSelect.find(TWO, 2, 3, null);
    assertTrue(r.found());
    assertEquals(2, r.start);
    assertEquals(4, r.stop);
    assertEquals("REC-B", r.name);
  }

  @Test public void labelRangeWithTwoRecordsStillNeedsTheName() {
    StructureSelect.Result r = StructureSelect.find(TWO, 0, 3, null);
    assertEquals("STRUCT: name required (2 level-01 records)", r.error);
  }

  @Test public void aNameOutsideTheRangeIsNotFound() {
    StructureSelect.Result r = StructureSelect.find(TWO, 2, 3, "REC-A");
    assertFalse(r.found());
    assertEquals("STRUCT: 'REC-A' not found", r.error);
  }

  @Test public void theRangeDoesNotCutTheStructure() {
    // REC-A continues past the label range end, up to the next level 01.
    StructureSelect.Result r = StructureSelect.find(TWO, 0, 0, "REC-A");
    assertEquals(2, r.stop);
  }

  @Test public void commentsDoNotCreateRecordsOrBoundaries() {
    List<String> lines = List.of(
        AREA + "01 R.",
        AREA + "   05 A PIC X.",
        "      * 01 FAKE.",
        "      / 01 ALSO-FAKE.");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 3, null);
    assertTrue(r.found());
    assertEquals("R", r.name);
    assertEquals(4, r.stop);
  }

  @Test public void copyInsideTheStructureIsReported() {
    List<String> lines = src(
        "01 FIRST.",
        "   05 A PIC X.",
        "   COPY Y.");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 2, "FIRST");
    CobolLayout layout = CobolLayout.parseRange(lines, r.start, r.stop);
    assertEquals(2, layout.copyLine);
  }

  @Test public void copyBeforeOrAfterTheRecordIsNotReported() {
    List<String> lines = src(
        "   COPY X.",
        "01 FIRST.",
        "   05 A PIC X.",
        "01 SECOND.",
        "   COPY Y.");
    StructureSelect.Result first = StructureSelect.find(lines, 1, 3, "FIRST");
    assertTrue(first.found());
    assertEquals(-1, CobolLayout.parseRange(lines, first.start, first.stop).copyLine);
  }

  // ------------------------------------------- level-01 REDEFINES (one area)

  private static final List<String> REDEFINED = src(
      "01  CTSZFUNZ.",
      "    05  FILLER    PIC X(014) VALUE 'X11425DA,00002'.",
      "    05  FILLER    PIC X(014) VALUE 'X11425DB,00008'.",
      "01  FILLER REDEFINES CTSZFUNZ.",
      "    10 CTSZFUNZ-VET   OCCURS 6 TIMES.",
      "      15 CTSZFUNZ-TAG          PIC X(008).",
      "      15 CTSZFUNZ-TAG-DA       PIC 9(005).");

  @Test public void aLevel01RedefinitionIsTheSameRecordWithoutName() {
    StructureSelect.Result r = StructureSelect.find(REDEFINED, 0, REDEFINED.size() - 1, null);
    assertTrue(r.found(), r.error);
    assertEquals(0, r.start);
    assertEquals(REDEFINED.size(), r.stop);
    assertEquals("CTSZFUNZ", r.name);
    assertTrue(r.area);
  }

  @Test public void aRedefinitionChainIsOneArea() {
    List<String> lines = src(
        "01 BASE.",
        "   05 A PIC X(2).",
        "01 ALT REDEFINES BASE.",
        "   05 B PIC X(4).",
        "01 ALT2 REDEFINES ALT.",
        "   05 C PIC X(8).");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 5, null);
    assertTrue(r.found(), r.error);
    assertEquals("BASE", r.name);
    assertEquals(6, r.stop);
  }

  @Test public void anUnrelatedLevel01IsASecondRecord() {
    List<String> lines = src(
        "01 FIRST.",
        "   05 A PIC X(2).",
        "01 BASE.",
        "   05 B PIC X(2).",
        "01 ALT REDEFINES BASE.",
        "   05 C PIC X(4).");
    StructureSelect.Result r = StructureSelect.find(lines, 0, 5, null);
    assertFalse(r.found());
    assertEquals("STRUCT: name required (2 level-01 records)", r.error);
  }

  @Test public void aNamedRecordStopsAtItsRedefinition() {
    StructureSelect.Result r = StructureSelect.find(
        REDEFINED, 0, REDEFINED.size() - 1, "CTSZFUNZ");
    assertTrue(r.found(), r.error);
    assertEquals(3, r.stop); // the REDEFINES line closes the named record
    assertFalse(r.area);
  }

  @Test public void theRangeCanSelectOnlyTheRedefinition() {
    StructureSelect.Result r = StructureSelect.find(REDEFINED, 3, REDEFINED.size() - 1, null);
    assertTrue(r.found(), r.error);
    assertEquals(3, r.start);
    assertEquals(REDEFINED.size(), r.stop);
    assertEquals("FILLER", r.name);
  }

  @Test public void aRedefinitionOutsideTheRangeStillBelongsToTheArea() {
    // L'intervallo limita la ricerca, non taglia il layout: il REDEFINES di
    // livello 01 che segue e' la stessa area del record scelto.
    StructureSelect.Result r = StructureSelect.find(REDEFINED, 0, 0, null);
    assertTrue(r.found(), r.error);
    assertEquals(0, r.start);
    assertEquals(REDEFINED.size(), r.stop);
  }
}
