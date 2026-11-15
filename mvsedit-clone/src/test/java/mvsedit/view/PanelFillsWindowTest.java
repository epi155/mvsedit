package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import java.awt.Dimension;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Regression: no blank rows between content and the message line. */
public class PanelFillsWindowTest {
  private Buffer buf(int n) {
    Buffer b = new Buffer();
    for (int i = 0; i < n; i++) b.getLines().add(new Line("line " + i));
    return b;
  }

  @Test public void preferredHeightMatchesVisibleRows() {
    EditPanel p = new EditPanel(buf(30));
    try {
      p.setGeometry(80, 20); // 80x24: 20 content lines
      Dimension d = p.getPreferredSize();
      assertEquals(d.height / Math.max(1, p.cellHeight()), p.visibleRows(),
          "paint rows must fill the packed window height");
    } finally {
      p.stopBlink();
    }
  }

  @Test public void noBlanksOnShortFile() {
    EditPanel p = new EditPanel(buf(20));
    try {
      p.setGeometry(80, 20);
      int rows = p.visibleRows(); // 22
      MarkerRules.Result m = MarkerRules.compute(0, rows, 20);
      // top + 20 + bottom fills the panel exactly
      assertEquals(rows, 1 + m.drawn + 1 + MarkerRules.MESSAGE_ROW);
      assertTrue(m.showTop && m.showBottom);
    } finally {
      p.stopBlink();
    }
  }

  @Test public void noBlanksOnLongFile() {
    EditPanel p = new EditPanel(buf(100));
    try {
      p.setGeometry(80, 20);
      int rows = p.visibleRows();
      MarkerRules.Result m = MarkerRules.compute(0, rows, 100);
      // top + capacity fills the panel exactly (bottom hidden: more below)
      assertEquals(rows, 1 + m.drawn + MarkerRules.MESSAGE_ROW);
      assertFalse(m.showBottom);
    } finally {
      p.stopBlink();
    }
  }
}
