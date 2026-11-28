package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;

public class FontSpecTest {
  @Test public void scaling() {
    FontSpec f = new FontSpec("DejaVu Sans Mono", 18);
    assertEquals(18, f.gridSize());
    assertEquals(15, f.headerSize());
    assertEquals(15, f.commandSize());
    assertEquals(14, f.statusSize());
    assertEquals(15, f.treeSize());
  }
  @Test public void sizeClamp() {
    // the nearest size wins; on a tie the smaller one (13 is between 12 and 14)
    assertEquals(12, new FontSpec("X", 13).gridSize());
    assertEquals(26, new FontSpec("X", 99).gridSize());
    assertEquals(16, new FontSpec("X", 17).gridSize());
  }
  @Test public void theSizesRunFrom12To26() {
    assertArrayEquals(new int[] {12, 14, 16, 18, 20, 22, 24, 26}, FontSpec.SIZES);
    assertEquals(12, FontSpec.SIZES[0]);
    assertEquals(26, FontSpec.SIZES[FontSpec.SIZES.length - 1]);
    // the scaling of the chrome fonts keeps its floor at the smallest size
    FontSpec small = new FontSpec("X", 12);
    assertEquals(10, small.headerSize());
    assertEquals(10, small.commandSize());
    assertEquals(9, small.statusSize());
    assertEquals(10, small.treeSize(), "the tree font has a 10 px floor");
    FontSpec big = new FontSpec("X", 26);
    assertEquals(23, big.headerSize());
    assertEquals(23, big.commandSize());
    assertEquals(22, big.statusSize());
    assertEquals(23, big.treeSize());
  }
  @Test public void prefsRoundTrip() {
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test-font");
    try {
      new FontSpec("DejaVu Sans Mono", 20).save(tmp);
      assertEquals(new FontSpec("DejaVu Sans Mono", 20), FontSpec.load(tmp));
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }
  @Test public void resolveUsable() {
    assertNotNull(Fonts.grid(new FontSpec("DejaVu Sans Mono", 18)));
    assertFalse(Fonts.availableMonos().isEmpty());
  }
}
