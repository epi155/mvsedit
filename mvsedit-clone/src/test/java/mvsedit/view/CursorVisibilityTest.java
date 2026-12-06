package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CursorVisibilityTest {
  @Test public void focusedComponentAlwaysShowsItsCursor() {
    assertTrue(CursorVisibility.show(true, true, false));
    assertTrue(CursorVisibility.show(true, false, false));
    assertTrue(CursorVisibility.show(true, true, true));
  }

  @Test public void focusMovedInsideTheWindowHidesTheOldCursor() {
    assertFalse(CursorVisibility.show(false, true, true));
    assertFalse(CursorVisibility.show(false, true, false));
  }

  @Test public void inactiveWindowFreezesTheLastFocusedCursor() {
    assertTrue(CursorVisibility.show(false, false, true));
  }

  @Test public void inactiveWindowDoesNotShowAnUnfocusedCursor() {
    assertFalse(CursorVisibility.show(false, false, false));
  }
}
