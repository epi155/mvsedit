package mvsedit.model;

import org.junit.jupiter.api.Test;

import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class ScrollPrefTest {
  @Test public void roundTrip() {
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test-scroll");
    try {
      ScrollPref.save(tmp, "HALF");
      assertEquals("HALF", ScrollPref.load(tmp));
      ScrollPref.save(tmp, "7");
      assertEquals("7", ScrollPref.load(tmp));
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }

  @Test public void defaultsAndTrim() {
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test-scroll2");
    try {
      assertEquals("PAGE", ScrollPref.load(tmp)); // nothing stored yet: ISPF default
      ScrollPref.save(tmp, "  page ");
      assertEquals("page", ScrollPref.load(tmp));
      ScrollPref.save(tmp, "   ");
      assertEquals("PAGE", ScrollPref.load(tmp));
      ScrollPref.save(tmp, null);
      assertEquals("PAGE", ScrollPref.load(tmp));
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }

  @Test public void valuesSurviveParsing() {
    // everything load() returns must be accepted by the scroll engine input
    for (String s : new String[]{"CSR", "PAGE", "HALF", "DATA", "MAX", "7"}) {
      assertEquals(s, ScrollMode.parse(s).toString());
    }
  }
}
