package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Operands of the STRUCT/STRUCTURE command. */
public class StructureSpecTest {

  @Test public void noOperands() {
    StructureSpec s = StructureSpec.parse(List.of());
    assertNull(s.name);
    assertNull(s.posa);
    assertNull(s.posb);
    assertNull(s.error);
  }

  @Test public void nameOnly() {
    StructureSpec s = StructureSpec.parse(List.of("REC-A"));
    assertEquals("REC-A", s.name);
    assertNull(s.posa);
    assertNull(s.posb);
    assertNull(s.error);
  }

  @Test public void labelsOnly() {
    StructureSpec s = StructureSpec.parse(List.of(".A", ".B"));
    assertNull(s.name);
    assertEquals(".A", s.posa);
    assertEquals(".B", s.posb);
    assertNull(s.error);
  }

  @Test public void nameAndLabels() {
    StructureSpec s = StructureSpec.parse(List.of("REC-A", ".A", ".B"));
    assertEquals("REC-A", s.name);
    assertEquals(".A", s.posa);
    assertEquals(".B", s.posb);
  }

  @Test public void operandsAreRecognizedByKind() {
    StructureSpec s = StructureSpec.parse(List.of(".A", "REC-A", ".B"));
    assertEquals("REC-A", s.name);
    assertEquals(".A", s.posa);
    assertEquals(".B", s.posb);
  }

  @Test public void hyphenatedRangeIsExpanded() {
    StructureSpec s = StructureSpec.parse(List.of("REC-A", ".A-.B"));
    assertEquals("REC-A", s.name);
    assertEquals(".A", s.posa);
    assertEquals(".B", s.posb);
    StructureSpec n = StructureSpec.parse(List.of("5-15"));
    assertEquals("5", n.posa);
    assertEquals("15", n.posb);
  }

  @Test public void onePositionMeansFromThereToTheEnd() {
    StructureSpec s = StructureSpec.parse(List.of("REC-A", ".A"));
    assertEquals("REC-A", s.name);
    assertEquals(".A", s.posa);
    assertNull(s.posb);
  }

  @Test public void lineNumbersArePositions() {
    StructureSpec s = StructureSpec.parse(List.of("10", "20"));
    assertNull(s.name);
    assertEquals("10", s.posa);
    assertEquals("20", s.posb);
  }

  @Test public void tooManyOperands() {
    StructureSpec s = StructureSpec.parse(List.of("A", "B", "C"));
    assertNotNull(s.error);
    StructureSpec p = StructureSpec.parse(List.of(".A", ".B", ".C"));
    assertNotNull(p.error);
  }

  @Test public void quotedNameIsUnquoted() {
    StructureSpec s = StructureSpec.parse(List.of("'REC A'"));
    assertEquals("REC A", s.name);
  }

  @Test public void nameIsUppercasedLikeTheOtherOperands() {
    StructureSpec s = StructureSpec.parse(List.of("rec-a"));
    assertEquals("REC-A", s.name);
  }
}
