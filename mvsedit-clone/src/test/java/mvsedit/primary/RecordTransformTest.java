package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Reduced DFSORT INREC/OUTREC transforms: parsing, sizes and application. */
class RecordTransformTest {

  private RecordTransform inrec(String s) {
    RecordTransform t = RecordTransform.parseOperand(s, "INREC");
    assertNull(t.error, t.error);
    return t;
  }

  private RecordTransform outrec(String s) {
    RecordTransform t = RecordTransform.parseOperand(s, "OUTREC");
    assertNull(t.error, t.error);
    return t;
  }

  @Test void parsesGroupsAndSequenceInOrder() {
    RecordTransform t = inrec("INREC(20,80,1,10,SEQNUM,5)");
    assertEquals(95, t.width);
    assertTrue(t.hasSequence);
    assertEquals(3, t.items.size());
    assertEquals(20, t.items.get(0).start);
    assertEquals(80, t.items.get(0).length);
    assertEquals(1, t.items.get(1).start);
    assertEquals(10, t.items.get(1).length);
    assertTrue(t.items.get(2).sequence);
    assertEquals(5, t.items.get(2).length);
  }

  @Test void sequenceMayBeAnywhereAndWhitespaceInsideParenthesesIsAccepted() {
    RecordTransform t = outrec("OUTREC ( SEQNUM , 4 , 1 , 2 )");
    assertEquals(6, t.width);
    assertTrue(t.hasSequence);
    assertTrue(t.items.get(0).sequence);
    // Spazi fra token separati dal parser del comando.
    SortSpec s = SortSpec.parse(List.of("OUTREC", "(", "SEQNUM,", "4,",
        "1,", "2", ")"));
    assertNull(s.error, s.error);
    assertNotNull(s.outrec);
    assertEquals(6, s.outrec.width);
  }

  @Test void appliesGroupsInRequestedOrderAndPadsShortRows() {
    RecordTransform t = inrec("INREC(4,4,1,3,SEQNUM,3)");
    assertEquals("DEFGABC001", t.apply("ABCDEFGH", 1));
    assertEquals("DEF ABC002", t.apply("ABCDEF", 2));
    assertEquals("    ABC001", t.apply("ABC", 1));
  }

  @Test void sequenceIsZeroPaddedToOneBasedValue() {
    RecordTransform t = outrec("OUTREC(SEQNUM,5)");
    assertEquals("00001", t.apply("", 1));
    assertEquals("00042", t.apply("", 42));
    assertEquals("99999", t.apply("", 99999));
  }

  @Test void validatesSourceColumnsAgainstTheRecordWidth() {
    RecordTransform t = inrec("INREC(10,5,1,2)");
    assertNull(t.sourceError(14, "INREC"));
    String e = t.sourceError(13, "INREC");
    assertNotNull(e);
    assertTrue(e.contains("10,5") && e.contains("13"), e);
    // OUTREC vede il record prodotto da INREC.
    RecordTransform o = outrec("OUTREC(90,10)");
    assertNotNull(o.sourceError(95, "OUTREC"));
    assertNull(o.sourceError(99, "OUTREC"));
  }

  @Test void validatesFixedOutputWidth() {
    RecordTransform t = inrec("INREC(1,40,1,40)");
    assertEquals(80, t.width);
    assertNull(t.fixedOutputError(80, "INREC"));
    String e = t.fixedOutputError(79, "INREC");
    assertNotNull(e);
    assertTrue(e.contains("80") && e.contains("79"), e);
  }

  @Test void rejectsMalformedOperands() {
    assertNotNull(RecordTransform.parseOperand("INREC", "INREC").error);
    assertNotNull(RecordTransform.parseOperand("INREC()", "INREC").error);
    assertNotNull(RecordTransform.parseOperand("INREC(20)", "INREC").error);
    assertNotNull(RecordTransform.parseOperand("INREC(0,5)", "INREC").error);
    assertNotNull(RecordTransform.parseOperand("INREC(1,0)", "INREC").error);
    assertNotNull(RecordTransform.parseOperand("INREC(1,2,)", "INREC").error);
    assertNotNull(RecordTransform.parseOperand("INREC(1,2)X", "INREC").error);
  }

  @Test void rejectsDuplicateSequenceAndBadWidths() {
    RecordTransform dup = RecordTransform.parseOperand("INREC(SEQNUM,2,SEQNUM,3)", "INREC");
    assertNotNull(dup.error);
    assertTrue(dup.error.contains("SEQNUM"));
    RecordTransform zero = RecordTransform.parseOperand("INREC(SEQNUM,0)", "INREC");
    assertNotNull(zero.error);
    RecordTransform wide = RecordTransform.parseOperand("INREC(SEQNUM,11)", "INREC");
    assertNotNull(wide.error);
    RecordTransform missing = RecordTransform.parseOperand("INREC(SEQNUM)", "INREC");
    assertNotNull(missing.error);
  }

  @Test void sequenceOverflowIsDetectedFromTheWidth() {
    RecordTransform t = outrec("OUTREC(SEQNUM,1)");
    assertNull(t.overflowError("OUTREC", 9));
    assertNotNull(t.overflowError("OUTREC", 10));
    RecordTransform wide = outrec("OUTREC(SEQNUM,2)");
    assertNull(wide.overflowError("OUTREC", 99));
    assertNotNull(wide.overflowError("OUTREC", 100));
    assertNull(outrec("OUTREC(1,2)").overflowError("OUTREC", Long.MAX_VALUE));
  }
}
