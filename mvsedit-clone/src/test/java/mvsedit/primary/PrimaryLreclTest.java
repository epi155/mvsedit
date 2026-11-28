package mvsedit.primary;

import mvsedit.io.view.ViewSession;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The LRECL primary command: it changes the record width exactly like the
 * status-bar popup ({@code 1..Integer.MAX_VALUE}) and reports the errors on the
 * command/status row.
 */
public class PrimaryLreclTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void setsTheNewWidth() {
    Buffer b = buf("0123456789");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "LRECL 132", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals(132, b.getLrecl());
    assertEquals(132, b.dataWidth());
    assertEquals("LRECL 132", o.message);
  }

  @Test public void withoutOperandShowsTheCurrentValue() {
    Buffer b = buf("0123456789");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "LRECL 100", 20, 72);
    String m = e.exec(b, "LRECL", 20, 72).message;
    assertEquals("LRECL 100", m);
  }

  @Test public void aNarrowerRecordPullsTheBoundaryBack() {
    Buffer b = buf("0123456789");
    b.getProfile().leftBound = 1;
    b.getProfile().rightBound = 80;
    b.setLeftCol(20);
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "LRECL 30", 20, 10);
    assertTrue(o.ok, o.message);
    assertEquals(30, b.getLrecl());
    assertEquals(30, b.getProfile().rightBound);
    assertTrue(b.getLeftCol() <= 20, "left column " + b.getLeftCol());
  }

  @Test public void zeroNegativeAndJunkAreRefused() {
    Buffer b = buf("0123456789");
    int before = b.getLrecl();
    for (String bad : new String[] { "LRECL 0", "LRECL -5", "LRECL abc",
        "LRECL 99999999999", "LRECL 1 2" }) {
      PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, bad, 20, 72);
      assertFalse(o.ok, bad);
      assertTrue(o.message.contains("Invalid LRECL"), bad + " -> " + o.message);
      assertEquals(before, b.getLrecl(), bad);
    }
  }

  @Test public void theMaximumValueIsAccepted() {
    Buffer b = buf("x");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(
        b, "LRECL " + Integer.MAX_VALUE, 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals(Integer.MAX_VALUE, b.getLrecl());
  }

  @Test public void aFixedRecordViewRefusesTheChange(@TempDir Path tmp) throws Exception {
    Path file = tmp.resolve("fixed.dat");
    Files.write(file, "abcdefghijkl".getBytes(StandardCharsets.ISO_8859_1));
    try (ViewSession view = ViewSession.startFixed(file, StandardCharsets.ISO_8859_1, 4)) {
      Buffer b = Buffer.view(view, "fixed.dat");
      assertEquals(4, b.getLrecl());
      PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "LRECL 10", 20, 72);
      assertFalse(o.ok, o.message);
      assertTrue(o.message.contains("FIXED"), o.message);
      assertEquals(4, b.getLrecl());
    }
  }
}
