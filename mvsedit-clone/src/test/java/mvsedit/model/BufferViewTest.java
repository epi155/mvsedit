package mvsedit.model;

import mvsedit.io.view.ViewSession;
import mvsedit.view.RowFlags;
import mvsedit.view.VisibleLines;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Il buffer in VIEW: la stessa istanza di sempre, ma il contenuto vive sul file
 * (size/text/flag delegano alla sessione) e le operazioni di modifica sono no-op
 * o vietate.
 */
public class BufferViewTest {
  @TempDir Path dir;

  private ViewSession session(String name, String content) throws Exception {
    Path p = dir.resolve(name);
    Files.writeString(p, content, StandardCharsets.UTF_8);
    return ViewSession.startSync(p, StandardCharsets.UTF_8);
  }

  @Test public void viewBufferDelegatesRowsToTheSession() throws Exception {
    ViewSession s = session("a.txt", "aa\nbbb\ncccc\n");
    Buffer b = Buffer.view(s, "a.txt");
    assertTrue(b.isView());
    assertFalse(b.isEdit());
    assertEquals(3, b.size());
    assertEquals("aa", b.text(0));
    assertEquals("cccc", b.text(2));
    assertEquals(4, b.getLrecl()); // LRECL = riga piu' lunga (dai byte)
    assertEquals("UTF-8", b.getReadCharset());
    assertEquals("a.txt", b.getDatasetName());
    assertTrue(b.getLines().isEmpty()); // nessuna Line in memoria
    assertThrows(IllegalStateException.class, () -> b.line(0));
    assertNull(b.getGridRowSafe(0));
  }

  @Test public void rowFlagsLiveOutsideTheFile() throws Exception {
    ViewSession s = session("f.txt", "a\nb\nc\n");
    Buffer b = Buffer.view(s, "f.txt");
    b.setExcluded(1, true);
    b.setRulerAbove(0, true);
    b.setBndsAbove(2, true);
    b.setHex(0, true);
    b.setLabel(1, "HERE");
    b.setChangeFlag(0, "==ERR>");   // ignorato: niente modifiche in VIEW
    b.setPendingInsert(0, true);    // ignorato
    assertTrue(b.isExcluded(1));
    assertTrue(b.isRulerAbove(0));
    assertTrue(b.isBndsAbove(2));
    assertTrue(b.isHex(0));
    assertEquals("HERE", b.label(1));
    assertNull(b.changeFlag(0));
    assertFalse(b.isPendingInsert(0));
    assertFalse(b.isPendingMulti(0));
    assertFalse(b.isChanged(0));
  }

  @Test public void lineNumbersAreOneBasedWithoutPendingRows() throws Exception {
    ViewSession s = session("n.txt", "a\nb\nc\n");
    Buffer b = Buffer.view(s, "n.txt");
    assertEquals(1, b.displayNumber(0));
    assertEquals(3, b.displayNumber(2));
  }

  @Test public void editOperationsAreNoOps() throws Exception {
    ViewSession s = session("e.txt", "a\nb\n");
    Buffer b = Buffer.view(s, "e.txt");
    b.snapshot();
    assertFalse(b.undo());
    assertFalse(b.redo());
    b.touch();
    b.setDirty(true);
    assertFalse(b.isDirty());
    assertEquals(2, b.size());
    assertEquals(1, b.scanLrecl()); // non riscansiona: usa il valore dell'indice
  }

  @Test public void cursorAndTopAreClampedToTheFileSize() throws Exception {
    ViewSession s = session("c.txt", "a\nb\nc\n");
    Buffer b = Buffer.view(s, "c.txt");
    b.setCursorRow(99);
    assertEquals(2, b.getCursorRow());
    b.setTopLine(99);
    b.clamp();
    assertEquals(2, b.getTopLine());
  }

  @Test public void adoptingAViewMovesTheSessionAndClosesTheOldContent() throws Exception {
    Buffer edit = new Buffer();
    edit.getLines().add(new Line("one"));
    edit.getLines().add(new Line("two"));
    ViewSession s = session("adopt.txt", "x\ny\nz\n");
    Buffer view = Buffer.view(s, "adopt.txt");

    edit.adopt(view); // EDIT -> VIEW
    assertTrue(edit.isView());
    assertEquals(3, edit.size());
    assertEquals("z", edit.text(2));
    assertNull(view.getView()); // la sessione e' passata di proprieta'
    view.closeView();           // no-op: non c'e' piu'

    Buffer other = new Buffer();
    other.getLines().add(new Line("back"));
    edit.adopt(other);          // VIEW -> EDIT: la sessione viene chiusa
    assertTrue(edit.isEdit());
    assertEquals(1, edit.size());
    assertEquals("back", edit.text(0));
    assertEquals(0, s.size());  // chiusa
  }

