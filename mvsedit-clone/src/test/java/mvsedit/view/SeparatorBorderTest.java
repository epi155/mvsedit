package mvsedit.view;

import java.awt.Insets;
import javax.swing.JPanel;
import javax.swing.border.Border;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class SeparatorBorderTest {
  @Test public void topRuleOnly() {
    Border b = EditFrame.separatorBorder();
    assertNotNull(b);
    Insets in = b.getBorderInsets(new JPanel());
    assertEquals(5, in.top); // 4px gap + 1px rule
    assertEquals(0, in.left);
    assertEquals(0, in.bottom);
    assertEquals(0, in.right);
  }
}
