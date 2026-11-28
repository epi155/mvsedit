package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code PROFILE}: the status-bar report of the session profile. */
public class PrimaryProfileTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void profileReportsHexButNotTheUnusedNumbersFlag() {
    Buffer b = buf("HELLO");
    PrimaryEngine e = new PrimaryEngine();
    String m = e.exec(b, "PROFILE", 20, 72).message;
    assertTrue(m.contains("HEX OFF/RO"), m);
    assertTrue(m.contains("CAPS OFF"), m);
    assertTrue(m.contains("BOUNDS 1 80"), m);
    assertFalse(m.contains("NUM"), m);
  }

  @Test public void profileFollowsTheHexDisplayAndEditMode() {
    Buffer b = buf("HELLO");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "HEX ON", 20, 72);
    assertTrue(e.exec(b, "PROFILE", 20, 72).message.contains("HEX ON/RO"));
    e.exec(b, "HEX RW", 20, 72);
    assertTrue(e.exec(b, "PROFILE", 20, 72).message.contains("HEX ON/RW"));
    e.exec(b, "HEX RO", 20, 72);
    e.exec(b, "HEX DATA", 20, 72);
    assertTrue(e.exec(b, "PROFILE", 20, 72).message.contains("HEX DATA/RO"));
    e.exec(b, "HEX OFF", 20, 72);
    assertTrue(e.exec(b, "PROFILE", 20, 72).message.contains("HEX OFF/RO"));
  }

  @Test public void numCommandsStayAcceptedWithoutTouchingTheReport() {
    Buffer b = buf("HELLO");
    PrimaryEngine e = new PrimaryEngine();
    assertTrue(e.exec(b, "NUM OFF", 20, 72).ok);
    assertTrue(e.exec(b, "NUMBERS ON", 20, 72).ok);
    assertFalse(e.exec(b, "PROFILE", 20, 72).message.contains("NUM"));
  }
}
