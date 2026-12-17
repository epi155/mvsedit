package mvsedit.view;

import mvsedit.io.view.ViewSession;
import mvsedit.model.Buffer;
import mvsedit.model.HexEdit;
import mvsedit.model.HexMode;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * HEX RW in the panel: the nibble rows are cursor stops and fields only in a
 * read-write session (they stay protected in HEX RO, in HEX DATA and in VIEW).
 */
public class HexRwPanelTest {
  private static EditPanel panel(Buffer b) {
    EditPanel p = new EditPanel(b);
    p.setSize(1200, 600);
    p.doLayout();
    return p;
  }

  private static Buffer hexBuffer(HexEdit edit, HexMode mode) {
    Buffer b = new Buffer();
    b.getLines().add(new Line("ABCDEF"));
    b.getLines().add(new Line("123456"));
    b.getProfile().hexMode = mode;
    b.getProfile().hexEdit = edit;
    return b;
  }

  /** Screen rows: 0 top marker, 1 line 0, 2 high nibbles, 3 low nibbles, 4 line 1. */
  private static void click(EditPanel p, int screenCol, int screenRow) {
    int cw = Math.max(1, p.cellWidth());
    int ch = Math.max(1, p.cellHeight());
    int x = screenCol * cw + cw / 2;
    int y = screenRow * ch + ch / 2;
    long now = System.currentTimeMillis();
    p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_PRESSED, now, 0, x, y, 1, false,
        MouseEvent.BUTTON1));
    p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_RELEASED, now, 0, x, y, 1, false,
        MouseEvent.BUTTON1));
  }

  @Test public void aClickOnANibbleRowPlacesTheCursorInReadWrite() {
    EditPanel p = panel(hexBuffer(HexEdit.RW, HexMode.VERT));
    click(p, ScreenGrid.screenCol(3), 2); // the high-nibble row of line 0
    assertTrue(p.isOnHex());
    assertEquals(1, p.getHexPart());
    assertEquals(0, p.getGridRow());
    assertEquals(3, p.getGridCol());
    assertFalse(p.isCursorOnData(), "a nibble cell is not a data cell");
    click(p, ScreenGrid.screenCol(3), 3); // the low-nibble row
    assertTrue(p.isOnHex());
    assertEquals(2, p.getHexPart());
    assertEquals(0, p.getGridRow());
    assertEquals(3, p.getGridCol());
  }

  @Test public void aClickOnANibbleRowDoesNothingInReadOnly() {
    EditPanel p = panel(hexBuffer(HexEdit.RO, HexMode.VERT));
    click(p, ScreenGrid.screenCol(3), 2);
    assertFalse(p.isOnHex());
  }

  @Test public void hexDataRowsAreNeverEditable() {
    EditPanel p = panel(hexBuffer(HexEdit.RW, HexMode.DATA));
    click(p, ScreenGrid.screenCol(3), 2); // one of the two DATA rows of line 0
    assertFalse(p.isOnHex());
    assertFalse(p.isHexEditable(0));
  }

  @Test public void thePrefixCellsOfANibbleRowAreNotAddressable() {
    EditPanel p = panel(hexBuffer(HexEdit.RW, HexMode.VERT));
    click(p, 2, 2); // the line-command field of a nibble row
    assertFalse(p.isOnHex());
  }

  @Test public void onlyReadWriteVertRecordsAreEditable() {
    assertTrue(panel(hexBuffer(HexEdit.RW, HexMode.VERT)).isHexEditable(0));
    assertFalse(panel(hexBuffer(HexEdit.RO, HexMode.VERT)).isHexEditable(0));
    assertFalse(panel(hexBuffer(HexEdit.RW, HexMode.DATA)).isHexEditable(0));
    // HEX OFF: only the HX/HXX records are in hex, and they follow the global state
    Buffer hx = hexBuffer(HexEdit.RW, HexMode.OFF);
    hx.line(0).setHex(true);
    EditPanel p = panel(hx);
    assertTrue(p.isHexEditable(0));
    assertFalse(p.isHexEditable(1));
  }

  @Test public void viewKeepsTheNibbleRowsProtected(@TempDir Path dir) throws Exception {
    Path file = dir.resolve("view.txt");
    Files.writeString(file, "AB\nCD\n", StandardCharsets.UTF_8);
    Buffer b = Buffer.view(ViewSession.startSync(file, StandardCharsets.UTF_8), "view.txt");
    b.getProfile().hexMode = HexMode.VERT;
    b.getProfile().hexEdit = HexEdit.RW;
    EditPanel p = panel(b);
    assertFalse(p.isHexEditable(0), "VIEW protects the data");
  }

  @Test public void lockedEditKeepsTheNibbleRowsProtected() {
    Buffer b = hexBuffer(HexEdit.RW, HexMode.VERT);
    b.setLocked(true);
    EditPanel p = panel(b);
    assertFalse(p.isHexEditable(0), "LOCK protegge i dati come VIEW");
    click(p, ScreenGrid.screenCol(3), 2); // the high-nibble row of line 0
    assertFalse(p.isOnHex());
  }

  @Test public void leavingTheNibbleRowClearsTheState() {
    EditPanel p = panel(hexBuffer(HexEdit.RW, HexMode.VERT));
    p.setOnHex(true, 2);
    assertTrue(p.isOnHex());
    assertFalse(p.isCursorOnData());
    p.clearMarkers();
    assertFalse(p.isOnHex());
    assertTrue(p.isCursorOnData());
    p.setOnHex(true, 1);
    p.setInPrefix(true); // going to the line-command field ends it
    assertFalse(p.isOnHex());
    // any other cursor placement wins over the nibble row
    p.setOnHex(true, 1);
    p.setOnRuler(true, 0, ScreenGrid.screenCol(0));
    assertFalse(p.isOnHex());
    p.setOnHex(true, 1);
    p.setOnTopMarker(true, 8);
    assertFalse(p.isOnHex());
  }
}
