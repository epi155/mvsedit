package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * HIDE removes the "N Line(s) not Displayed" messages from the display; the
 * rows stay excluded and RESET HIDE brings the messages back.
 */
public class PrimaryHideTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void hideWithoutOperandTurnsTheDisplayModeOn() {
    Buffer b = buf("A", "B");
    b.setExcluded(1, true);
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "HIDE", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("HIDE ON", o.message);
    assertTrue(b.getProfile().hideExcluded);
    assertTrue(b.isExcluded(1), "HIDE changes the display, not the exclusion");
  }

  @Test public void allTheSyntaxAliasesAreAccepted() {
    for (String op : new String[] {"EXCLUDE", "EXCLUDED", "EXC", "EX", "X"}) {
      Buffer b = buf("A");
      PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "HIDE " + op, 20, 72);
      assertTrue(o.ok, op + ": " + o.message);
      assertTrue(b.getProfile().hideExcluded, op);
    }
  }

  @Test public void hideIsIdempotent() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "HIDE", 20, 72);
    PrimaryEngine.Outcome o = e.exec(b, "HIDE X", 20, 72);
    assertTrue(o.ok, o.message);
    assertTrue(b.getProfile().hideExcluded);
  }

  @Test public void anInvalidOperandIsReportedAndChangesNothing() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "HIDE WIDE", 20, 72);
    assertFalse(o.ok);
    assertEquals("Invalid HIDE operand (EXCLUDE, EXCLUDED, EXC, EX, X)", o.message);
    assertFalse(b.getProfile().hideExcluded);
  }

  @Test public void extraOperandsAreReported() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "HIDE X Y", 20, 72);
    assertFalse(o.ok);
    assertEquals("Invalid HIDE operand (EXCLUDE, EXCLUDED, EXC, EX, X)", o.message);
    assertFalse(b.getProfile().hideExcluded);
  }

  @Test public void resetHideRestoresTheMessages() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "HIDE", 20, 72);
    PrimaryEngine.Outcome o = e.exec(b, "RESET HIDE", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("HIDE OFF", o.message);
    assertFalse(b.getProfile().hideExcluded);
  }

  @Test public void resetAllRestoresTheMessagesToo() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "HIDE", 20, 72);
    PrimaryEngine.Outcome o = e.exec(b, "RESET ALL", 20, 72);
    assertTrue(o.ok, o.message);
    assertFalse(b.getProfile().hideExcluded);

    e.exec(b, "HIDE", 20, 72);
    e.exec(b, "RESET", 20, 72); // RESET without operands is RESET ALL
    assertFalse(b.getProfile().hideExcluded);
  }

  @Test public void plainResetDoesNotTouchHide() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "HIDE", 20, 72);
    e.exec(b, "RESET X", 20, 72); // un-exclude only: the display mode stays
    assertTrue(b.getProfile().hideExcluded);
  }
}
