package mvsedit.edit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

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

  @Test public void primaryIsHeadlessSafe() {
    assertDoesNotThrow(() -> SysClip.writePrimary("x"));
    // null when headless / unsupported: the caller falls back to the clipboard
    assertDoesNotThrow(SysClip::readPrimary);
    assertDoesNotThrow(SysClip::primaryAvailable);
  }

  @Test public void middleClickPrefersThePrimarySelection() {
    assertEquals("selected", SysClip.pick("selected", "copied"));
    assertEquals("copied", SysClip.pick("", "copied"));
    assertEquals("copied", SysClip.pick(null, "copied"));
    assertNull(SysClip.pick(null, null));
    assertNull(SysClip.pick("", ""));
  }
}
