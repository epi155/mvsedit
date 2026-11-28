package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.awt.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class GeometryPreferredSizeTest {
  private Buffer buf() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("hello"));
    return b;
  }

  @Test public void neverCollapses() {
    EditPanel p = new EditPanel(buf());
    try {
      Dimension d = p.getPreferredSize();
      assertTrue(d.width > 100 && d.height > 100, "fallback preferred size must be usable, got " + d);
    } finally {
      p.stopBlink();
    }
  }

  @Test public void followsGeometry() {
    EditPanel p = new EditPanel(buf());
    try {
      p.setGeometry(80, 18);
      Dimension d = p.getPreferredSize();
      assertEquals(80 * p.cellWidth(), d.width);
      int pad = p.cellHeight() - p.getFontMetrics(Fonts.grid(p.getFontSpec())).getAscent();
      assertEquals((18 + 2) * p.cellHeight() + pad, d.height);
      assertEquals(20, p.visibleRows());
      assertEquals(72, p.visibleCols()); // the 72-col text area of the 80-col grid
    } finally {
      p.stopBlink();
    }
  }

  @Test public void lastRowDescenderFits() {
    EditPanel p = new EditPanel(buf());
    try {
      p.setGeometry(80, 18);
      FontMetrics fm = p.getFontMetrics(Fonts.grid(p.getFontSpec()));
      int rows = p.visibleRows();
      int d = p.getPreferredSize().height;
      // bottom row baseline sits at rows*ch: its descender must stay in-panel
      assertTrue(rows * p.cellHeight() + fm.getDescent() <= d,
          "last row descender clipped: " + (rows * p.cellHeight() + fm.getDescent()) + " > " + d);
      // the reserve must not amount to a whole extra row
      assertTrue(d < (rows + 1) * p.cellHeight());
    } finally {
      p.stopBlink();
    }
  }
}
