package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.awt.*;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

public class AntialiasTest {
  @Test public void labels() {
    assertEquals("Off", Antialias.OFF.label());
    assertEquals("HRGB", Antialias.HRGB.label());
    assertEquals("GASP", Antialias.GASP.label());
  }

  @Test public void fromLabel() {
    assertEquals(Antialias.OFF, Antialias.fromLabel("Off"));
    assertEquals(Antialias.HRGB, Antialias.fromLabel("HRGB"));
    assertEquals(Antialias.GASP, Antialias.fromLabel("GASP"));
    assertEquals(Antialias.OFF, Antialias.fromLabel("off"));
    assertEquals(Antialias.GASP, Antialias.fromLabel("gasp"));
    assertEquals(Antialias.HRGB, Antialias.fromLabel("bogus"));
    assertEquals(Antialias.HRGB, Antialias.fromLabel(null));
  }

  @Test public void hintMapping() {
    assertSame(RenderingHints.VALUE_TEXT_ANTIALIAS_OFF, Antialias.OFF.hint());
    assertSame(RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB, Antialias.HRGB.hint());
    assertSame(RenderingHints.VALUE_TEXT_ANTIALIAS_GASP, Antialias.GASP.hint());
  }

  @Test public void roundTrip() {
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test-antialias");
    try {
      assertEquals(Antialias.HRGB, Antialias.load(tmp)); // default
      Antialias.save(tmp, Antialias.OFF);
      assertEquals(Antialias.OFF, Antialias.load(tmp));
      Antialias.save(tmp, Antialias.GASP);
      assertEquals(Antialias.GASP, Antialias.load(tmp));
      Antialias.save(tmp, null);
      assertEquals(Antialias.HRGB, Antialias.load(tmp));
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }
}
