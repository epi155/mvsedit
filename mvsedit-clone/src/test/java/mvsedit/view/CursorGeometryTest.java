package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class CursorGeometryTest {
  @Test public void cursorBelowMarker() {
    int ch = 18;
    // rel=0 (first data row) must sit below the Top-of-Data marker: y = 2*ch, not 1*ch
    assertEquals(2 * ch, EditPanel.cursorRowToY(0, ch));
    assertEquals(3 * ch, EditPanel.cursorRowToY(1, ch));
    assertEquals((7 + 2) * ch, EditPanel.cursorRowToY(7, ch));
  }
}
