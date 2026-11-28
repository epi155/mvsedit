package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** HX / HXX line commands: hexadecimal display of records (screen only). */
public class PrefixHexTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }
  private Map<Integer, String> marks(Object... rowAndCmd) {
    Map<Integer, String> m = new HashMap<>();
    for (int i = 0; i + 1 < rowAndCmd.length; i += 2) m.put((Integer) rowAndCmd[i], (String) rowAndCmd[i + 1]);
    return m;
  }

  @Test public void hxShowsOnlyTheMarkedLine() {
    Buffer b = buf("A", "B", "C");
    PrefixEngine.Result r = new PrefixEngine().apply(b, marks(1, "HX"));
    assertTrue(r.ok, r.message);
    assertTrue(b.line(1).isHex());
    assertFalse(b.line(0).isHex());
    assertFalse(b.line(2).isHex());
  }

  @Test public void hxWithACountShowsTheFollowingLines() {
    Buffer b = buf("A", "B", "C", "D");
    PrefixEngine.Result r = new PrefixEngine().apply(b, marks(0, "HX3"));
    assertTrue(r.ok, r.message);
    assertTrue(b.line(0).isHex() && b.line(1).isHex() && b.line(2).isHex());
    assertFalse(b.line(3).isHex());
  }

  @Test public void aSecondHxTurnsTheDisplayOff() {
    Buffer b = buf("A", "B");
    PrefixEngine engine = new PrefixEngine();
    engine.apply(b, marks(0, "HX"));
    assertTrue(b.line(0).isHex());
    engine.apply(b, marks(0, "HX"));
    assertFalse(b.line(0).isHex());
  }

  @Test public void hxxShowsTheWholeBlock() {
    Buffer b = buf("A", "B", "C", "D");
    PrefixEngine.Result r = new PrefixEngine().apply(b, marks(0, "HXX", 2, "HXX"));
    assertTrue(r.ok, r.message);
    assertTrue(b.line(0).isHex() && b.line(1).isHex() && b.line(2).isHex());
    assertFalse(b.line(3).isHex());
  }

  @Test public void hxxBlockTogglesOffAsAWhole() {
    Buffer b = buf("A", "B", "C");
    PrefixEngine engine = new PrefixEngine();
    engine.apply(b, marks(0, "HXX", 2, "HXX"));
    engine.apply(b, marks(0, "HXX", 2, "HXX"));
    for (int i = 0; i < 3; i++) assertFalse(b.line(i).isHex(), "line " + i);
  }

  @Test public void aLoneHxxWaitsForItsPartner() {
    Buffer b = buf("A", "B", "C");
    PrefixEngine.Result r = new PrefixEngine().apply(b, marks(1, "HXX"));
    assertFalse(r.ok);
    assertEquals("HXX", r.pending.get(1)); // the mark stays until the second one arrives
    assertTrue(r.message.contains("HXX"), r.message);
    for (int i = 0; i < 3; i++) assertFalse(b.line(i).isHex());
  }

  @Test public void hxIsDisplayOnly() {
    Buffer b = buf("A", "B");
    PrefixEngine engine = new PrefixEngine();
    engine.apply(b, marks(0, "HX"));
    assertFalse(b.isDirty(), "the hex display is not a file change");
    assertFalse(b.undo(), "no undo step for a display toggle");
    assertTrue(b.line(0).isHex());
  }

  @Test public void hxSurvivesAFollowingEditAsADisplayFlag() {
    Buffer b = buf("A", "B");
    PrefixEngine engine = new PrefixEngine();
    engine.apply(b, marks(0, "HX"));
    engine.apply(b, marks(1, "D")); // a real edit (snapshot + dirty)
    assertTrue(b.isDirty());
    assertTrue(b.line(0).isHex(), "the display flag is independent of the edit");
  }

  @Test public void hxOnTheLastLineDoesNotOverrun() {
    Buffer b = buf("A", "B");
    PrefixEngine.Result r = new PrefixEngine().apply(b, marks(1, "HX5"));
    assertTrue(r.ok, r.message);
    assertTrue(b.line(1).isHex());
    assertEquals(2, b.size());
  }
}
