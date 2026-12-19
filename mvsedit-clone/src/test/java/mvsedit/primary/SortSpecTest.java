package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Parsing and validation of the SORT operands. */
public class SortSpecTest {

  private SortSpec p(String... a) { return SortSpec.parse(Arrays.asList(a)); }

  @Test public void noOperandsMeansNoField() {
    SortSpec s = p();
    assertNull(s.error);
    assertTrue(s.fields.isEmpty());
    assertFalse(s.xOnly);
    assertFalse(s.nxOnly);
    assertNull(s.labela);
    assertNull(s.labelb);
  }

  @Test public void aSingleColumnIsAFieldWithoutAnEnd() {
    SortSpec s = p("10");
    assertNull(s.error);
    assertEquals(1, s.fields.size());
    assertEquals(10, s.fields.get(0).start);
    assertEquals(-1, s.fields.get(0).end);
    assertTrue(s.fields.get(0).asc);
    assertFalse(s.fields.get(0).orderGiven);
  }

  @Test public void twoColumnsAreOneField() {
    SortSpec s = p("1", "15");
    assertNull(s.error);
    assertEquals(1, s.fields.size());
    assertEquals(1, s.fields.get(0).start);
    assertEquals(15, s.fields.get(0).end);
  }

  @Test public void theOrderMustPrecedeTheColumns() {
    assertTrue(p("1", "15", "A").error.contains("Invalid SORT operand"), "trailing order");
    assertTrue(p("1", "15", "D").error.contains("Invalid SORT operand"), "trailing order");
    assertTrue(p("1", "15", "A", "20", "20", "D").error.contains("Invalid SORT operand"),
        "trailing order of the last field");
  }

  @Test public void theOrderCanPrecedeTheColumns() {
    SortSpec s = p("D", "1", "15");
    assertNull(s.error);
    assertEquals(1, s.fields.size());
    assertFalse(s.fields.get(0).asc);
    assertEquals(1, s.fields.get(0).start);
    assertEquals(15, s.fields.get(0).end);
  }

  @Test public void sortDAloneIsTheWholeBoundedArea() {
    SortSpec s = p("D");
    assertNull(s.error);
    assertEquals(1, s.fields.size());
    assertEquals(-1, s.fields.get(0).start);
    assertEquals(-1, s.fields.get(0).end);
    assertFalse(s.fields.get(0).asc);
  }

  @Test public void twoFieldsWithTheirOwnOrder() {
    SortSpec s = p("A", "1", "15", "D", "20", "20");
    assertNull(s.error);
    assertEquals(2, s.fields.size());
    assertTrue(s.fields.get(0).asc);
    assertEquals(1, s.fields.get(0).start);
    assertEquals(15, s.fields.get(0).end);
    assertFalse(s.fields.get(1).asc);
    assertEquals(20, s.fields.get(1).start);
    assertEquals(20, s.fields.get(1).end);
  }

  @Test public void theHyphenatedFieldIsExpanded() {
    SortSpec s = p("5-15");
    assertNull(s.error);
    assertEquals(1, s.fields.size());
    assertEquals(5, s.fields.get(0).start);
    assertEquals(15, s.fields.get(0).end);
  }

  @Test public void theHyphenatedRangeIsExpanded() {
    SortSpec s = p(".A-.B");
    assertNull(s.error);
    assertEquals("A", s.labela);
    assertEquals("B", s.labelb);
  }

  @Test public void xAndNxAreRecognized() {
    assertTrue(p("X").xOnly);
    assertTrue(p("NX").nxOnly);
    assertFalse(p("NX").xOnly);
  }

  @Test public void xAndNxTogetherAreAnError() {
    assertNotNull(p("X", "NX").error);
    assertNotNull(p("NX", "X").error);
  }

  @Test public void overlappingFieldsAreAnError() {
    assertTrue(p("1", "10", "5", "20").error.contains("overlap"), "overlap");
  }

  @Test public void touchingFieldsDoNotOverlap() {
    assertNull(p("1", "10", "11", "20").error);
  }

  @Test public void aMissingEndColumnWithSeveralFieldsIsAnError() {
    assertTrue(p("1", "10", "20").error.contains("Both start and end"), "start/end");
  }

