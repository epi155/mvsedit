package mvsedit.view;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ChromeRowHeightTest {
  private JPanel row(String text, int size) {
    JPanel p = new JPanel();
    JLabel l = new JLabel(text);
    l.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, size));
    p.add(l);
    return p;
  }

  @Test public void widthFollowsFontChange() {
    JPanel p = row("Command ===> ", 14);
    EditFrame.forceRowHeight(p, 20);
    int w14 = p.getPreferredSize().width;
    assertEquals(20, p.getPreferredSize().height);
    // same strip, bigger font: width must grow, height pinned
    for (java.awt.Component c : p.getComponents())
      c.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 22));
    EditFrame.forceRowHeight(p, 26);
    Dimension d = p.getPreferredSize();
    assertEquals(26, d.height);
    assertTrue(d.width > w14, "width must be re-measured, not frozen at first pack");
  }

  @Test public void nullSafe() {
    EditFrame.forceRowHeight(null, 20); // must not throw
    EditFrame.forceRowHeight(new JPanel(), 0);
  }
}
