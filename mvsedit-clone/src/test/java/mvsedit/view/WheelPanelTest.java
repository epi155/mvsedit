package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.awt.event.MouseWheelEvent;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The panel forwards the wheel rotation to the controller hook. */
public class WheelPanelTest {
  private static EditPanel panel() {
    Buffer b = new Buffer();
    for (int i = 0; i < 100; i++) b.getLines().add(new Line("L" + i));
    EditPanel p = new EditPanel(b);
    p.setSize(1200, 600);
    p.doLayout();
    return p;
  }

  private static void wheel(EditPanel p, int rotation) {
    long now = System.currentTimeMillis();
    p.dispatchEvent(new MouseWheelEvent(p, MouseWheelEvent.MOUSE_WHEEL, now, 0, 10, 10, 0,
        false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, rotation));
  }

  @Test public void theRotationReachesTheHook() {
    EditPanel p = panel();
    try {
      AtomicInteger got = new AtomicInteger();
      p.setOnWheel(got::set);
      wheel(p, 1);
      assertEquals(1, got.get(), "down stays positive");
      wheel(p, -1);
      assertEquals(-1, got.get(), "up stays negative");
    } finally { p.stopBlink(); }
  }

  @Test public void aWheelWithoutAHookIsANoOp() {
    EditPanel p = panel();
    try {
      wheel(p, 1);
      wheel(p, -1);
      assertNull(p.getSelection(), "the wheel never selects");
      assertEquals(0, p.getGridRow(), "and never moves the cursor");
    } finally { p.stopBlink(); }
  }
}
