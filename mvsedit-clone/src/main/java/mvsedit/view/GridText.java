package mvsedit.view;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a painted text run so that every character lands on exactly one
 * screen cell.
 *
 * <p>Painted with {@code Graphics.drawString} a whole string advances by the
 * <i>glyph</i> widths of the font: a TAB, a zero-width format mark or a
 * character the font draws with a different advance moves everything after it
 * off the 3270 grid, so the character row stops lining up with its hex rows
 * (HX/HXX) and with the cursor. The safe characters of a run are drawn as one
 * string (fast path); every other character is drawn alone at its own cell.
 *
 * <p>A surrogate pair (a UTF-8 4-byte character) is one code point and one
 * cell: it is always a piece of its own, so the characters after it keep their
 * cell instead of moving one column left (the pair would otherwise be counted
 * as two characters by the model but painted as one glyph).
 *
 * <p>Pure and headless-testable: the advance of a character is a callback.
 */
public final class GridText {
  /** Glyph advance of one character, in pixels (normally FontMetrics.charWidth). */
  public interface Advance { int of(char c); }

  /** A drawable piece: {@code cell} is the 0-based code-point offset from the
   *  start of the split range, {@code text} is what has to be drawn there. */
  public static final class Piece {
    public final int cell;
    public final String text;

    Piece(int cell, String text) { this.cell = cell; this.text = text; }

    @Override public String toString() { return cell + ":" + text; }
  }

  private GridText() {}

  /**
   * Pieces covering {@code s[from .. to)}, split so that every piece is either
   * a single code point whose glyph is not one cell wide, a surrogate pair, or
   * a run of characters that all advance exactly {@code cellWidth}.
   *
   * <p>{@code from}/{@code to} are {@code char} indices; {@code cell} counts
   * code points. A range that ends between the two halves of a pair is
   * extended to include the whole pair.
   */
  public static List<Piece> pieces(String s, int from, int to, int cellWidth, Advance adv) {
    List<Piece> out = new ArrayList<>();
    if (s == null || adv == null || cellWidth <= 0) return out;
    int a = Math.max(0, from);
    int b = Math.min(s.length(), Math.max(a, to));
    if (b < s.length() && TextColumns.isPair(s, b - 1)) b++; // never split a pair
    int i = a;
    int cell = 0;
    while (i < b) {
      if (TextColumns.isPair(s, i)) {
        out.add(new Piece(cell, s.substring(i, i + 2)));
        i += 2;
        cell++;
      } else if (adv.of(s.charAt(i)) != cellWidth) {
        out.add(new Piece(cell, String.valueOf(s.charAt(i))));
        i++;
        cell++;
      } else {
        int j = i;
        while (j < b && !TextColumns.isPair(s, j) && adv.of(s.charAt(j)) == cellWidth) j++;
        out.add(new Piece(cell, s.substring(i, j)));
        cell += j - i;
        i = j;
      }
    }
    return out;
  }
}
