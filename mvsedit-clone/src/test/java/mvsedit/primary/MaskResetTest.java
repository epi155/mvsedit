package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * RESET removes the virtual =MASK> rows and the pending mask text; the confirmed
 * mask itself stays in the profile.
 */
public class MaskResetTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void resetAllRemovesTheMaskRows() {
    Buffer b = buf("A", "B", "C");
    b.setMaskAbove(1, true);
    b.getProfile().mask.setDraft("TPL");
    b.getProfile().mask.commit();
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET ALL", 10, 80);
    assertFalse(b.isMaskAbove(1));
    assertEquals("TPL", b.getProfile().mask.defined(), "the definition stays");
    assertTrue(o.message.contains("reset"), o.message);
  }

  @Test public void resetAllDropsThePendingMaskDraft() {
    Buffer b = buf("A");
    b.setMaskAbove(0, true);
    b.getProfile().mask.setDraft("OLD");
    b.getProfile().mask.commit();
    b.getProfile().mask.setDraft("NEW"); // typed, never confirmed
    new PrimaryEngine().exec(b, "RESET ALL", 10, 80);
    assertEquals("OLD", b.getProfile().mask.draft());
    assertEquals("OLD", b.getProfile().mask.defined());
  }

  @Test public void resetAllOnACleanBufferStillWorks() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET", 10, 80);
    assertEquals("0 reset", o.message);
  }

  @Test public void maskIsNotAPrimaryCommand() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "MASK", 10, 80);
    assertFalse("MASK set".equals(o.message), "MASK is only a line command");
    assertFalse(b.getProfile().mask.isDefined());
  }
}