  @Test public void aMissingOrderIsAscendingPerField() {
    // 1-10 has no order (ascending), A opens the second field 20-20
    SortSpec s = p("1", "10", "A", "20", "20");
    assertNull(s.error);
    assertEquals(2, s.fields.size());
    assertTrue(s.fields.get(0).asc);
    assertFalse(s.fields.get(0).orderGiven);
    assertTrue(s.fields.get(1).asc);
    assertTrue(s.fields.get(1).orderGiven);

    // a field without an order is ascending even when another field is D
    SortSpec t = p("65", "70", "D", "30", "50");
    assertNull(t.error);
    assertEquals(2, t.fields.size());
    assertTrue(t.fields.get(0).asc);
    assertFalse(t.fields.get(0).orderGiven);
    assertEquals(65, t.fields.get(0).start);
    assertEquals(70, t.fields.get(0).end);
    assertFalse(t.fields.get(1).asc);
    assertEquals(30, t.fields.get(1).start);
    assertEquals(50, t.fields.get(1).end);
  }

  @Test public void compositeFieldsWithPrefixOrders() {
    SortSpec s = p("A", "65", "70", "D", "30", "50");
    assertNull(s.error);
    assertEquals(2, s.fields.size());
    assertTrue(s.fields.get(0).asc);
    assertEquals(65, s.fields.get(0).start);
    assertEquals(70, s.fields.get(0).end);
    assertFalse(s.fields.get(1).asc);
    assertEquals(30, s.fields.get(1).start);
    assertEquals(50, s.fields.get(1).end);

    SortSpec t = p("65", "70", "A", "30", "50");
    assertNull(t.error);
    assertEquals(2, t.fields.size());
    assertTrue(t.fields.get(0).asc);
    assertTrue(t.fields.get(1).asc);
  }

  @Test public void overlappingFieldsAreRejectedInBothOrders() {
    assertTrue(p("A", "60", "70", "D", "55", "65").error.contains("overlap"), "overlap");
    assertTrue(p("60", "70", "55", "65").error.contains("overlap"), "overlap");
    assertTrue(p("55", "65", "60", "70").error.contains("overlap"), "overlap");
  }

  @Test public void moreThanFiveFieldsIsAnError() {
    assertTrue(p("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12").error.contains("Too many"), "max");
    assertNull(p("1", "2", "3", "4", "5", "6", "7", "8", "9", "10").error);
  }

  @Test public void anUnknownOperandIsAnError() {
    assertTrue(p("FOO").error.contains("Invalid SORT operand"), "operand");
  }

  @Test public void tooManyLabelsAreAnError() {
    assertNotNull(p(".A", ".B", ".C").error);
  }

  @Test public void aPlainSortHasNoFilter() {
    SortSpec s = p();
    assertEquals(SortSpec.Filter.NONE, s.filter);
    assertEquals(SortSpec.Policy.FIRST, s.policy);
  }

  @Test public void uniqueAloneDefaultsToFirst() {
    SortSpec s = p("UNIQUE");
    assertNull(s.error);
    assertEquals(SortSpec.Filter.UNIQUE, s.filter);
    assertEquals(SortSpec.Policy.FIRST, s.policy);
  }

  @Test public void theDfsortDuplicateTokensMapToTheFilter() {
    assertDuplicateToken("FIRSTDUP", SortSpec.Policy.FIRST);
    assertDuplicateToken("LASTDUP", SortSpec.Policy.LAST);
    assertDuplicateToken("ALLDUPS", SortSpec.Policy.ALL);
    assertDuplicateToken("NODUPS", SortSpec.Policy.DROP);
  }

  private void assertDuplicateToken(String tok, SortSpec.Policy policy) {
    SortSpec s = p(tok);
    assertNull(s.error, tok);
    assertEquals(SortSpec.Filter.DUPS, s.filter, tok);
    assertEquals(policy, s.policy, tok);
  }

  @Test public void theTokenNamesAreTheDfsortOnes() {
    assertEquals("SORT", p().token());
    assertEquals("UNIQUE", p("UNIQUE").token());
    assertEquals("FIRSTDUP", p("FIRSTDUP").token());
    assertEquals("LASTDUP", p("LASTDUP").token());
    assertEquals("ALLDUPS", p("ALLDUPS").token());
    assertEquals("NODUPS", p("NODUPS").token());
  }

  @Test public void theUniquePolicyIsParsed() {
    assertEquals(SortSpec.Policy.LAST, p("UNIQUE", "LAST").policy);
    assertEquals(SortSpec.Policy.FIRST, p("UNIQUE", "FIRST").policy);
  }

  @Test public void theFilterTokensCanAppearAnywhere() {
    SortSpec s = p("1", "2", "UNIQUE", "LAST");
    assertNull(s.error);
    assertEquals(SortSpec.Filter.UNIQUE, s.filter);
    assertEquals(SortSpec.Policy.LAST, s.policy);
    assertEquals(1, s.fields.size());
    assertEquals(1, s.fields.get(0).start);
    assertEquals(2, s.fields.get(0).end);
    SortSpec t = p("NODUPS", "3", "4");
    assertNull(t.error);
    assertEquals(SortSpec.Filter.DUPS, t.filter);
    assertEquals(SortSpec.Policy.DROP, t.policy);
    assertEquals(1, t.fields.size());
  }

