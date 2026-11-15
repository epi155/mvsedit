package mvsedit.view;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics;
import javax.swing.JTextField;

/**
 * Title-row field. Behaves (and is used) like a plain {@link JTextField} for the
 * caret/column maths, but paints one flagged character (the dirty '*' after the
 * dataset) in red instead of the field's normal green.
 */
public class TitleField extends JTextField {
  private int star = -1;

  /** Column of the character to paint as a red '*', or -1 for none. */
  public void setStar(int col) {
    if (col == star) return;
    star = col;
    repaint();
  }

  @Override protected void paintComponent(Graphics g) {
    super.paintComponent(g);
    if (star < 0 || star >= getText().length()) return;
    FontMetrics fm = g.getFontMetrics(getFont());
    int cw = fm.charWidth('*');
    int x = getInsets().left + cw * star;
    int y = getInsets().top + fm.getAscent();
    // wipe the green glyph, then stamp the red one on the same cell
    Color fg = g.getColor();
    g.setColor(getBackground());
    g.fillRect(x, getInsets().top, cw, fm.getHeight());
    g.setColor(ColorTheme3270.KEYWORD_RED);
    g.drawString("*", x, y);
    g.setColor(fg);
  }
}
