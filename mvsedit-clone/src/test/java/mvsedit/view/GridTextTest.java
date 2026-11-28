package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The character row must land on the 3270 grid one character per cell, even
 * when a glyph is not exactly one cell wide (TAB, zero-width marks, exotic
 * chars): otherwise the row drifts away from its HX/HXX hex rows and from the
 * cursor.
 */
public class GridTextTest {
  private static final int CW = 8;
  /** Every character advances one cell (a normal monospaced glyph). */
  private static final GridText.Advance NORMAL = c -> CW;

  private static String dump(List<GridText.Piece> ps) {
    StringBuilder sb = new StringBuilder();
    for (GridText.Piece p : ps) sb.append(p.cell).append(':').append(p.text).append('|');
    return sb.toString();
  }

  @Test public void aPlainRunIsOnePiece() {
    List<GridText.Piece> ps = GridText.pieces("ABCD", 0, 4, CW, NORMAL);
    assertEquals("0:ABCD|", dump(ps));
  }

  @Test public void aZeroWidthCharacterIsDrawnAloneOnItsCell() {
    // "AB\tCD": the TAB draws nothing but it still owns one cell
    String s = "AB\tCD";
    GridText.Advance adv = c -> c == '\t' ? 0 : CW;
    assertEquals("0:AB|2:\t|3:CD|", dump(GridText.pieces(s, 0, s.length(), CW, adv)));
  }

  @Test public void aWideGlyphIsDrawnAloneToo() {
    // a double-width glyph (CJK) must not push the rest of the row
    String s = "A\u4E2DB";
    GridText.Advance adv = c -> c == '\u4E2D' ? 2 * CW : CW;
    assertEquals("0:A|1:\u4E2D|2:B|", dump(GridText.pieces(s, 0, s.length(), CW, adv)));
  }

  @Test public void everyOddCharacterKeepsItsOwnCell() {
    String s = "\t\tAB";
    GridText.Advance adv = c -> c == '\t' ? 0 : CW;
    assertEquals("0:\t|1:\t|2:AB|", dump(GridText.pieces(s, 0, s.length(), CW, adv)));
  }

  @Test public void fromToClipTheRange() {
    List<GridText.Piece> ps = GridText.pieces("ABCDEF", 2, 5, CW, NORMAL);
    assertEquals("0:CDE|", dump(ps));
  }

  @Test public void aSurrogatePairIsOnePieceOneCell() {
    // A, U+1F600 (a UTF-8 4-byte character, two Java chars), B
    String s = "A\uD83D\uDE00B";
    assertEquals("0:A|1:\uD83D\uDE00|2:B|",
        dump(GridText.pieces(s, 0, s.length(), CW, NORMAL)));
  }

  @Test public void aRangeEndingInsideAPairKeepsTheWholePair() {
    String s = "A\uD83D\uDE00B";
    // to = 2 falls between the high and the low surrogate
    assertEquals("0:A|1:\uD83D\uDE00|", dump(GridText.pieces(s, 0, 2, CW, NORMAL)));
  }

  @Test public void outOfRangeIsEmpty() {
    assertTrue(GridText.pieces("", 0, 3, CW, NORMAL).isEmpty());
    assertTrue(GridText.pieces(null, 0, 3, CW, NORMAL).isEmpty());
    assertTrue(GridText.pieces("AB", 5, 9, CW, NORMAL).isEmpty());
    assertTrue(GridText.pieces("AB", 0, 2, 0, NORMAL).isEmpty());
  }
}
