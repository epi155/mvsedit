package mvsedit.view;

import mvsedit.model.Buffer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Narrowing the screen from 132 to 80 columns must shrink the chrome rows too:
 * the title row is a full-width 3270 row, so a title left at 132 characters
 * kept the window at 132 columns (and showed a wrong "Columns" indicator).
 */
public class ChromeWidthTest {
  private Buffer buf(String name) {
    Buffer b = new Buffer();
    b.setDatasetName(name);
    b.getLines().add(new mvsedit.model.Line("colonna uno"));
    return b;
  }

  @Test public void titleFollowsTheGeometry() {
    Buffer b = buf("btpall1.cbl");
    String wide = ChromeWidth.title(b, ScreenGeometry.MODEL_132x27, 124);
    String narrow = ChromeWidth.title(b, ScreenGeometry.MODEL_80x24, 72);
    assertEquals(132, wide.length());
    assertEquals(80, narrow.length());
    // the Columns indicator points at the visible end of the record
    assertTrue(wide.contains("Columns 00001 00080"), wide);
    assertTrue(narrow.contains("Columns 00001 00072"), narrow);
  }

  @Test public void titleIsRebuiltForEveryGeometry() {
    Buffer b = buf("prog.cbl");
    for (ScreenGeometry g : ScreenGeometry.presets()) {
      String t = ChromeWidth.title(b, g, g.dataCols());
      assertEquals(g.cols(), t.length(), g.label());
    }
  }

  @Test public void dirtyStarSurvivesTheGeometryChange() {
    Buffer b = buf("prog.cbl");
    b.setDirty(true);
    assertEquals(ChromeWidth.star(b, ScreenGeometry.MODEL_132x27, 124),
        ChromeWidth.star(b, ScreenGeometry.MODEL_80x24, 72));
    assertTrue(ChromeWidth.star(b, ScreenGeometry.MODEL_80x24, 72) > 0);
  }

  @Test public void commandRowFollowsTheGeometry() {
    String c = ChromeWidth.command("FIND X", "CSR", ScreenGeometry.MODEL_132x27);
    assertEquals(132, c.length());
    String n = ChromeWidth.command("FIND X", "CSR", ScreenGeometry.MODEL_80x24);
    assertEquals(80, n.length());
    assertTrue(n.contains("Command ===> FIND X"));
    assertTrue(n.contains("Scroll ===> CSR"));
  }

  @Test public void nullsAreSafe() {
    assertEquals("", ChromeWidth.title(null, ScreenGeometry.MODEL_80x24, 72));
    assertEquals(-1, ChromeWidth.star(null, ScreenGeometry.MODEL_80x24, 72));
    // a null command/scroll gives the empty command row of the right width
    assertEquals(80, ChromeWidth.command(null, null, ScreenGeometry.MODEL_80x24).length());
    assertEquals("", ChromeWidth.command("x", "y", null));
  }
}