  @Test public void twoFiltersAreAnError() {
    assertNotNull(p("UNIQUE", "FIRSTDUP").error);
    assertTrue(p("FIRSTDUP", "NODUPS").error.contains("Specify only one"));
    assertNotNull(p("ALLDUPS", "UNIQUE").error);
    assertNotNull(p("LASTDUP", "ALLDUPS").error);
  }

  @Test public void theSameFilterTwiceIsAnInvalidOperand() {
    assertTrue(p("UNIQUE", "UNIQUE").error.contains("Invalid SORT operand 'UNIQUE'"));
    assertTrue(p("NODUPS", "NODUPS").error.contains("Invalid SORT operand 'NODUPS'"));
  }

  @Test public void firstAndLastNeedUnique() {
    assertTrue(p("FIRST").error.contains("Specify UNIQUE with FIRST"), "first");
    assertTrue(p("LAST").error.contains("Specify UNIQUE with LAST"), "last");
  }

  @Test public void firstAndLastCannotFollowADuplicateToken() {
    assertTrue(p("NODUPS", "FIRST").error.contains("can only be used with UNIQUE"), "nodups");
    assertTrue(p("FIRSTDUP", "LAST").error.contains("can only be used with UNIQUE"), "firstdup");
    assertTrue(p("ALLDUPS", "FIRST").error.contains("can only be used with UNIQUE"), "alldups");
  }

  @Test public void twoPoliciesAreAnError() {
    assertNotNull(p("UNIQUE", "FIRST", "LAST").error);
    assertNotNull(p("UNIQUE", "LAST", "FIRST").error);
  }

  @Test public void dupsAllAndDropAreNoLongerOperands() {
    assertTrue(p("DUPS").error.contains("Invalid SORT operand 'DUPS'"));
    assertTrue(p("DUPS", "FIRST").error.contains("Invalid SORT operand 'DUPS'"));
    assertTrue(p("DUPS", "DROP").error.contains("Invalid SORT operand 'DUPS'"));
    assertTrue(p("ALL").error.contains("Invalid SORT operand 'ALL'"));
    assertTrue(p("DROP").error.contains("Invalid SORT operand 'DROP'"));
  }

  @Test public void aFilterCannotBeCombinedWithXorNx() {
    assertEquals("SORT UNIQUE cannot be combined with X or NX", p("UNIQUE", "X").error);
    assertEquals("SORT NODUPS cannot be combined with X or NX", p("NODUPS", "NX").error);
    assertEquals("SORT FIRSTDUP cannot be combined with X or NX", p("FIRSTDUP", "X").error);
    assertEquals("SORT ALLDUPS cannot be combined with X or NX", p("ALLDUPS", "NX").error);
  }

  @Test public void theRefusalMessagesNameTheFilter() {
    assertEquals("SORT UNIQUE needs the whole record in the bounds (BOUNDS *)",
        SortSpec.boundsRefusal("UNIQUE"));
    assertEquals("SORT NODUPS needs the whole record in the bounds (BOUNDS *)",
        SortSpec.boundsRefusal("NODUPS"));
  }

  @Test public void theDuplicateRefusalsNameTheToken() {
    assertEquals("SORT FIRSTDUP: no duplicate keys - nothing removed",
        SortSpec.noDuplicates("FIRSTDUP"));
    assertEquals("SORT LASTDUP: no duplicate keys - nothing removed",
        SortSpec.noDuplicates("LASTDUP"));
    assertEquals("SORT ALLDUPS: no duplicate keys - nothing removed",
        SortSpec.noDuplicates("ALLDUPS"));
    assertEquals("SORT NODUPS: all records have duplicate keys - nothing removed",
        SortSpec.allDuplicates("NODUPS"));
  }

  @Test public void inrecAndOutrecOperandsAreParsed() {
    SortSpec s = p("INREC(20,80,1,10,SEQNUM,5)", "OUTREC(SEQNUM,4,1,5)",
        "A", "10", "20");
    assertNull(s.error, s.error);
    assertNotNull(s.inrec);
    assertNotNull(s.outrec);
    assertEquals(95, s.inrec.width);
    assertEquals(9, s.outrec.width);
    assertEquals(1, s.fields.size());
    assertEquals(10, s.fields.get(0).start);
    assertEquals(20, s.fields.get(0).end);
    assertTrue(s.fields.get(0).asc);
  }

