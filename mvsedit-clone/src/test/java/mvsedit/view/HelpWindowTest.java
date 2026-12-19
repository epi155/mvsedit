package mvsedit.view;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/** The help body is a read-only, monospaced, scrollable text area. */
public class HelpWindowTest {
  @Test public void theBodyIsSelectableButReadOnly() {
    String body = HelpText.extensionsBody(Locale.ENGLISH);
    JTextArea area = HelpWindow.area(body);
    assertEquals(body, area.getText());
    assertFalse(area.isEditable());
    assertFalse(area.getLineWrap());
    assertEquals(HelpSize.columns(body), area.getColumns());
    assertEquals(HelpSize.rows(body), area.getRows()); // capped: the rest scrolls
    assertTrue(area.getFont().getSize() > 0);
  }

  @Test public void theScrollableContentUsesTheArea() {
    String body = HelpText.prefixBody(Locale.ENGLISH);
    JScrollPane sp = HelpWindow.content(body);
    assertTrue(sp.getViewport().getView() instanceof JTextArea);
    assertEquals(body, ((JTextArea) sp.getViewport().getView()).getText());
    assertEquals(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, sp.getVerticalScrollBarPolicy());
    assertEquals(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED, sp.getHorizontalScrollBarPolicy());
  }

  @Test public void aShortPageNeedsNoScroll() {
    String body = HelpText.aboutBody(Locale.ENGLISH, "1.2.3");
    JTextArea area = HelpWindow.area(body);
    assertEquals(HelpSize.lines(body), area.getRows());
    assertFalse(HelpSize.scrolls(body));
  }

  /** The SORT syntax block carries localized hover tooltips. */
  @Test public void sortSyntaxKeywordsCarryHoverTooltips() throws Exception {
    Locale current = Locale.getDefault();
    String body = HelpText.extensionsBody(current);
    JTextArea area = HelpWindow.area(body);
    area.setSize(700, 400);
    int at = body.indexOf("INCLUDE");
    java.awt.geom.Rectangle2D r = area.modelToView2D(at);
    assertNotNull(r, "layout available headless");
    int x = (int) r.getX() + 1;
    int y = (int) (r.getY() + r.getHeight() / 2);
    java.awt.event.MouseEvent e = new java.awt.event.MouseEvent(area,
        java.awt.event.MouseEvent.MOUSE_MOVED, 0, 0, x, y, 0, false);
    assertEquals(HelpTooltips.textAt(body, at, current), area.getToolTipText(e));
  }

  @Test public void aNullBodyIsAnEmptyArea() {
    JTextArea area = HelpWindow.area(null);
    assertEquals("", area.getText());
    assertEquals(1, area.getRows());
    assertEquals(HelpSize.columns(null), area.getColumns());
  }
}
