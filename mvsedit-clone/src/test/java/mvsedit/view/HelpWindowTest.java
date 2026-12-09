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

  @Test public void aNullBodyIsAnEmptyArea() {
    JTextArea area = HelpWindow.area(null);
    assertEquals("", area.getText());
    assertEquals(1, area.getRows());
    assertEquals(HelpSize.columns(null), area.getColumns());
  }
}
