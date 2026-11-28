package mvsedit.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class CommandHistoryTest {
  @Test public void emptyHistory() {
    CommandHistory h = new CommandHistory();
    assertTrue(h.isEmpty());
    assertFalse(h.atOldest());
    assertNull(h.current());
    assertNull(h.previous());
    assertNull(h.back(3));
  }

  @Test public void previousWalksBackAndStopsAtOldest() {
    CommandHistory h = new CommandHistory();
    h.add("A"); h.add("B"); h.add("C");
    assertNull(h.current());            // parked past the end until first retrieve
    assertEquals("C", h.previous());
    assertEquals("B", h.previous());
    assertEquals("A", h.previous());
    assertTrue(h.atOldest());
    assertEquals("A", h.previous());     // insists: stays on the oldest
    assertTrue(h.atOldest());
  }

  @Test public void backClampsAtOldest() {
    CommandHistory h = new CommandHistory();
    h.add("A"); h.add("B"); h.add("C");
    assertEquals("B", h.back(2));    // parked past the end: 1 back = "C", 2 back = "B"
    assertEquals("A", h.back(99));   // clamped at the oldest
  }

  @Test public void addResetsCursorToNewest() {
    CommandHistory h = new CommandHistory();
    h.add("A"); h.add("B");
    h.previous(); h.previous();          // now at "A"
    assertTrue(h.atOldest());
    h.add("C");                          // executing resets the pointer
    assertEquals("C", h.previous());
  }

  @Test public void blankCommandsIgnored() {
    CommandHistory h = new CommandHistory();
    h.add(""); h.add("   "); h.add(null);
    assertTrue(h.isEmpty());
  }

  @Test public void commandsAreTrimmed() {
    CommandHistory h = new CommandHistory();
    h.add("  FIND X  ");
    assertEquals("FIND X", h.previous());
  }

  @Test public void keepsOnlyTheNewestWithinLimit() {
    CommandHistory h = new CommandHistory(2);
    h.add("A"); h.add("B"); h.add("C");
    assertEquals(2, h.size());
    assertEquals("C", h.previous());
    assertEquals("B", h.previous());
    assertTrue(h.atOldest());
  }
}
