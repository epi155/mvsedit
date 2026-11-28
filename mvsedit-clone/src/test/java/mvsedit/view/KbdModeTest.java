package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class KbdModeTest {
  @Test public void labels() {
    assertEquals(KbdMode.PC, KbdMode.fromLabel("PC"));
    assertEquals(KbdMode.HOST, KbdMode.fromLabel("host"));
    assertEquals(KbdMode.PC, KbdMode.fromLabel("bogus"));
    assertEquals(KbdMode.PC, KbdMode.fromLabel(null));
  }

  @Test public void roundTrip() {
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test-kbd");
    try {
      assertEquals(KbdMode.PC, KbdMode.load(tmp)); // default
      KbdMode.save(tmp, KbdMode.HOST);
      assertEquals(KbdMode.HOST, KbdMode.load(tmp));
      KbdMode.save(tmp, null);
      assertEquals(KbdMode.PC, KbdMode.load(tmp));
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }
}
