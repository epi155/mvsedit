package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Excluded-lines placeholder field: red "- - - " while empty, pending edits
 *  left-aligned while the typing phase is open and right-aligned only when
 *  Enter or a PF key closes it. */
public class GapFieldTest {
  private EditPanel panel() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("one"));
    b.getLines().add(new Line("two"));
    b.getLines().add(new Line("three"));
    return new EditPanel(b);
  }

  @Test public void emptyFieldKeepsTheDashPrefix() {
    EditPanel p = panel();
    try {
      assertEquals("- - - ", p.placeShow(0));
      p.getPlaceEdits().put(0, "  "); // blanks are no command at all
      assertEquals("- - - ", p.placeShow(0));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void editsRightAlignExceptWhileTyping() {
    EditPanel p = panel();
    try {
      p.getPlaceEdits().put(0, "D");
      assertEquals("     D", p.placeShow(0)); // never typed under this cursor
      p.setOnPlace(true, 0, 0);
      p.setPlaceTyping(true);
      assertEquals("D     ", p.placeShow(0)); // still where it was typed
      // moving the cursor (arrows/Tab/click) does NOT right-align the command
      p.setOnPlace(true, 0, 3);
      assertEquals("D     ", p.placeShow(0));
      // typing again, then Enter (foldGaps) right-aligns the pending mark too
      p.setPlaceTyping(true);
      assertEquals("D     ", p.placeShow(0));
      p.setPlaceTyping(false);
      assertEquals("     D", p.placeShow(0));
      // a longer mark: right-aligned inside the 6 cells, uppercased
      p.getPlaceEdits().put(5, "c3");
      assertEquals("    C3", p.placeShow(5)); // the run under the cursor never leaks
    } finally {
      p.stopBlink();
    }
  }

  @Test public void thePlaceCursorExcludesEveryOtherSpecialRow() {
    EditPanel p = panel();
    try {
      p.setOnTopMarker(true, 0);
      p.setOnPlace(true, 2, 1);
      assertTrue(p.isOnPlace());
      assertFalse(p.isOnTopMarker());
      p.setOnRuler(true, 1, 0);
      assertFalse(p.isOnPlace());
      assertTrue(p.isOnRuler());
      p.setOnPlace(true, 2, 0);
      p.setOnBottomMarker(true, 0);
      assertFalse(p.isOnPlace());
      p.setOnPlace(true, 2, 0);
      p.setBelowBottom(1, 0);
      assertFalse(p.isOnPlace());
      p.setOnPlace(true, 2, 0);
      p.setInPrefix(true); // entering a data prefix field
      assertFalse(p.isOnPlace());
      p.setOnPlace(true, 2, 0);
      p.clearMarkers(); // RESET / vanished run
      assertFalse(p.isOnPlace());
      assertEquals(-1, p.getPlaceRow());
      // and the other special rows clear it too
      p.setOnPlace(true, 2, 0);
      p.setOnTopMarker(true, 0);
      assertFalse(p.isOnPlace());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void cursorPlacementKeepsTheTypingPhase() {
    EditPanel p = panel();
    try {
      p.setOnPlace(true, 2, 0);
      p.setPlaceTyping(true);
      assertTrue(p.isPlaceTyping());
      p.setOnPlace(true, 2, 4); // arrows inside the field keep the typing phase
      assertTrue(p.isPlaceTyping());
      p.setPlaceTyping(true);
      p.clearMarkers();
      assertFalse(p.isPlaceTyping());
      p.setOnPlace(true, 2, 0);
      p.setPlaceTyping(true);
      p.setPlaceTyping(false); // Enter folds the mark
      assertFalse(p.isPlaceTyping());
    } finally {
      p.stopBlink();
    }
  }
}
