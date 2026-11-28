package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Interruzione soft di FIND/CHANGE con Esc: la pompa degli eventi risponde
 * {@code true} e il ciclo di scansione si ferma al confine di chunk, come a
 * fine file ma con il lavoro fatto finora conservato.
 */
public class PrimaryEngineCancelTest {
  private Buffer buf(int rows, String text) {
    Buffer b = new Buffer();
    for (int i = 0; i < rows; i++) b.getLines().add(new Line(text + " " + i));
    return b;
  }

  private PrimaryEngine engine(PrimaryEngine.Pump pump) {
    PrimaryEngine e = new PrimaryEngine();
    e.setPump(pump);
    return e;
  }

  @Test public void findAllStopsAtTheNextChunkAndKeepsTheCount() {
    Buffer b = buf(2500, "FOO");
    PrimaryEngine e = engine(() -> true); // Esc al primo controllo
    String m = e.exec(b, "F FOO ALL", 20, 72).message;
    assertEquals("1000 occurrences (interrupted)", m);
    assertEquals(0, b.getCursorRow(), "il primo trovato resta evidenziato");
    assertTrue(e.findFresh);
  }

  @Test public void aSingleFindStopsWhenNothingWasFoundYet() {
    Buffer b = buf(2500, "LINE");
    PrimaryEngine e = engine(() -> true);
    String m = e.exec(b, "F FOO", 20, 72).message;
    assertEquals("FIND interrupted", m);
    assertFalse(e.findFresh);
    assertFalse(e.bottomArmed);
  }

  @Test public void changeAllAbortsBeforeTheFirstChange() {
    Buffer b = new Buffer();
    for (int i = 0; i < 2500; i++) b.getLines().add(new Line(i < 1500 ? "LINE " + i : "FOO " + i));
    PrimaryEngine e = engine(() -> true);
    String m = e.exec(b, "C FOO BAR ALL", 20, 72).message;
    assertEquals("CHANGE ALL interrupted (no change made)", m);
    assertEquals("FOO 1500", b.line(1500).getText());
    assertFalse(b.isDirty());
  }

  @Test public void changeAllKeepsThePartialWorkWhenStoppedInTheSecondPass() {
    Buffer b = buf(2500, "FOO");
    // la prima passata si ferma subito (primo match sulla riga 0); il primo
    // controllo della seconda passata cade a riga 1000
    PrimaryEngine e = engine(() -> true);
    String m = e.exec(b, "C FOO BAR ALL", 20, 72).message;
    assertEquals("1000 occurrences changed (interrupted)", m);
    assertEquals("BAR 0", b.line(0).getText());
    assertEquals("BAR 999", b.line(999).getText());
    assertEquals("FOO 1000", b.line(1000).getText(), "le righe dopo lo stop restano intatte");
    assertEquals("FOO 2499", b.line(2499).getText());
    assertTrue(b.isDirty());
  }

  @Test public void anInterruptedExcludeAllKeepsTheHiddenLines() {
    Buffer b = buf(2500, "FOO");
    PrimaryEngine e = engine(() -> true);
    String m = e.exec(b, "X ALL", 20, 72).message;
    assertEquals("1000 lines excluded (interrupted)", m);
    assertTrue(b.isExcluded(0));
    assertTrue(b.isExcluded(999));
    assertFalse(b.isExcluded(1000));
  }
}
