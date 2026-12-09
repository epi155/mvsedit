package mvsedit.view;

import mvsedit.edit.FlowMark;
import mvsedit.edit.RectMark;
import mvsedit.edit.Selection;
import org.junit.jupiter.api.Test;

import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;

public class SelectionModeTest {
  @Test public void labelsAndDefaults() {
    assertEquals(SelectionMode.BLOCK, SelectionMode.fromLabel("Block"));
    assertEquals(SelectionMode.TEXT, SelectionMode.fromLabel("text"));
    assertEquals(SelectionMode.BLOCK, SelectionMode.fromLabel("bogus"));
    assertEquals(SelectionMode.BLOCK, SelectionMode.fromLabel(null));
    assertEquals("Block", SelectionMode.BLOCK.label());
    assertEquals("Text", SelectionMode.TEXT.label());
  }

  @Test public void theFactoryCreatesTheRightKind() {
    Selection b = SelectionMode.BLOCK.start(2, 3);
    Selection t = SelectionMode.TEXT.start(2, 3);
    assertTrue(b instanceof RectMark);
    assertTrue(t instanceof FlowMark);
    assertTrue(SelectionMode.BLOCK.row(1, 0, 4) instanceof RectMark);
    assertTrue(SelectionMode.TEXT.row(1, 0, 4) instanceof FlowMark);
    assertFalse(SelectionMode.BLOCK.isText());
    assertTrue(SelectionMode.TEXT.isText());
  }

  @Test public void convertKeepsTheEndpointsAndTheAnchor() {
    Selection block = RectMark.cells(2, 3, 0, 1); // backwards, anchor at the bottom
    Selection text = SelectionMode.TEXT.convert(block);
    assertTrue(text instanceof FlowMark);
    assertArrayEquals(new int[] {0, 1, 2, 3}, text.bounds());
    assertTrue(text.caretAt(0, 1));
    // the anchor is still (2,3): extending to (0,0) spans the whole range
    assertArrayEquals(new int[] {0, 0, 2, 3}, text.withCaret(0, 0).bounds());

    Selection back = SelectionMode.BLOCK.convert(text);
    assertTrue(back instanceof RectMark);
    assertArrayEquals(new int[] {0, 1, 2, 3}, back.bounds());
    assertTrue(back.caretAt(0, 1));
    assertArrayEquals(new int[] {0, 0, 2, 3}, back.withCaret(0, 0).bounds());
  }

  @Test public void convertPreservesTheWholeFileTrim() {
    Selection block = RectMark.all(3, 7, true);
    FlowMark text = (FlowMark) SelectionMode.TEXT.convert(block);
    assertTrue(text.trimsTrailing());
    RectMark back = (RectMark) SelectionMode.BLOCK.convert(text);
    assertTrue(back.trimsTrailing());
  }

  @Test public void convertOfTheSameKindAndOfNullIsANoOp() {
    Selection text = FlowMark.of(0, 1, 2, 3);
    assertSame(text, SelectionMode.TEXT.convert(text));
    Selection block = RectMark.of(0, 1, 2, 3);
    assertSame(block, SelectionMode.BLOCK.convert(block));
    assertNull(SelectionMode.BLOCK.convert(null));
    assertNull(SelectionMode.TEXT.convert(null));
  }

  @Test public void switchingTheModeConvertsTheActiveSelection() {
    mvsedit.model.Buffer b = new mvsedit.model.Buffer();
    b.getLines().add(new mvsedit.model.Line("abcdef"));
    EditPanel p = new EditPanel(b);
    try {
      p.setSelection(RectMark.of(0, 1, 0, 4));
      p.setSelectionMode(SelectionMode.TEXT);
      assertTrue(p.getSelection() instanceof FlowMark, "Block -> Text converts the active selection");
      assertTrue(p.getSelection().caretAt(0, 4));
      p.setSelectionMode(SelectionMode.BLOCK);
      assertTrue(p.getSelection() instanceof RectMark, "Text -> Block converts it back");
      Selection same = p.getSelection();
      p.setSelectionMode(SelectionMode.BLOCK); // same mode: no conversion, no repaint
      assertSame(same, p.getSelection());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void roundTrip() {
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test-selection");
    try {
      assertEquals(SelectionMode.BLOCK, SelectionMode.load(tmp)); // default
      SelectionMode.save(tmp, SelectionMode.TEXT);
      assertEquals(SelectionMode.TEXT, SelectionMode.load(tmp));
      SelectionMode.save(tmp, null);
      assertEquals(SelectionMode.BLOCK, SelectionMode.load(tmp));
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }
}
