package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Le icone della barra tab vengono dalle risorse em-close/em-new. */
class TabIconsTest {
  @Test
  void tabBarUsesTheEmIcons() {
    assertEquals("/em-close.png", TabIcons.CLOSE);
    assertEquals("/em-new.png", TabIcons.NEW_TAB);
  }

  @Test
  void resourcesExistAndAreScaled() {
    assertNotNull(TabIcons.get(TabIcons.CLOSE, 16));
    assertNotNull(TabIcons.get(TabIcons.NEW_TAB, 16));
    assertNull(TabIcons.get("/does-not-exist.png", 16));
    // la cache restituisce la stessa istanza
    assertSame(TabIcons.get(TabIcons.CLOSE, 16), TabIcons.get(TabIcons.CLOSE, 16));
  }
}
