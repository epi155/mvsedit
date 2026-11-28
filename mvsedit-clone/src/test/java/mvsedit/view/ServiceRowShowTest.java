package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Line-command field of the virtual service rows: =COLS> and =BNDS> accept
 * D/DELETE like =TABS> and =MASK> (the label is replaced by the typed command
 * and the row is removed on Enter, never the data line below it).
 */
public class ServiceRowShowTest {
  private EditPanel panel() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("one"));
    b.getLines().add(new Line("two"));
    b.line(0).setRulerAbove(true);
    b.line(0).setBndsAbove(true);
    return new EditPanel(b);
  }

  @Test public void theLabelsShowWhileNoCommandIsTyped() {
    EditPanel p = panel();
    try {
      assertEquals("=COLS>", p.rulerShow(0));
      assertEquals("=BNDS>", p.bndsShow(0));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void aTypedCommandReplacesTheLabel() {
    EditPanel p = panel();
    try {
      p.getRulerEdits().put(0, "d");
      p.getBndsEdits().put(0, "DELETE");
      assertEquals("     D", p.rulerShow(0));      // right-aligned once settled
      assertEquals("DELETE", p.bndsShow(0));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void aCommandStaysLeftAlignedUntilEnterOrPF() {
    EditPanel p = panel();
    try {
      p.getRulerEdits().put(0, "D");
      p.setOnRuler(true, 0, 1);
      p.setRulerTyping(true);
      assertEquals("D     ", p.rulerShow(0));
      p.setOnRuler(true, 0, 4); // arrows move the cursor: the command stays put
      assertTrue(p.isRulerTyping());
      assertEquals("D     ", p.rulerShow(0));
      p.setRulerTyping(false);                     // Enter/PF closes the phase
      assertEquals("     D", p.rulerShow(0));

      p.getBndsEdits().put(0, "DEL");
      p.setOnBnds(true, 0, 1);
      p.setBndsTyping(true);
      assertEquals("DEL   ", p.bndsShow(0));
      p.setOnBnds(true, 0, 4);
      assertTrue(p.isBndsTyping());
      assertEquals("DEL   ", p.bndsShow(0));
      p.setBndsTyping(false);
      assertEquals("   DEL", p.bndsShow(0));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void removingTheServiceRowKeepsTheDataLine() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("keep me"));
    b.line(0).setRulerAbove(true);
    b.line(0).setBndsAbove(true);
    b.setRulerAbove(0, false); // what a D on the =COLS> row does
    b.setBndsAbove(0, false);  // what a D on the =BNDS> row does
    assertFalse(b.isRulerAbove(0));
    assertFalse(b.isBndsAbove(0));
    assertEquals("keep me", b.text(0));
    assertFalse(b.isDirty(), "the service rows are never part of the file");
  }
}
