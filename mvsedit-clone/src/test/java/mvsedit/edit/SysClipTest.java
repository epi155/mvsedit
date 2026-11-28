package mvsedit.edit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** System clipboard bridge never breaks headless/sandboxed runs. */
public class SysClipTest {
  @Test public void headlessSafe() {
    assertDoesNotThrow(() -> SysClip.write("x"));
    String r = SysClip.read(); // null when headless, round-trip otherwise
    if (r != null) {
      SysClip.write("hello-clip");
      assertEquals("hello-clip", SysClip.read());
    } else {
      assertFalse(SysClip.available());
    }
  }
}
