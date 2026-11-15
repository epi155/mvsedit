package mvsedit.view;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class FontsTest {
  @Test public void pickIsUsable() {
    String name = Fonts.pickMono();
    assertNotNull(name);
    assertFalse(name.isEmpty());
    assertNotNull(Fonts.grid());
    assertNotNull(Fonts.header());
    assertNotNull(Fonts.command());
    assertNotNull(Fonts.status());
    assertEquals(18, Fonts.grid().getSize());
  }

  @Test public void advanceCheck() {
    assertTrue(Fonts.isMonospaced(new int[]{10, 10, 10}));
    assertFalse(Fonts.isMonospaced(new int[]{10, 11, 10}));
    assertFalse(Fonts.isMonospaced(new int[]{}));
    assertFalse(Fonts.isMonospaced(null));
    assertFalse(Fonts.isMonospaced(new int[]{0, 0}));
  }

  @Test public void allMonospacedCoversPreferences() {
    java.util.List<String> all = Fonts.allMonospaced();
    assertFalse(all.isEmpty());
    assertSame(all, Fonts.allMonospaced()); // cached
    for (String f : Fonts.availableMonos()) {
      if (Fonts.LOGICAL.contains(f)) continue;
      assertTrue(all.contains(f), f);
    }
    for (String f : all) {
      assertFalse(Fonts.LOGICAL.contains(f), f);
      assertTrue(new java.awt.Font(f, java.awt.Font.PLAIN, 12).canDisplay('M'), f);
    }
  }
}
