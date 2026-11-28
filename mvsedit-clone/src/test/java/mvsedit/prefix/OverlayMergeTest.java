package mvsedit.prefix;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** ISPF overlay merge: only blank destination cells are filled, inside BOUNDS. */
public class OverlayMergeTest {

  @Test public void fillsOnlyTheBlankCellsOfTheReceivingLine() {
    // "Only blank characters ... are overlaid. Characters that are not blank are not overlaid."
    assertEquals("abcdef", OverlayMerge.merge("a c e ", "abcdef", 1, 80));
    assertEquals("Xbc", OverlayMerge.merge(" bc", "X", 1, 80));
  }

  @Test public void nonBlankTargetTextIsNeverOverwritten() {
    assertEquals("abcd", OverlayMerge.merge("abcd", "XYZW", 1, 80));
    assertEquals("aYcd", OverlayMerge.merge("a cd", "XYZW", 1, 80));
  }

  @Test public void columnsOutsideTheBoundsAreNotTouched() {
    // window 3..5 (1-based): only those cells can be filled
    assertEquals("  CDE", OverlayMerge.merge("     ", "ABCDE", 3, 5));
    assertEquals("abXY", OverlayMerge.merge("ab", "..XY", 3, 4));
  }

  @Test public void sourceTextOutsideTheBoundsIsIgnored() {
    // the source columns 1..2 (A,B) fall outside the window, even if blanks follow
    assertEquals("   C", OverlayMerge.merge("    ", "AB C", 3, 4));
  }

  @Test public void shortReceivingLineGrowsUpToTheFirstFilledColumn() {
    assertEquals("abXY", OverlayMerge.merge("ab", "  XY", 1, 80));
    // trailing blanks coming from the source do not extend the record
    assertEquals("abX", OverlayMerge.merge("ab", "  X  ", 1, 80));
    assertEquals("ab", OverlayMerge.merge("ab", "     ", 1, 80));
  }

  @Test public void longerReceivingLineKeepsItsTail() {
    assertEquals("aY d", OverlayMerge.merge("a  d", "XY", 1, 80));
    assertEquals("a  d", OverlayMerge.merge("a  d", "", 1, 80));
  }

  @Test public void sourceShorterThanTheWindowFillsWhatItHas() {
    assertEquals("aY  ", OverlayMerge.merge("a   ", "XY", 1, 80));
  }

  @Test public void nullsAreTreatedAsEmptyStrings() {
    assertEquals("", OverlayMerge.merge(null, null, 1, 80));
    assertEquals("abc", OverlayMerge.merge("abc", null, 1, 80));
    assertEquals("X", OverlayMerge.merge(null, "X", 1, 80));
  }

  @Test public void boundsAreClampedToOneAndToTheRightOfTheLeftBound() {
    assertEquals("X  ", OverlayMerge.merge("   ", "X", 0, 0));
    assertEquals("   ", OverlayMerge.merge("   ", "X", 3, 2)); // degenerate window after the line
  }
}
