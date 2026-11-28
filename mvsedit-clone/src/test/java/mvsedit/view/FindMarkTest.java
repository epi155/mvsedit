package mvsedit.view;

import mvsedit.edit.RectMark;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** FIND match mark: white/black overdraw, independent from the custom (blue) selection. */
public class FindMarkTest {
  private EditPanel panel() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("hello world"));
    return new EditPanel(b);
  }

  @Test public void setAndClear() {
    EditPanel p = panel();
    try {
      assertNull(p.getFindMark());
      RectMark m = RectMark.of(0, 0, 0, 4);
      p.setFindMark(m);
      assertEquals(m, p.getFindMark());
      p.clearFindMark();
      assertNull(p.getFindMark());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void sharesSelectionLifetime() {
    EditPanel p = panel();
    try {
      RectMark m = RectMark.of(0, 0, 0, 4);
      p.setSelection(m);
      p.setFindMark(m);
      p.clearSelection(); // arrows/typing clear both at once, no stale white block
      assertNull(p.getSelection());
      assertNull(p.getFindMark());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void selectionWithoutFindUnaffected() {
    EditPanel p = panel();
    try {
      p.setSelection(RectMark.of(0, 0, 0, 2));
      p.clearFindMark(); // nothing set: no-op, selection kept
      assertNotNull(p.getSelection());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void findMarkDoesNotCreateSelection() {
    EditPanel p = panel();
    try {
      // a FIND sets only the find mark: it must not populate the custom selection
      p.setFindMark(RectMark.of(0, 0, 0, 4));
      assertNotNull(p.getFindMark());
      assertNull(p.getSelection());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void findLeavesCustomSelectionAlone() {
    EditPanel p = panel();
    try {
      RectMark sel = RectMark.of(1, 0, 1, 3);
      p.setSelection(sel);
      p.setFindMark(RectMark.of(0, 0, 0, 4));
      assertEquals(sel, p.getSelection()); // FIND must not clobber the custom selection
    } finally {
      p.stopBlink();
    }
  }

  @Test public void pendingChangeMarkIsRedAndSharesTheLifetime() {
    EditPanel p = panel();
    try {
      assertFalse(p.isFindMarkChange());              // no mark: plain state
      RectMark m = RectMark.of(0, 0, 0, 4);
      p.setFindMark(m, true);                         // pending CHANGE target
      assertSame(m, p.getFindMark());                 // RectMark is compared by identity
      assertTrue(p.isFindMarkChange());
      p.clearFindMark();
      assertFalse(p.isFindMarkChange());              // flag dropped with the mark
      p.setFindMark(RectMark.of(0, 0, 0, 4));
      assertFalse(p.isFindMarkChange());              // 1-arg setter stays FIND-white
      p.setFindMark(RectMark.of(0, 0, 0, 4), true);
      p.clearSelection();                             // arrows drop the pending mark too
      assertNull(p.getFindMark());
      assertFalse(p.isFindMarkChange());
    } finally {
      p.stopBlink();
    }
  }
}
