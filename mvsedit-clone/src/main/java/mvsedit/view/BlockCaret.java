package mvsedit.view;

import javax.swing.text.DefaultCaret;
import javax.swing.text.JTextComponent;
import java.awt.*;

/**
 * Mainframe-style block caret for Command/Scroll fields.
 * Fixed (never blinks): white cell with the dark-gray glyph on top.
 */
public class BlockCaret extends DefaultCaret {
  /** Extra paint condition for a frozen cursor while the window is inactive. */
  private java.util.function.BooleanSupplier keepWhenInactive = () -> false;

  public BlockCaret() {
    setBlinkRate(0);
  }

  /**
   * Keep painting the block when the whole window loses the focus (the caret
   * is otherwise hidden by {@link DefaultCaret#focusLost}). The supplier is
   * asked on every paint, so an internal focus move still hides it.
   */
  public void setKeepWhenInactive(java.util.function.BooleanSupplier keep) {
    keepWhenInactive = keep == null ? () -> false : keep;
  }

  @Override protected synchronized void damage(Rectangle r) {
    JTextComponent c = getComponent();
    if (c == null) return;
    if (r == null) {
      // DefaultCaret reports visibility/focus changes with a null rect:
      // repaint the last known cell (or the whole field) instead of dropping it,
      // otherwise a never-typed field (row 1) never paints its block.
      if (width > 0 && height > 0) c.repaint(x, y, width + 2, height + 2);
      else c.repaint();
      return;
    }
    // damage a full character cell so the previous block is erased
    FontMetrics fm = c.getFontMetrics(c.getFont());
    int cw = fm.charWidth('M');
    x = r.x; y = r.y; width = cw;
    height = r.height > 0 ? r.height : fm.getHeight();
    c.repaint(x, y, width + 2, height + 2);
  }

  @Override public void paint(Graphics g) {
    JTextComponent c = getComponent();
    if (c == null) return;
    // the block is frozen (still painted) when the window is inactive and this
    // field was the last one with the focus
    if (!isVisible() && !keepWhenInactive.getAsBoolean()) return;
    try {
      Rectangle r = c.modelToView(getDot());
      if (r == null) return;
      FontMetrics fm = c.getFontMetrics(c.getFont());
      int cw = fm.charWidth('M');
      int h = r.height > 0 ? r.height : fm.getHeight();
      g.setColor(c.getCaretColor());
      g.fillRect(r.x, r.y, cw, h);
      String txt = c.getText();
      int dot = getDot();
      if (dot >= 0 && dot < txt.length()) {
        g.setColor(Color.DARK_GRAY);
        // a control character has no glyph: show the substitute in the cell
        g.drawString(String.valueOf(CtrlGlyphs.display(txt.charAt(dot))), r.x, r.y + fm.getAscent());
      }
    } catch (Exception ignored) { /* bad location: no caret */ }
  }
}
