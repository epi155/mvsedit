package mvsedit.cobol;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** The monospaced table of STRUCT / STRUCTURE. */
public class LayoutTextTest {

  private static CobolLayout layout(String... codes) {
    String[] lines = new String[codes.length];
    for (int i = 0; i < codes.length; i++) lines[i] = "       " + codes[i];
    return CobolLayout.parse(Arrays.asList(lines));
  }

  private static final String[] COPYBOOK = {
      "01 CUSTOMER-RECORD.",
      "   05 CUST-ID PIC X(08).",
      "   05 ADDRESS.",
      "      10 STREET PIC X(25).",
      "      10 ZIP PIC X(05).",
      "   05 BALANCE PIC S9(7)V99 COMP-3.",
  };

  @Test public void theRecordTableHasATitleTheHeaderAndEveryRow() {
    CobolLayout l = layout(COPYBOOK);
    String text = LayoutText.render(l, l.roots.get(0));
    assertTrue(text.startsWith("RECORD CUSTOMER-RECORD   LENGTH 43   FIELDS 6\n"), text);
    assertTrue(text.contains("LVL"), text);
    assertTrue(text.contains("PICTURE / CLAUSES"), text);
    assertTrue(text.contains("01   CUSTOMER-RECORD"), text);
    assertTrue(text.contains("CUST-ID"), text);
    // the name is indented by two spaces per nesting level
    assertTrue(text.contains("STREET"), text);
    assertTrue(text.contains("S9(7)V9(2) COMP-3"), text);
    assertTrue(text.contains("GR"), text);
    assertTrue(text.contains("PD"), text);
    assertTrue(text.endsWith("\n"));
  }

  @Test public void occursIsShownInTheClausesColumn() {
    CobolLayout l = layout(
        "01 R.",
        "   05 T OCCURS 3.",
        "      10 F PIC X(2).");
    String text = LayoutText.render(l, l.roots.get(0));
    assertTrue(text.contains("OCCURS 3"), text);
    // LEN is one occurrence, END reaches the last one
    assertTrue(text.matches("(?s).*\\b05\\s+T\\s+OCCURS 3\\s+GR\\s+1\\s+6\\s+2\\b.*"), text);
  }

  @Test public void redefinesIsShownInTheClausesColumn() {
    CobolLayout l = layout(
        "01 R.",
        "   05 A PIC X(2).",
        "   05 B REDEFINES A PIC X(4).");
    String text = LayoutText.render(l, l.roots.get(0));
    assertTrue(text.contains("REDEFINES A"), text);
    assertTrue(text.contains("1"), text);
  }

  @Test public void anItemShowsItsSubtreeWithTheAbsoluteOffset() {
    CobolLayout l = layout(COPYBOOK);
    CobolLayout.Field address = null;
    for (CobolLayout.Field f : l.allFields()) if (f.name.equals("ADDRESS")) address = f;
    String text = LayoutText.render(l, address);
    assertTrue(text.startsWith(
        "ITEM ADDRESS   RECORD CUSTOMER-RECORD   OFFSET 9   LENGTH 30   FIELDS 3\n"), text);
    assertTrue(text.contains("STREET"), text);
    assertFalse(text.contains("CUST-ID"), text);
  }

  @Test public void theItemHeaderOfAnElementaryFieldIsOneRow() {
    CobolLayout l = layout(COPYBOOK);
    CobolLayout.Field id = null;
    for (CobolLayout.Field f : l.allFields()) if (f.name.equals("CUST-ID")) id = f;
    String text = LayoutText.render(l, id);
    assertTrue(text.startsWith(
        "ITEM CUST-ID   RECORD CUSTOMER-RECORD   OFFSET 1   LENGTH 8   FIELDS 1\n"), text);
    assertTrue(text.contains("CUST-ID"), text);
    assertFalse(text.contains("ADDRESS"), text);
  }

