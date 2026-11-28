package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Top/Bottom of Data marker prefix: red by default, white when edited. */
public class MarkerPrefixTest {
  private EditPanel panel() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("hello"));
    b.getLines().add(new Line("world"));
    return new EditPanel(b);
  }

  @Test public void prefixColor() {
    assertEquals(ColorTheme3270.KEYWORD_RED, EditPanel.markerPrefixColor(false));
    assertEquals(ColorTheme3270.HEADER_WHITE, EditPanel.markerPrefixColor(true));
  }

  @Test public void markEditState() {
    EditPanel p = panel();
    try {
      assertEquals("", p.getTopMarkEdit());
      assertEquals("", p.getBotMarkEdit());
      p.setTopMarkEdit("I3");
      assertEquals("I3", p.getTopMarkEdit());
      p.setBotMarkEdit(null);
      assertEquals("", p.getBotMarkEdit());
      p.setTopMarkEdit("");
      assertEquals("", p.getTopMarkEdit());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void everySpecialRowSnapsTheCaretOffTheTapp() {
    EditPanel p = panel();
    try {
      int first = ScreenGrid.PREFIX_X0; // col 2: the first prefix cell
      p.setOnTopMarker(true, 0);
      assertEquals(first, p.getMarkerCol());
      p.setOnBottomMarker(true, 0);
      assertEquals(first, p.getMarkerCol());
      p.setOnRuler(true, 1, 0);
      assertEquals(first, p.getMarkerCol());
      p.setOnBnds(true, 1, 0);
      assertEquals(first, p.getMarkerCol());
      p.setOnTabs(true, 1, 0);
      assertEquals(first, p.getMarkerCol());
      p.setOnMask(true, 1, 0);
      assertEquals(first, p.getMarkerCol());
      p.setOnPlace(true, 2, 0);
      assertEquals(first, p.getMarkerCol());
      p.setBelowBottom(1, 0);
      assertEquals(first, p.getMarkerCol());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void belowBottomState() {
    EditPanel p = panel();
    try {
      assertEquals(0, p.getBelowBottom());
      p.setBelowBottom(2, 10);
      assertEquals(2, p.getBelowBottom());
      p.setOnBottomMarker(true, 7); // markers win over below
      assertEquals(0, p.getBelowBottom());
      p.setBelowBottom(1, 3);
      assertEquals(1, p.getBelowBottom());
      p.setInPrefix(true); // leaving for a prefix clears below
      assertEquals(0, p.getBelowBottom());
      p.setBelowBottom(1, 3);
      p.clearMarkers();
      assertEquals(0, p.getBelowBottom());
      p.setBelowBottom(0, 5); // non-positive clears
      assertEquals(0, p.getBelowBottom());
    } finally {
      p.stopBlink();
    }
  }

  @Test public void prefixShowCells() {
    EditPanel p = panel();
    try {
      assertEquals("000001", p.prefixShow(0)); // line number, 1-based
      assertEquals("000002", p.prefixShow(1));
      p.getPrefixEdits().put(1, "i3");
      assertEquals("    I3", p.prefixShow(1)); // pending edit wins, uppercased
      p.getPrefixEdits().clear();
      p.getBuffer().line(1).setLabel("here");
      assertEquals(" .HERE", p.prefixShow(1)); // bookmark instead of the number
      p.getPrefixEdits().put(1, "c");
      assertEquals("     C", p.prefixShow(1)); // edit hides the label until Enter
    } finally {
      p.stopBlink();
    }
  }

  @Test public void markerPrefixKeepsTheTypedLayout() {
    EditPanel p = panel();
    try {
      assertEquals("******", p.markerPrefixShow(""));
      p.setTopMarkEdit("I3");
      p.setMarkerTyping(true);
      p.setOnTopMarker(true, 2); // caret right after the typed text
      assertEquals("I3    ", p.markerPrefixShow("I3"));
      p.setOnTopMarker(true, 0); // arrows move the cursor: the command stays put
      assertEquals("I3    ", p.markerPrefixShow("I3"));
      p.setBotMarkEdit("D");
      p.setOnBottomMarker(true, 0);
      assertEquals("D     ", p.markerPrefixShow("D"));
      // Enter / a PF key closes the typing phase: both right-align
      p.setMarkerTyping(false);
      assertEquals("    I3", p.markerPrefixShow("I3"));
      assertEquals("     D", p.markerPrefixShow("D"));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void emptyBufferPaintsOnlyTheMarkers() {
    EditPanel p = new EditPanel(new Buffer()); // no data rows at all
    try {
      java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(
          400, 300, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = img.createGraphics();
      p.setSize(400, 300);
      p.paint(g); // Top and Bottom markers, no data row: must not throw
      g.dispose();
      assertEquals(0, p.getBuffer().size());
    } finally {
      p.stopBlink();
    }
  }
}
