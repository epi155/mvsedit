package mvsedit.view;

import javax.swing.*;
import java.awt.*;

/**
 * Output window of the STRUCT / STRUCTURE command: the record layout of a
 * COBOL copybook, as the monospaced table built by
 * {@link mvsedit.cobol.LayoutText}.
 *
 * <p>It behaves like the TREE text window: read-only but selectable and
 * copyable, black on white, the editor font at the menu size, vertical and
 * horizontal scrollbars, and a width that follows the table (between
 * {@link TreeWindow#MIN_WIDTH}-like bounds) at a fixed height.
 */
public final class StructureWindow {
  private StructureWindow() {}

  /** Fixed window height (the table scrolls). */
  static final int HEIGHT = 600;

  /** Open the window (always on the EDT); {@code font} null = the default. */
  public static void show(String text, String title, FontSpec font) {
    FontSpec spec = font == null
        ? new FontSpec(Fonts.pickMono(), FontSpec.DEFAULT_SIZE) : font;
    SwingUtilities.invokeLater(() -> build(text, title, spec));
  }

  private static void build(String text, String title, FontSpec spec) {
    JFrame frame = new JFrame(
        title == null || title.trim().isEmpty() ? "STRUCT" : title.trim());
    frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    JTextArea area = new JTextArea(text == null ? "" : text);
    area.setEditable(false); // read only, but selectable and copyable
    area.setLineWrap(false);
    area.setFont(Fonts.tree(spec));
    area.setForeground(Color.BLACK);
    area.setBackground(Color.WHITE);
    area.setCaretColor(Color.BLACK);
    area.setSelectionColor(new Color(0, 120, 215));
    area.setSelectedTextColor(Color.WHITE);
    JScrollPane sp = new JScrollPane(area);
    sp.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
    sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
    sp.getViewport().setBackground(Color.WHITE);
    frame.setContentPane(sp);
    FontMetrics fm = area.getFontMetrics(area.getFont());
    frame.setSize(new Dimension(TreeWindow.windowWidth(columns(text), fm.charWidth('M')), HEIGHT));
    frame.setLocationByPlatform(true);
    frame.setVisible(true);
  }

  /** Widest line of the table in character cells. Pure, headless-testable. */
  public static int columns(String text) {
    if (text == null) return 0;
    int max = 0;
    for (String line : text.split("\n", -1)) {
      max = Math.max(max, line.codePointCount(0, line.length()));
    }
    return max;
  }
}
