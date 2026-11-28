package mvsedit.view;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BarItemWidthTest {
  private JMenuItem item(String text, int size) {
    JMenuItem m = new JMenuItem(text);
    m.setFont(new Font(Font.MONOSPACED, Font.PLAIN, size));
    return m;
  }

  @Test public void pinnedToMeasuredText() {
    JMenuItem m = item("Fonts", 14);
    EditFrame.fitBarItemWidth(m, 16);
    Dimension pref = m.getPreferredSize();
    Dimension max = m.getMaximumSize();
    int expected = m.getFontMetrics(m.getFont()).stringWidth("Fonts") + 16;
    assertEquals(expected, pref.width);
    assertEquals(expected, max.width);
    assertTrue(pref.height > 0); // natural height kept
  }

  @Test public void followsFontChange() {
    JMenuItem m = item("Fonts", 14);
    EditFrame.fitBarItemWidth(m, 16);
    int w14 = m.getPreferredSize().width;
    m.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 22));
    EditFrame.fitBarItemWidth(m, 16); // must re-measure, not reuse the frozen width
    assertTrue(m.getPreferredSize().width > w14);
    assertEquals(m.getPreferredSize().width, m.getMaximumSize().width);
  }

  @Test public void nullSafe() {
    EditFrame.fitBarItemWidth(null, 16); // must not throw
  }

  /** Il padding delle voci della barra segue il font (un carattere): cosi' la
   *  barra resta piu' stretta della griglia anche a 40 colonne, e con un font
   *  piu' grande non si "congela" alla larghezza del font precedente. */
  @Test public void theBarPadScalesWithTheFont() {
    JMenuItem small = item("Settings", 10);
    JMenuItem big = item("Settings", 24);
    int padSmall = EditFrame.barItemPad(small);
    int padBig = EditFrame.barItemPad(big);
    assertTrue(padSmall >= 2, "minimo leggibile: " + padSmall);
    assertTrue(padBig > padSmall, padSmall + " vs " + padBig);
    // al massimo un carattere del font (piu' il minimo): la barra non si allarga
    assertEquals(Math.max(2, big.getFontMetrics(big.getFont()).charWidth('M')
        * EditFrame.BAR_ITEM_PAD_CHARS), padBig);
  }

  private JMenuBar bar(int size) {
    JMenuBar bar = new JMenuBar();
    for (String s : new String[] { "File", "Edit", "Settings", "Language", "Help" })
      bar.add(item(s, size));
    return bar;
  }

  private int text(JMenuBar bar) {
    int t = 0;
    for (int i = 0; i < bar.getComponentCount(); i++) {
      JMenuItem it = (JMenuItem) bar.getComponent(i);
      t += it.getFontMetrics(it.getFont()).stringWidth(it.getText());
    }
    return t;
  }

  private int total(JMenuBar bar) {
    int w = 0;
    for (int i = 0; i < bar.getComponentCount(); i++) w += bar.getComponent(i).getPreferredSize().width;
    return w;
  }

  /** La griglia vince sempre: se la barra non ci sta, si stringe il padding
   *  (fino a 0), mai la griglia - cosi' la finestra resta larga 40 colonne. */
  @Test public void theBarIsSqueezedToTheGridAndNeverWider() {
    JMenuBar bar = bar(10);
    int text = text(bar);
    EditFrame.fitBarToWidth(bar, 400); // spazio abbondante: padding naturale
    int natural = total(bar);
    assertTrue(natural > text);
    assertEquals(natural, text(bar) + 5 * EditFrame.barItemPad((JMenuItem) bar.getComponent(0)));

    EditFrame.fitBarToWidth(bar, 250); // ci sta con meno padding
    assertTrue(total(bar) <= 250, total(bar) + " <= 250");
    assertTrue(total(bar) >= text);

    EditFrame.fitBarToWidth(bar, text); // spazio zero: solo il testo
    assertEquals(text, total(bar));

    EditFrame.fitBarToWidth(bar, 10); // nemmeno il testo ci sta: non si va sotto
    assertEquals(text, total(bar));
  }
}
