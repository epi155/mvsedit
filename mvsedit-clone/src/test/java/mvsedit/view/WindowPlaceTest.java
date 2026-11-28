package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.awt.*;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class WindowPlaceTest {
  private final String[] ids = {"scr0", "scr1"};
  private final Rectangle[] bounds = {
      new Rectangle(0, 0, 1920, 1080),
      new Rectangle(1920, 0, 1920, 1080),
  };

  @Test public void savedScreenMatch() {
    Point p = WindowPlace.placeFor(ids, bounds, new WindowPlace.Saved(2000, 100, "scr1"), 800, 600);
    assertEquals(new Point(2000, 100), p);
  }

  @Test public void savedSpotClampedInsideScreen() {
    Point p = WindowPlace.placeFor(ids, bounds, new WindowPlace.Saved(5000, 5000, "scr1"), 800, 600);
    assertEquals(new Point(1920 + 1920 - 800, 1080 - 600), p);
    Point q = WindowPlace.placeFor(ids, bounds, new WindowPlace.Saved(-9999, -9999, "scr0"), 800, 600);
    assertEquals(new Point(0, 0), q);
  }

  @Test public void missingScreenFallsBackToPointThenCenter() {
    // unplugged monitor but the point still lands on a live screen
    Point p = WindowPlace.placeFor(ids, bounds, new WindowPlace.Saved(100, 100, "gone"), 800, 600);
    assertEquals(new Point(100, 100), p);
    // point on no screen at all -> centered on the first one
    Point c = WindowPlace.placeFor(ids, bounds, new WindowPlace.Saved(-5000, -5000, "gone"), 800, 600);
    assertEquals(new Point((1920 - 800) / 2, (1080 - 600) / 2), c);
  }

  @Test public void centerIn() {
    assertEquals(new Point(560, 240),
        WindowPlace.centerIn(new Rectangle(0, 0, 1920, 1080), 800, 600));
    assertEquals(new Point(1920, 0),
        WindowPlace.centerIn(new Rectangle(1920, 0, 1920, 1080), 4000, 2000));
  }

  @Test public void prefsRoundTrip() {
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test-win");
    try {
      WindowPlace.saveWin(tmp, 2010, 120, "scr1");
      WindowPlace.Saved s = WindowPlace.loadWin(tmp);
      assertEquals(2010, s.x);
      assertEquals(120, s.y);
      assertEquals("scr1", s.screenId);
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }

  @Test public void popupUsesTheSavedScreen() {
    // popup senza owner (apertura da riga di comando): centro sullo schermo salvato
    Rectangle s = WindowPlace.screenFor(ids, bounds,
        new WindowPlace.Saved(2100, 100, "scr1"));
    assertEquals(bounds[1], s);
    assertEquals(new Point(1920 + (1920 - 400) / 2, (1080 - 200) / 2),
        WindowPlace.centerIn(s, 400, 200));

    // schermo salvato sparito ma il punto e' ancora su uno vivo: quello
    assertEquals(bounds[1], WindowPlace.screenFor(ids, bounds,
        new WindowPlace.Saved(2100, 100, "gone")));

    // nessuna posizione salvata (prima apertura): schermo primario, come prima
    assertEquals(bounds[0], WindowPlace.screenFor(ids, bounds,
        new WindowPlace.Saved(Integer.MIN_VALUE, Integer.MIN_VALUE, "")));

    // configurazione assente: mai null
    assertNotNull(WindowPlace.screenFor(null, null, null));
    assertNotNull(WindowPlace.screenFor(new String[0], new Rectangle[0], null));
  }

  @Test public void emptySetupNeverNull() {
    assertNotNull(WindowPlace.placeFor(null, null, new WindowPlace.Saved(0, 0, ""), 10, 10));
    assertNotNull(WindowPlace.centerIn(null, 10, 10));
  }
}