  @Test public void transformOperandsMayBeSplitBySpaces() {
    SortSpec s = p("INREC", "(", "20,", "80,", "SEQNUM,", "5", ")",
        "OUTREC", "(SEQNUM,", "3)");
    assertNull(s.error, s.error);
    assertEquals(85, s.inrec.width);
    assertEquals(3, s.outrec.width);
  }

  @Test public void duplicateTransformsAreRejected() {
    assertTrue(p("INREC(1,2)", "INREC(3,4)").error.contains("INREC"));
    assertTrue(p("OUTREC(1,2)", "OUTREC(3,4)").error.contains("OUTREC"));
  }

  @Test public void malformedTransformIsRejected() {
    assertNotNull(p("INREC(1,2").error);
    assertNotNull(p("OUTREC(SEQNUM,0)").error);
    assertNotNull(p("INREC(SEQNUM,2,SEQNUM,3)").error);
  }

  // ---- INCLUDE / OMIT ------------------------------------------------------

  @Test public void includeAndOmitConditionsAreParsed() {
    SortSpec a = p("INCLUDE(1,3,EQ,'A B')");
    assertNull(a.error, a.error);
    assertNotNull(a.condition);
    assertEquals(RecordCondition.Mode.INCLUDE, a.condition.mode);
    SortSpec b = p("OMIT(1,3,LT,'XYZ')", "1", "3");
    assertNull(b.error, b.error);
    assertEquals(RecordCondition.Mode.OMIT, b.condition.mode);
    assertEquals(1, b.fields.size());
    assertEquals(1, b.fields.get(0).start);
    assertEquals(3, b.fields.get(0).end);
  }

  @Test public void conditionOperandsMayBeSplitBySpacesAndKeepTheLiteral() {
    SortSpec s = SortSpec.parse(Arrays.asList(
        "INCLUDE", "(1, 2, EQ, 'aB')", ".A", ".B",
        "INREC(1,2)", "UNIQUE", "LAST"));
    assertNull(s.error, s.error);
    assertNotNull(s.condition);
    assertNotNull(s.inrec);
    assertEquals(SortSpec.Filter.UNIQUE, s.filter);
    assertEquals(SortSpec.Policy.LAST, s.policy);
    assertEquals("A", s.labela);
    assertEquals("B", s.labelb);
    assertEquals("aB", s.condition.compile(java.nio.charset.StandardCharsets.ISO_8859_1)
        .matches("aB") ? "aB" : "changed");
  }

  @Test public void onlyOneConditionOperandIsAllowed() {
    assertTrue(p("INCLUDE(1,1,EQ,'A')", "INCLUDE(1,1,EQ,'B')").error
        .contains("Specify only one INCLUDE or OMIT"));
    assertTrue(p("INCLUDE(1,1,EQ,'A')", "OMIT(1,1,EQ,'B')").error
        .contains("Specify only one INCLUDE or OMIT"));
    assertTrue(p("OMIT(1,1,EQ,'A')", "INCLUDE(1,1,EQ,'B')").error
        .contains("Specify only one INCLUDE or OMIT"));
  }

  @Test public void aConditionCannotBeCombinedWithXorNx() {
    assertEquals("SORT INCLUDE cannot be combined with X or NX",
        p("INCLUDE(1,1,EQ,'A')", "X").error);
    assertEquals("SORT OMIT cannot be combined with X or NX",
        p("OMIT(1,1,EQ,'A')", "NX").error);
    assertEquals("SORT INCLUDE cannot be combined with X or NX",
        p("X", "INCLUDE(1,1,EQ,'A')").error);
  }

  @Test public void aConditionTakesNoFormatTokenAndNoCondWrapper() {
    assertTrue(p("INCLUDE(1,1,EQ,'A')", "CH").error.contains("Invalid SORT operand"));
    assertNotNull(p("COND(1,1,EQ,'A')").error);
  }

  @Test public void aMalformedConditionIsReported() {
    assertNotNull(p("INCLUDE(1,1,EQ,'AB')").error);
    assertNotNull(p("INCLUDE(1,1,EQ,'A'").error);
    assertNotNull(p("OMIT").error);
  }

  @Test public void theConditionRefusalNamesTheToken() {
    assertEquals("SORT INCLUDE needs the whole record in the bounds (BOUNDS *)",
        SortSpec.boundsRefusal("INCLUDE"));
    assertEquals("SORT OMIT needs the whole record in the bounds (BOUNDS *)",
        SortSpec.boundsRefusal("OMIT"));
  }
}
