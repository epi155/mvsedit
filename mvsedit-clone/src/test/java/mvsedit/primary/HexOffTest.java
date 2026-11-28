package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.HexEdit;
import mvsedit.model.HexMode;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The HEX primary command (ISPF): HEX ON (VERT), HEX DATA, HEX OFF and the
 * HEX RW / HEX RO edit mode. HEX OFF cancels the records left in hexadecimal
 * format by HX/HXX; the edit mode is session state and survives it.
 */
public class HexOffTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void hexOffClearsTheHxRows() {
    Buffer b = buf("A", "B", "C");
    b.line(0).setHex(true);
    b.line(2).setHex(true);
    new PrimaryEngine().exec(b, "HEX OFF", 20, 72);
    for (int i = 0; i < b.size(); i++) assertFalse(b.line(i).isHex(), "line " + i);
    assertEquals(HexMode.OFF, b.getProfile().hexMode);
  }

  @Test public void hexOnKeepsTheHxRows() {
    Buffer b = buf("A", "B");
    b.line(1).setHex(true);
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "HEX ON", 20, 72);
    assertTrue(o.ok);
    assertEquals(HexMode.VERT, b.getProfile().hexMode);
    assertTrue(b.line(1).isHex());
  }

  @Test public void hexStillToggles() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("HEX ON", e.exec(b, "HEX", 20, 72).message);
    assertEquals("HEX OFF", e.exec(b, "HEX", 20, 72).message);
  }

  @Test public void hexVertIsTheSameAsOn() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "HEX VERT", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals(HexMode.VERT, b.getProfile().hexMode);
    assertEquals("HEX ON", o.message);
  }

  @Test public void hexDataSwitchesToTheDataFormat() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "HEX DATA", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals(HexMode.DATA, b.getProfile().hexMode);
    assertEquals("HEX DATA", o.message);
  }

  @Test public void hexDataOffGoesBackToOff() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "HEX DATA", 20, 72);
    assertEquals("HEX OFF", e.exec(b, "HEX OFF", 20, 72).message);
    assertEquals(HexMode.OFF, b.getProfile().hexMode);
  }

  @Test public void anUnknownOperandIsRefusedInRed() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "HEX BLAH", 20, 72);
    assertFalse(o.ok);
    assertTrue(o.message.contains("ON|VERT|DATA|OFF"), o.message);
    assertEquals(HexMode.OFF, b.getProfile().hexMode);
  }

  @Test public void theHexModeIsDisplayOnly() {
    Buffer b = buf("A", "B");
    new PrimaryEngine().exec(b, "HEX ON", 20, 72);
    assertFalse(b.isDirty(), "the hex display is not a file change");
    assertFalse(b.undo(), "no undo step for a display mode");
  }

  // ---- HEX RW / HEX RO: the nibble rows become editable fields ----

  @Test public void hexRwAndRoAreSessionState() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("HEX RW", e.exec(b, "HEX RW", 20, 72).message);
    assertEquals(HexEdit.RW, b.getProfile().hexEdit);
    assertEquals("HEX RO", e.exec(b, "HEX RO", 20, 72).message);
    assertEquals(HexEdit.RO, b.getProfile().hexEdit);
    assertFalse(b.isDirty(), "the edit mode is not a file change");
    assertFalse(b.undo(), "no undo step for the edit mode");
  }

  @Test public void theDefaultIsReadOnly() {
    assertEquals(HexEdit.RO, buf("A").getProfile().hexEdit);
  }

  @Test public void hexRwIsRefusedWhileHexDataIsOn() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "HEX DATA", 20, 72);
    PrimaryEngine.Outcome o = e.exec(b, "HEX RW", 20, 72);
    assertFalse(o.ok);
    assertEquals("Error: HEX DATA is incompatible with HEX RW", o.message);
    assertEquals(HexEdit.RO, b.getProfile().hexEdit);
  }

  @Test public void hexDataIsRefusedWhileReadWrite() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "HEX ON", 20, 72);
    e.exec(b, "HEX RW", 20, 72);
    PrimaryEngine.Outcome o = e.exec(b, "HEX DATA", 20, 72);
    assertFalse(o.ok);
    assertEquals("Error: HEX RW is incompatible with HEX DATA", o.message);
    assertEquals(HexMode.VERT, b.getProfile().hexMode);
  }

  @Test public void hexRwNeedsASingleByteCharset() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    e.setCharset(StandardCharsets.UTF_8);
    PrimaryEngine.Outcome o = e.exec(b, "HEX RW", 20, 72);
    assertFalse(o.ok);
    assertEquals("Error: HEX RW is incompatible with multibyte charset", o.message);
    assertEquals(HexEdit.RO, b.getProfile().hexEdit);
    // ISO-8859-1 and the EBCDIC charsets are single-byte: RW is accepted
    e.setCharset(StandardCharsets.ISO_8859_1);
    assertTrue(e.exec(b, "HEX RW", 20, 72).ok);
    e.setCharset(Charset.forName("IBM037"));
    assertTrue(e.exec(b, "HEX RW", 20, 72).ok);
  }

  @Test public void hexOffKeepsTheEditMode() {
    // hiding the rows does not leave the session: HEX ON shows them editable again
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "HEX ON", 20, 72);
    e.exec(b, "HEX RW", 20, 72);
    e.exec(b, "HEX OFF", 20, 72);
    assertEquals(HexEdit.RW, b.getProfile().hexEdit);
    e.exec(b, "HEX ON", 20, 72);
    assertEquals(HexEdit.RW, b.getProfile().hexEdit);
  }
}
