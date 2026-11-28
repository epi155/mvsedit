package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;

public class ScreenGeometryTest {
  @Test public void dataLinesAccounting() {
    assertEquals(21, ScreenGeometry.MODEL_80x24.dataLines()); // 24-1-2
    assertEquals(29, ScreenGeometry.MODEL_80x32.dataLines());
    assertEquals(40, ScreenGeometry.MODEL_80x43.dataLines());
    assertEquals(24, ScreenGeometry.MODEL_132x27.dataLines());
    assertEquals(72, ScreenGeometry.MODEL_80x24.dataCols());  // 80 - (tappo + 6 prefix + separatore)
    assertEquals(124, ScreenGeometry.MODEL_132x27.dataCols()); // 132 - 8
    for (ScreenGeometry g : ScreenGeometry.presets())
      assertEquals(g.rows(), g.dataLines() + ScreenGeometry.SCREEN_CHROME_ROWS + ScreenGeometry.MARKER_ROWS);
  }
  @Test public void labels() {
    assertEquals(ScreenGeometry.MODEL_80x24, ScreenGeometry.fromLabel("80x24"));
    assertEquals(ScreenGeometry.MODEL_132x27, ScreenGeometry.fromLabel("132x27"));
    assertEquals(ScreenGeometry.MODEL_80x24, ScreenGeometry.fromLabel("bogus")); // default
  }
  @Test public void prefsRoundTrip() {
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test");
    try {
      ScreenGeometry.MODEL_132x27.save(tmp);
      assertEquals(ScreenGeometry.MODEL_132x27, ScreenGeometry.load(tmp));
      ScreenGeometry.MODEL_80x24.save(tmp);
      assertEquals(ScreenGeometry.MODEL_80x24, ScreenGeometry.load(tmp));
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }

  @Test public void theFourModelNumbersAreTheMenuPresets() {
    assertEquals(2, ScreenGeometry.MODEL_80x24.modelNumber());
    assertEquals(3, ScreenGeometry.MODEL_80x32.modelNumber());
    assertEquals(4, ScreenGeometry.MODEL_80x43.modelNumber());
    assertEquals(5, ScreenGeometry.MODEL_132x27.modelNumber());
    assertEquals(4, ScreenGeometry.presets().size());
    assertEquals(ScreenGeometry.MODEL_80x24, ScreenGeometry.forModel(2));
    assertEquals(ScreenGeometry.MODEL_80x32, ScreenGeometry.forModel(3));
    assertEquals(ScreenGeometry.MODEL_80x43, ScreenGeometry.forModel(4));
    assertEquals(ScreenGeometry.MODEL_132x27, ScreenGeometry.forModel(5));
    assertNull(ScreenGeometry.forModel(1)); // un modello 1 (40x12) non c'e'
    assertNull(ScreenGeometry.forModel(6));
  }

  @Test public void aCustomGeometryMustStayInsideTheSupportedRange() {
    assertEquals(9, ScreenGeometry.of(40, 12).dataLines());  // 12-1-2
    assertEquals(32, ScreenGeometry.of(40, 12).dataCols());  // 40-8
    assertEquals(61, ScreenGeometry.of(255, 64).dataLines()); // 64-1-2
    assertEquals(247, ScreenGeometry.of(255, 64).dataCols()); // 255-8
    assertNull(ScreenGeometry.of(39, 24));
    assertNull(ScreenGeometry.of(256, 24));
    assertNull(ScreenGeometry.of(80, 11));
    assertNull(ScreenGeometry.of(80, 65));
    assertEquals("100x40", ScreenGeometry.of(100, 40).label());
    assertEquals(0, ScreenGeometry.of(100, 40).modelNumber()); // CxR: nessun modello
  }

  @Test public void aPresetSizeIsTheSameInstanceWhateverThePath() {
    // cosi' il menu Screen puo' selezionare la radio con un semplice equals
    assertSame(ScreenGeometry.MODEL_80x24, ScreenGeometry.of(80, 24));
    assertSame(ScreenGeometry.MODEL_132x27, ScreenGeometry.of(132, 27));
    assertSame(ScreenGeometry.MODEL_80x32, ScreenGeometry.parse("3"));
    assertSame(ScreenGeometry.MODEL_80x24, ScreenGeometry.parse("80x24"));
    assertEquals(ScreenGeometry.MODEL_80x43, ScreenGeometry.of(80, 43));
    assertEquals(ScreenGeometry.of(80, 43), ScreenGeometry.parse("80X43"));
  }

  @Test public void parseAcceptsModelNumbersAndSizesOnly() {
    assertEquals("100x40", ScreenGeometry.parse("100x40").label());
    assertEquals("100x40", ScreenGeometry.parse("100X40").label());
    assertEquals("100x40", ScreenGeometry.parse(" 100 x 40 ").label());
    assertEquals("132x27", ScreenGeometry.parse("5").label());
    assertNull(ScreenGeometry.parse(null));
    assertNull(ScreenGeometry.parse(""));
    assertNull(ScreenGeometry.parse("1"));
    assertNull(ScreenGeometry.parse("6"));
    assertNull(ScreenGeometry.parse("39x24"));
    assertNull(ScreenGeometry.parse("256x24"));
    assertNull(ScreenGeometry.parse("80x11"));
    assertNull(ScreenGeometry.parse("80x65"));
    assertNull(ScreenGeometry.parse("80x"));
    assertNull(ScreenGeometry.parse("x24"));
    assertNull(ScreenGeometry.parse("abc"));
    assertNull(ScreenGeometry.parse("80x24x1"));
  }

  @Test public void aCustomGeometrySurvivesThePrefs() {
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test2");
    try {
      ScreenGeometry custom = ScreenGeometry.of(100, 40);
      custom.save(tmp);
      assertEquals(custom, ScreenGeometry.load(tmp));
      assertEquals("100x40", ScreenGeometry.load(tmp).label());
      assertEquals(custom, ScreenGeometry.fromLabel("100x40"));
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }
}
