package mvsedit.edit;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** COPY nel buffer: label AFTER/BEFORE, marche A/B, record fissi, undo. */
public class CopyServiceTest {

  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  private CopySpec spec(String... a) { return CopySpec.parse(List.of(a)); }

  private Map<Integer, String> marks(Object... kv) {
    Map<Integer, String> m = new HashMap<>();
    for (int i = 0; i < kv.length; i += 2) m.put((Integer) kv[i], (String) kv[i + 1]);
    return m;
  }

  private CopyService.Result copy(Buffer b, List<String> src, CopySpec s, Map<Integer, String> m) {
    return CopyService.copy(b, src, s, m, "from.txt");
  }

  @Test public void afterLabelInsertsBelowIt() {
    Buffer b = buf("A", "B", "C");
    CopyService.Result r = copy(b, List.of("X", "Y"), spec("AFTER", "2"), marks());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "B", "X", "Y", "C"),
        List.of(b.text(0), b.text(1), b.text(2), b.text(3), b.text(4)));
    assertEquals(2, r.cursorRow);
  }

  @Test public void beforeLabelInsertsAboveIt() {
    Buffer b = buf("A", "B", "C");
    b.setLabel(1, "HERE");
    CopyService.Result r = copy(b, List.of("X"), spec("BEFORE", ".HERE"), marks());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "X", "B", "C"),
        List.of(b.text(0), b.text(1), b.text(2), b.text(3)));
    assertEquals(1, r.cursorRow);
  }

  @Test public void afterLastLabelAppendsAtTheEnd() {
    Buffer b = buf("A", "B");
    CopyService.Result r = copy(b, List.of("C"), spec("AFTER", ".ZLAST"), marks());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "B", "C"),
        List.of(b.text(0), b.text(1), b.text(2)));
  }

  @Test public void anEmptyBufferNeedsNoDestination() {
    Buffer b = buf();
    CopyService.Result r = copy(b, List.of("X", "Y"), spec(), marks());
    assertTrue(r.ok, r.message);
    assertEquals(2, b.size());
    assertEquals("X", b.text(0));
    assertEquals("Y", b.text(1));
    assertEquals(0, r.cursorRow);
  }

  @Test public void aNonEmptyBufferWithoutDestinationIsAnError() {
    Buffer b = buf("A");
    CopyService.Result r = copy(b, List.of("X"), spec(), marks());
    assertFalse(r.ok);
    assertTrue(r.message.contains("AFTER/BEFORE"), r.message);
    assertEquals(1, b.size());
    assertEquals("A", b.text(0));
  }

  @Test public void aMarkInsertsAfterItsLine() {
    Buffer b = buf("A", "B", "C");
    CopyService.Result r = copy(b, List.of("X"), spec(), marks(0, "A"));
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "X", "B", "C"),
        List.of(b.text(0), b.text(1), b.text(2), b.text(3)));
  }

  @Test public void bMarkInsertsBeforeItsLine() {
    Buffer b = buf("A", "B");
    CopyService.Result r = copy(b, List.of("X"), spec(), marks(1, "B"));
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "X", "B"),
        List.of(b.text(0), b.text(1), b.text(2)));
  }

  @Test public void aRepeatedMarkInsertsTheSourceSeveralTimes() {
    Buffer b = buf("A");
    CopyService.Result r = copy(b, List.of("X"), spec(), marks(0, "A3"));
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertEquals("X", b.text(1));
    assertEquals("X", b.text(2));
    assertEquals("X", b.text(3));
  }

  @Test public void severalMarksGetOneCopyEach() {
    Buffer b = buf("A", "B", "C");
    CopyService.Result r = copy(b, List.of("X"),
        spec(), marks(0, "A", 2, "B"));
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "X", "B", "X", "C"),
        List.of(b.text(0), b.text(1), b.text(2), b.text(3), b.text(4)));
    assertTrue(r.message.contains("2 positions"), r.message);
  }

  @Test public void onlyABMarksAreAllowed() {
    Buffer b = buf("A", "B");
    CopyService.Result r = copy(b, List.of("X"), spec(), marks(0, "C"));
    assertFalse(r.ok);
    assertTrue(r.message.contains("only A/B"), r.message);
    assertEquals(2, b.size());
  }

  @Test public void labelAndMarksTogetherAreAnError() {
    Buffer b = buf("A", "B");
    CopyService.Result r = copy(b, List.of("X"), spec("AFTER", "1"), marks(0, "A"));
    assertFalse(r.ok);
    assertTrue(r.message.contains("not both"), r.message);
    assertEquals(2, b.size());
  }

  @Test public void aMissingLabelIsAnError() {
    Buffer b = buf("A");
    CopyService.Result r = copy(b, List.of("X"), spec("AFTER", ".NOPE"), marks());
    assertFalse(r.ok);
    assertTrue(r.message.contains("not found"), r.message);
    assertEquals(1, b.size());
  }

  @Test public void anEmptySourceCopiesNothing() {
    Buffer b = buf("A");
    CopyService.Result r = copy(b, List.of(), spec("AFTER", "1"), marks());
    assertFalse(r.ok);
    assertTrue(r.message.contains("empty"), r.message);
    assertEquals(1, b.size());
  }

  // ---- record fissi ----

  @Test public void linesThatFitTheFixedRecordAreInserted() {
    Buffer b = buf("AAAA");
    b.setFixedLrecl(4);
    CopyService.Result r = copy(b, List.of("BBBB", "C"), spec("AFTER", "1"), marks());
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size());
    assertEquals("BBBB", b.text(1));
    assertEquals("C", b.text(2));
  }

  @Test public void oneTooLongLineRefusesTheWholeCopy() {
    Buffer b = buf("AAAA");
    b.setFixedLrecl(4);
    CopyService.Result r = copy(b, List.of("BB", "TOOLONG"), spec("AFTER", "1"), marks());
    assertFalse(r.ok);
    assertTrue(r.message.contains("FIXED record"), r.message);
    // nessun troncamento e nessuna riga parziale: il buffer e' intatto
    assertEquals(1, b.size());
    assertEquals("AAAA", b.text(0));
  }

  // ---- undo ----

  @Test public void copyIsOneUndoStep() {
    Buffer b = buf("A", "B");
    CopyService.Result r = copy(b, List.of("X", "Y"), spec("AFTER", "1"), marks());
    assertTrue(r.ok, r.message);
    assertEquals(4, b.size());
    assertTrue(b.isDirty());
    assertTrue(b.undo());
    assertEquals(2, b.size());
    assertEquals(List.of("A", "B"), List.of(b.text(0), b.text(1)));
    assertFalse(b.isDirty());
  }

  @Test public void aLockedBufferRefusesCopy() {
    Buffer b = buf("A");
    b.setLocked(true);
    CopyService.Result r = copy(b, List.of("X"), spec("AFTER", "1"), marks());
    assertFalse(r.ok);
    assertEquals("COPY is not available while locked (read-only)", r.message);
    assertEquals(1, b.size());
    assertEquals("A", b.text(0));
  }
}
