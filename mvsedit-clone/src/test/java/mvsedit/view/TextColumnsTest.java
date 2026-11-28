package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A UTF-8 4-byte character is one code point (a Java surrogate pair) and must
 * count one display cell: the conversions between file columns and cells are
 * the ones the grid, the cursor and the hex rows rely on.
 */
public class TextColumnsTest {
  /** "A" + U+1F600 + "B": char indices 0, 1-2, 3. */
  private static final String S = "A\uD83D\uDE00B";

  @Test public void aSurrogatePairIsOneCharacter() {
    assertEquals(3, TextColumns.count(S));
    assertEquals(3, TextColumns.count("ABC"));
    assertEquals(0, TextColumns.count(null));
    assertTrue(TextColumns.isPair(S, 1));
    assertFalse(TextColumns.isPair(S, 0));
    assertFalse(TextColumns.isPair(S, 3));
  }

  @Test public void cellsCountWholeCodePoints() {
    assertEquals(0, TextColumns.cellOf(S, 0));
    assertEquals(1, TextColumns.cellOf(S, 1)); // before the pair
    assertEquals(1, TextColumns.cellOf(S, 2)); // between its halves: still the pair's cell
    assertEquals(2, TextColumns.cellOf(S, 3)); // after the pair
    assertEquals(3, TextColumns.cellOf(S, 4));
  }

  @Test public void charIndexMapsCellsBack() {
    assertEquals(0, TextColumns.charIndex(S, 0));
    assertEquals(1, TextColumns.charIndex(S, 1));
    assertEquals(3, TextColumns.charIndex(S, 2));
    assertEquals(4, TextColumns.charIndex(S, 3));
    assertEquals(4, TextColumns.charIndex(S, 99)); // clamped at the end
  }

  @Test public void nextAndPrevNeverLandBetweenTheHalves() {
    assertEquals(1, TextColumns.next(S, 0));
    assertEquals(3, TextColumns.next(S, 1));
    assertEquals(4, TextColumns.next(S, 3));
    assertEquals(4, TextColumns.next(S, 4));
    assertEquals(0, TextColumns.prev(S, 1));
    assertEquals(1, TextColumns.prev(S, 3));
    assertEquals(1, TextColumns.prev(S, 2)); // from the low half back to the pair start
    assertEquals(0, TextColumns.prev(S, 0));
  }

  @Test public void normalizeAndCeilKeepAPairWhole() {
    assertEquals(1, TextColumns.normalize(S, 1));
    assertEquals(1, TextColumns.normalize(S, 2)); // low half -> pair start
    assertEquals(3, TextColumns.normalize(S, 3));
    assertEquals(3, TextColumns.ceil(S, 2));   // an end between the halves includes the pair
    assertEquals(1, TextColumns.ceil(S, 1));   // before the pair: unchanged
    assertEquals(3, TextColumns.ceil(S, 3));
  }

  @Test public void columnsPastTheEndOfTheTextStillCountOneCellEach() {
    assertEquals(7, TextColumns.cellOfColumn(S, 8));  // 3 cells + 5 past the end
    assertEquals(8, TextColumns.charColumn(S, 7));     // back to the char column
  }

  @Test public void aNormalStringHasIdenticalColumns() {
    String t = "hello";
    for (int i = 0; i <= t.length(); i++) {
      assertEquals(i, TextColumns.cellOf(t, i));
      assertEquals(i, TextColumns.charIndex(t, i));
      assertEquals(i, TextColumns.cellOfColumn(t, i));
      assertEquals(i, TextColumns.charColumn(t, i));
    }
  }
}
