package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The TABS command line: tabs mode (ON/OFF) and the standard/all choice. The
 * clone has no attribute bytes, so STD and ALL differ only in the message and
 * in the PROFILE report.
 */
public class PrimaryTabsTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void tabsWithoutOperandsIsOnStandard() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "TABS", 20, 72);
    assertEquals("TABS ON STD", o.message);
    assertTrue(b.getProfile().tabsOn);
    assertFalse(b.getProfile().tabsAll);
  }

  @Test public void tabsOnAndOff() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("TABS OFF", e.exec(b, "TABS OFF", 20, 72).message);
    assertFalse(b.getProfile().tabsOn);
    assertEquals("TABS ON STD", e.exec(b, "TABS ON", 20, 72).message);
    assertTrue(b.getProfile().tabsOn);
  }

  @Test public void stdAndAllDifferOnlyInTheMessage() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("TABS ON ALL", e.exec(b, "TABS ALL", 20, 72).message);
    assertTrue(b.getProfile().tabsOn);
    assertTrue(b.getProfile().tabsAll);
    assertEquals("TABS ON STD", e.exec(b, "TABS STD", 20, 72).message);
    assertTrue(b.getProfile().tabsOn);
    assertFalse(b.getProfile().tabsAll);
  }

  @Test public void theLastOperandWins() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    assertEquals("TABS OFF", e.exec(b, "TABS ALL OFF", 20, 72).message);
    assertFalse(b.getProfile().tabsOn);
    assertEquals("TABS ON ALL", e.exec(b, "TABS OFF ALL", 20, 72).message);
    assertTrue(b.getProfile().tabsOn);
    assertTrue(b.getProfile().tabsAll);
  }

  @Test public void anInvalidOperandIsReported() {
    Buffer b = buf("A");
    String m = new PrimaryEngine().exec(b, "TABS WIDE", 20, 72).message;
    assertEquals("Invalid TABS operand (ON, OFF, STD, ALL)", m);
  }

  @Test public void profileReportsTheTabsMode() {
    Buffer b = buf("A");
    PrimaryEngine e = new PrimaryEngine();
    assertTrue(e.exec(b, "PROFILE", 20, 72).message.contains("TABS ON STD"),
        e.exec(b, "PROFILE", 20, 72).message);
    e.exec(b, "TABS ALL", 20, 72);
    assertTrue(e.exec(b, "PROFILE", 20, 72).message.contains("TABS ON ALL"));
    e.exec(b, "TABS OFF", 20, 72);
    assertTrue(e.exec(b, "PROFILE", 20, 72).message.contains("TABS OFF"));
  }

  @Test public void resetRemovesTheRowButKeepsTheDefinitions() {
    Buffer b = buf("A", "B");
    b.setTabsAbove(0, true);
    b.getProfile().tabs.set(10, '-');
    b.getProfile().tabs.set(20, '*');
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET", 20, 72);
    assertTrue(o.ok, o.message);
    assertFalse(b.isTabsAbove(0));
    assertEquals('-', b.getProfile().tabs.markAt(10));
    assertEquals('*', b.getProfile().tabs.markAt(20));
  }
}
