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

  @Test public void theOrderCanFollowTheColumns() {
    SortSpec s = p("1", "15", "A");
    assertNull(s.error);
    assertTrue(s.fields.get(0).asc);
    assertTrue(s.fields.get(0).orderGiven);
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
    SortSpec s = p("1", "15", "A", "20", "20", "D");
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

  @Test public void aMixedOrderIsAnError() {
    assertTrue(p("1", "10", "A", "20", "20").error.contains("A or D"), "order");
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
}
