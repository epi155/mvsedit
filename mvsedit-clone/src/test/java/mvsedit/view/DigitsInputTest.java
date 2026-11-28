package mvsedit.view;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The numeric input of the LRECL popup: ten digits accepted, ten columns wide,
 * and never stretched by the longer prompt label above it. Headless: no frame
 * is needed to create and lay out the components.
 */
public class DigitsInputTest {
  @Test public void theLreclFieldIsTenColumnsWide() {
    JTextField f = AppIcon.digitsField("80", RecordWidth.MAX_DIGITS);
    assertEquals(10, f.getColumns());
    assertEquals(10, RecordWidth.MAX_DIGITS); // one column per digit
  }

  @Test public void aShortLimitKeepsAUsableField() {
    assertEquals(4, AppIcon.digitsField("1", 1).getColumns());
    assertEquals(6, AppIcon.digitsField("1", 6).getColumns());
  }

  @Test public void theFieldKeepsItsWidthNextToALongerPrompt() {
    JTextField f = AppIcon.digitsField("80", RecordWidth.MAX_DIGITS);
    JPanel row = AppIcon.digitsRow("Maximum characters per line", f);
    row.setSize(row.getPreferredSize());
    row.doLayout();
    for (Component c : row.getComponents())
      if (c instanceof JPanel) ((JPanel) c).doLayout();
    assertEquals(f.getPreferredSize().width, f.getWidth(),
        "the field must stay ten columns wide, not fill the row");
    assertTrue(row.getPreferredSize().width > f.getWidth(),
        "the prompt is wider: the extra space must stay empty");
  }

  @Test public void theDocumentAcceptsAtMostTenDigits() throws Exception {
    JTextField f = AppIcon.digitsField("", RecordWidth.MAX_DIGITS);
    for (char c : "1234567890".toCharArray())
      f.getDocument().insertString(f.getDocument().getLength(), "" + c, null);
    assertEquals("1234567890", f.getText());
    f.getDocument().insertString(f.getDocument().getLength(), "9", null);
    assertEquals("1234567890", f.getText(), "an eleventh digit must be refused");
  }
}
