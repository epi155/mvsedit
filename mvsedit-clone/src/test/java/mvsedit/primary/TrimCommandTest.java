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

/** Il comando primario TRIM: blank in coda, range, X/NX, undo e interruzione. */
public class TrimCommandTest {

  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    b.scanLrecl();
    return b;
  }

  private PrimaryEngine.Outcome run(Buffer b, String cmd) {
    return new PrimaryEngine().exec(b, cmd, 20, 72);
  }

  private String text(Buffer b, int i) { return b.text(i); }

  @Test public void trimsTheWholeFileWithoutOperands() {
    Buffer b = buf("A   ", "B", "   ", "C ");
    PrimaryEngine.Outcome o = run(b, "TRIM");
    assertTrue(o.ok);
    assertEquals("Trimmed 3 lines", o.message);
    assertEquals("A", text(b, 0));
    assertEquals("B", text(b, 1));
    assertEquals("", text(b, 2));
    assertEquals("C", text(b, 3));
    assertTrue(b.isDirty());
  }

  @Test public void noTrailingBlanksChangesNothingAndKeepsRedo() {
    Buffer b = buf("A", "B");
    b.snapshot();
    b.setText(0, "X");
    assertTrue(b.undo());          // now a redo step exists
    PrimaryEngine.Outcome o = run(b, "TRIM");
    assertTrue(o.ok);
    assertEquals("No trailing blanks", o.message);
    assertFalse(b.isDirty());
    assertTrue(b.redo(), "a no-op TRIM must not open an undo step and drop redo");
  }

  @Test public void aRangeRestrictsTheChange() {
    Buffer b = buf("A   ", "B   ", "C   ");
    b.setLabel(0, "TOP");
    b.setLabel(1, "MID");
    PrimaryEngine.Outcome o = run(b, "TRIM .TOP .MID");
    assertTrue(o.ok);
    assertEquals("Trimmed 2 lines", o.message);
    assertEquals("A", text(b, 0));
    assertEquals("B", text(b, 1));
    assertEquals("C   ", text(b, 2));
  }

  @Test public void lineNumbersAreAPosition() {
    Buffer b = buf("A   ", "B   ", "C   ");
    assertEquals("Trimmed 1 lines", run(b, "TRIM 2 2").message);
    assertEquals("A   ", text(b, 0));
    assertEquals("B", text(b, 1));
  }

  @Test public void xTrimsOnlyTheExcludedRows() {
    Buffer b = buf("A   ", "B   ", "C   ");
    b.setExcluded(0, true);
    b.setExcluded(2, true);
    PrimaryEngine.Outcome o = run(b, "TRIM X");
    assertTrue(o.ok);
    assertEquals("Trimmed 2 lines", o.message);
    assertEquals("A", text(b, 0));
    assertEquals("B   ", text(b, 1));
    assertEquals("C", text(b, 2));
  }

  @Test public void nxTrimsOnlyTheVisibleRows() {
    Buffer b = buf("A   ", "B   ", "C   ");
    b.setExcluded(1, true);
    PrimaryEngine.Outcome o = run(b, "TRIM NX");
    assertTrue(o.ok);
    assertEquals("Trimmed 2 lines", o.message);
    assertEquals("A", text(b, 0));
    assertEquals("B   ", text(b, 1));
    assertEquals("C", text(b, 2));
  }

  @Test public void oneUndoStepRestoresEverything() {
    Buffer b = buf("A   ", "B   ");
    run(b, "TRIM");
    assertTrue(b.undo());
    assertEquals("A   ", text(b, 0));
    assertEquals("B   ", text(b, 1));
  }

  @Test public void fixedRecordsAreRefused() {
    Buffer b = buf("A   ", "B   ");
    b.setFixedLrecl(80);
    PrimaryEngine.Outcome o = run(b, "TRIM");
    assertFalse(o.ok);
    assertEquals("TRIM is incompatible with fixed records", o.message);
    assertEquals("A   ", text(b, 0));
  }

  @Test public void anInvalidOperandIsReported() {
    PrimaryEngine.Outcome o = run(buf("A   "), "TRIM FOO");
    assertFalse(o.ok);
    assertEquals("Invalid TRIM operand 'FOO'", o.message);
  }

  @Test public void aReversedRangeIsRefused() {
    Buffer b = buf("A   ", "B   ");
    PrimaryEngine.Outcome o = run(b, "TRIM 2 1");
    assertFalse(o.ok);
    assertEquals("Label range is reversed", o.message);
  }

  @Test public void anInterruptionInTheFirstPassChangesNothing() {
    Buffer b = buf(rows(1500, "a  "));
    PrimaryEngine e = new PrimaryEngine();
    e.setPump(() -> true);
    PrimaryEngine.Outcome o = e.exec(b, "TRIM", 20, 72);
    assertFalse(o.ok);
    assertEquals("Trim interrupted", o.message);
    assertEquals("a  ", text(b, 0));
    assertFalse(b.isDirty());
  }

  @Test public void anInterruptionInTheSecondPassKeepsTheWorkDone() {
    Buffer b = buf(rows(1500, "a  "));
    PrimaryEngine e = new PrimaryEngine();
    int[] calls = {0};
    e.setPump(() -> ++calls[0] >= 2); // first pass completes, second pass stops
    PrimaryEngine.Outcome o = e.exec(b, "TRIM", 20, 72);
    assertTrue(o.ok);
    assertTrue(o.message.endsWith("(interrupted)"), o.message);
    assertEquals("a", text(b, 0));
    assertEquals("a  ", text(b, 1499));
    assertTrue(b.isDirty());
  }

  @Test public void aboveTheRowThresholdTheUndoHistoryIsDropped() {
    Buffer b = buf(rows(PrimaryEngine.MAX_UNDO_TRIM_ROWS + 1, "a "));
    PrimaryEngine.Outcome o = run(b, "TRIM");
    assertTrue(o.ok);
    assertEquals("Trimmed " + (PrimaryEngine.MAX_UNDO_TRIM_ROWS + 1)
        + " lines - too large for UNDO", o.message);
    assertEquals("a", text(b, 0));
    assertFalse(b.undo(), "the undo history was dropped on purpose");
  }

  @Test public void viewIsRefusedByThePolicy(@TempDir Path dir) throws Exception {
    Path p = dir.resolve("view.txt");
    Files.writeString(p, "A  \nB  \n", StandardCharsets.UTF_8);
    Buffer b = Buffer.view(ViewSession.startSync(p, StandardCharsets.UTF_8), "view.txt");
    PrimaryEngine.Outcome o = run(b, "TRIM");
    assertFalse(o.ok);
    assertTrue(o.locked, o.message);
    assertTrue(o.message.contains("not available in VIEW"), o.message);
    assertEquals("A  ", b.text(0));
  }

  private static String[] rows(int n, String text) {
    String[] a = new String[n];
    java.util.Arrays.fill(a, text);
    return a;
  }
}