  @Test public void syncIsReported() {
    CobolLayout l = layout(
        "01 R.",
        "   05 A PIC X(4) SYNC.");
    String text = LayoutText.render(l, l.roots.get(0));
    assertTrue(text.startsWith("* SYNC ignored: offsets are unaligned\n"), text);
  }

  @Test public void theSignClauseIsShownInTheClausesColumn() {
    CobolLayout l = layout(
        "01 R.",
        "   05 A PIC S9999 SIGN LEADING SEPARATE.",
        "   05 B PIC S9999 SIGN TRAILING SEPARATE.",
        "   05 C PIC S9(4) COMPUTATIONAL-3.");
    String text = LayoutText.render(l, l.roots.get(0));
    assertTrue(text.contains("S9(4) SIGN LEADING SEPARATE"), text);
    assertTrue(text.contains("S9(4) SIGN TRAILING SEPARATE"), text);
    assertTrue(text.contains("COMP-3"), text);
  }

  @Test public void theClausesColumnUsesTheParenthesizedPicture() {
    CobolLayout l = layout(
        "01 R.",
        "   05 A PIC 9999999999999V99.");
    String text = LayoutText.render(l, l.roots.get(0));
    assertTrue(text.contains("9(13)V9(2)"), text);
  }

  @Test public void theTableStopsAtTheCharacterCap() {
    CobolLayout l = layout(COPYBOOK);
    String text = LayoutText.render(l, l.roots.get(0), 300);
    assertTrue(text.endsWith(LayoutText.TRUNCATED), text);
    assertTrue(text.length() <= 300 + LayoutText.TRUNCATED.length(),
        "length=" + text.length());
    assertTrue(text.contains("LVL"), "the header is still there");
  }

  // -------------------------------------- level-01 REDEFINES (same area)

  private static final String[] AREA = {
      "01 REC.",
      "   05 A PIC X(2).",
      "01 ALT REDEFINES REC.",
      "   05 B PIC X(10).",
  };

  @Test public void aRedefinitionIsShownAfterTheRecordItRedefines() {
    CobolLayout l = layout(AREA);
    String text = LayoutText.renderAll(l, l.roots);
    assertTrue(text.startsWith("RECORD REC   LENGTH 2   FIELDS 2\n"), text);
    assertTrue(text.contains("RECORD ALT REDEFINES REC   LENGTH 10   FIELDS 2"), text);
    assertTrue(text.indexOf("RECORD REC") < text.indexOf("RECORD ALT"), text);
    assertTrue(text.contains("B"), text);
  }

  @Test public void manyRecordsOfOneAreaRenderLikeOneTableEach() {
    CobolLayout l = layout(AREA);
    String text = LayoutText.renderAll(l, l.roots);
    assertEquals(2, text.split("RECORD ", -1).length - 1);
    assertTrue(text.contains("LVL"), text);
  }

  @Test public void aSingleRecordRendersLikeThePlainTable() {
    CobolLayout l = layout(COPYBOOK);
    assertEquals(LayoutText.render(l, l.roots.get(0)),
        LayoutText.renderAll(l, java.util.List.of(l.roots.get(0))));
  }

  @Test public void theAreaTableStopsAtTheCharacterCap() {
    CobolLayout l = layout(AREA);
    String text = LayoutText.renderAll(l, l.roots, 90);
    assertTrue(text.endsWith(LayoutText.TRUNCATED), text);
    assertTrue(text.length() <= 90 + LayoutText.TRUNCATED.length(),
        "length=" + text.length());
    assertTrue(text.startsWith("RECORD REC"), "the first block is still there");
  }

  @Test public void theWidthOfTheTableIsTheLongestLine() {
    CobolLayout l = layout(COPYBOOK);
    String text = LayoutText.render(l, l.roots.get(0));
    int expected = 0;
    for (String line : text.split("\n", -1)) {
      expected = Math.max(expected, line.codePointCount(0, line.length()));
    }
    assertEquals(expected, mvsedit.view.StructureWindow.columns(text));
  }
}