  @Test public void adoptCopiesTheProfileAndTheName() throws Exception {
    Buffer edit = new Buffer();
    edit.getLines().add(new Line("a"));
    edit.getProfile().caps = true;
    edit.getProfile().numbers = false;
    edit.setDatasetName("DSN");
    edit.setReadCharset("ISO-8859-1");
    Buffer target = new Buffer();
    target.adopt(edit);
    assertTrue(target.getProfile().caps);
    assertFalse(target.getProfile().numbers);
    assertEquals("DSN", target.getDatasetName());
    assertEquals("ISO-8859-1", target.getReadCharset());
  }

  @Test public void openNoteIsKeptAndCanBeCleared() throws Exception {
    ViewSession s = session("note.txt", "a\n");
    Buffer b = Buffer.view(s, "note.txt");
    assertEquals("", b.getOpenNote());
    b.setOpenNote("Opened in VIEW: out of memory");
    assertEquals("Opened in VIEW: out of memory", b.getOpenNote());
    b.setOpenNote(null);
    assertEquals("", b.getOpenNote());
  }

  @Test public void anIndexingSessionIsEmptyUntilReady() throws Exception {
    Path p = dir.resolve("idx.txt");
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 5_000; i++) sb.append("line ").append(i).append('\n');
    Files.writeString(p, sb.toString(), StandardCharsets.UTF_8);
    try (ViewSession s = ViewSession.start(p, StandardCharsets.UTF_8)) {
      Buffer b = Buffer.view(s, "idx.txt");
      assertTrue(b.isView());
      // o sta gia' indicizzando (0 righe) o ha finito: mai un errore
      assertTrue(b.size() == 0 || b.size() == 5_000);
      assertNotNull(b.getView());
    }
  }

  // ---- run esclusi: il costo non dipende da quanto e' grande il file --------

  private Buffer bigView(int rows, String name) throws Exception {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < rows; i++) sb.append('r').append(i).append('\n');
    ViewSession s = session(name, sb.toString());
    return Buffer.view(s, name);
  }

  @Test public void excludedRunBoundsComeFromTheBitSet() throws Exception {
    Buffer b = bigView(200_000, "runs.txt");
    for (int i = 0; i < b.size(); i++) b.setExcluded(i, true);
    assertEquals(199_999, b.excludedRunEnd(0));
    assertEquals(0, b.excludedRunStart(199_999));
    assertEquals(-3, b.excludedRunEnd(-3));
    assertEquals(199_999, b.excludedRunEnd(5));
    b.setExcluded(100, false);
    assertEquals(99, b.excludedRunEnd(0));
    assertEquals(101, b.excludedRunStart(199_999));
    assertEquals(100, b.excludedRunEnd(100)); // non esclusa: se stessa
  }

  @Test public void aFullyExcludedHugeViewPaintsWithoutScanningEveryRow() throws Exception {
    Buffer b = bigView(200_000, "all.txt");
    for (int i = 0; i < b.size(); i++) b.setExcluded(i, true);
    RowFlags base = RowFlags.of(b);
    final int[] calls = {0};
    RowFlags counting = new RowFlags() {
      @Override public boolean excluded(int row) { calls[0]++; return base.excluded(row); }
      @Override public boolean rulerAbove(int row) { return base.rulerAbove(row); }
      @Override public boolean hex(int row) { return base.hex(row); }
      @Override public boolean bndsAbove(int row) { return base.bndsAbove(row); }
      @Override public int runEnd(int row, int size) { return base.runEnd(row, size); }
      @Override public int runStart(int row, int size) { return base.runStart(row, size); }
    };
    VisibleLines.Win w = VisibleLines.window(0, 24, b.size(), counting);
    assertEquals(1, w.items.size());
    assertTrue(w.items.get(0).gap);
    assertEquals(200_000, w.items.get(0).count);
    assertTrue(calls[0] < 100, "window() ha scandito " + calls[0] + " righe");
    assertEquals(200_000, VisibleLines.nextData(counting, 0, b.size())); // salta il run
    assertEquals(-1, VisibleLines.prevData(counting, 199_999, b.size()));
  }

  @Test public void adoptCarriesAndThenClearsTheFixedRecordState() throws Exception {
    Buffer fixed = new Buffer();
    fixed.getLines().add(new Line("AB"));
    fixed.setFixedLrecl(4);
    fixed.setReadCharset("IBM037-B");
    Buffer target = new Buffer();
    target.adopt(fixed); // apre il file a record fissi
    assertTrue(target.isFixedEdit());
    assertEquals(4, target.getFixedLrecl());
    assertEquals("IBM037-B", target.getReadCharset());

    Buffer text = new Buffer();
    text.getLines().add(new Line("plain"));
    text.setLrecl(5);
    target.adopt(text); // apre un file di testo normale
    assertTrue(target.isEdit());
    assertFalse(target.isFixedEdit());
    assertEquals(0, target.getFixedLrecl());
    assertEquals(5, target.getLrecl()); // ricalcolato dal testo
  }
}
