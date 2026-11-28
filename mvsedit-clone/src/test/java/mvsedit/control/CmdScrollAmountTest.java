package mvsedit.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class CmdScrollAmountTest {
  @Test public void bareNumbers() {
    assertEquals(10, EditController.commandScrollAmount("10"));
    assertEquals(7, EditController.commandScrollAmount(" 7 "));
    assertEquals(1, EditController.commandScrollAmount("0")); // clamped like the Scroll field
    assertEquals(25, EditController.commandScrollAmount("25"));
  }

  @Test public void onlyATopLevelNumber() {
    assertNull(EditController.commandScrollAmount(null));
    assertNull(EditController.commandScrollAmount(""));
    assertNull(EditController.commandScrollAmount("   "));
    assertNull(EditController.commandScrollAmount("M"));
    assertNull(EditController.commandScrollAmount("MAX"));
    assertNull(EditController.commandScrollAmount("FIND 5"));
    assertNull(EditController.commandScrollAmount("UP 5"));
    assertNull(EditController.commandScrollAmount("5.0"));
    assertNull(EditController.commandScrollAmount("-3"));
    assertNull(EditController.commandScrollAmount("5x"));
  }
}
