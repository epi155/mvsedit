package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The virtual =BNDS> row (BOUNDS line command): the '&lt;' marker sits on the
 * left BOUNDS column and the '&gt;' marker on the right one, both in the data
 * area (the label is in the line-command field).
 */
public class BoundsRowTest {
  @Test public void markersSitOnTheBoundColumns() {
    // bounds 43 and 69, window starts at column 1 -> cells 42 and 68
    assertArrayEquals(new int[] { 42, 68 }, BoundsRow.cells(43, 69, 0, 72));
  }

  @Test public void theWindowScrollMovesTheMarkers() {
    // scrolled to column 30: column 43 is the 14th visible cell, column 69 the 40th
    assertArrayEquals(new int[] { 13, 39 }, BoundsRow.cells(43, 69, 29, 72));
  }

  @Test public void aBoundOutOfTheWindowHasNoMarker() {
    assertArrayEquals(new int[] { -1, 39 }, BoundsRow.cells(10, 69, 29, 72));
    assertArrayEquals(new int[] { 42, -1 }, BoundsRow.cells(43, 200, 0, 72));
  }

  @Test public void textHoldsTheTwoMarkers() {
    String t = BoundsRow.text(43, 69, 0, 72);
    assertEquals(72, t.length());
    assertEquals('<', t.charAt(42));
    assertEquals('>', t.charAt(68));
    assertEquals(' ', t.charAt(41));
  }

  @Test public void textWithoutVisibleBoundsIsAllBlanks() {
    String t = BoundsRow.text(43, 69, 70, 72); // both bounds scrolled out
    assertEquals(72, t.length());
    assertFalse(t.contains("<"));
    assertFalse(t.contains(">"));
  }

  @Test public void theLabelFillsTheLineCommandField() {
    assertEquals(6, BoundsRow.LABEL.length());
    assertEquals("=BNDS>", BoundsRow.LABEL);
  }

  @Test public void typingTheLeftMarkerMovesTheLeftBound() {
    assertArrayEquals(new int[] { 25, 40 }, BoundsRow.withMarker(12, 40, '<', 25, 80));
  }

  @Test public void typingTheRightMarkerMovesTheRightBound() {
    assertArrayEquals(new int[] { 12, 60 }, BoundsRow.withMarker(12, 40, '>', 60, 80));
  }

  @Test public void theMarkersCannotCrossEachOther() {
    assertNull(BoundsRow.withMarker(12, 40, '<', 45, 80)); // '<' must stay left of the '>'
    assertNull(BoundsRow.withMarker(12, 40, '>', 8, 80)); // '>' must stay right of the '<'
    assertNull(BoundsRow.withMarker(12, 40, '<', 0, 80)); // column 0 does not exist
    assertNull(BoundsRow.withMarker(12, 40, '>', 200, 80)); // past the record width
  }

  @Test public void everyOtherCharacterIsIgnored() {
    assertNull(BoundsRow.withMarker(12, 40, 'X', 25, 80));
    assertNull(BoundsRow.withMarker(12, 40, ' ', 25, 80));
    assertNull(BoundsRow.withMarker(12, 40, '=', 25, 80));
  }
}
