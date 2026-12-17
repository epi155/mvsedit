package mvsedit.edit;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class ClipServiceTest {
  @TempDir Path dir;

  private ClipStore store;
  private final ClipTestContext ctx = new ClipTestContext("host", "self");
  private final ClipTestContext otherCtx = new ClipTestContext("host", "other");
  {
    ctx.known(otherCtx);
  }

  private ClipStore store() {
    if (store == null) store = new ClipStore(dir, ctx);
    return store;
  }

  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  private Map<Integer, String> marks(Object... kv) {
    Map<Integer, String> m = new HashMap<>();
    for (int i = 0; i < kv.length; i += 2) m.put((Integer) kv[i], (String) kv[i + 1]);
    return m;
  }

  private CutSpec cut(String... args) { return CutSpec.parse(List.of(args)); }
  private PasteSpec paste(String... args) { return PasteSpec.parse(List.of(args)); }

  // ---- CUT ----

  /** Buffer che conta le righe lette: il limite 8 MiB deve scattare presto. */
  private static final class CountingBuffer extends Buffer {
    int reads;
    @Override public String text(int row) { reads++; return super.text(row); }
  }

  @Test public void cutStopsAtTheLimitWithoutReadingTheWholeFile() {
    CountingBuffer b = new CountingBuffer();
    String big = "x".repeat(1_000_000);
    for (int i = 0; i < 20; i++) b.getLines().add(new Line(big));
    ClipService.Result r = ClipService.cut(b, cut(), marks(), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("8 MiB"), r.message);
    assertTrue(b.reads <= 10, "righe lette: " + b.reads + " (doveva fermarsi al limite)");
    assertFalse(store().exists("DEFAULT"));
  }

  @Test public void cutWholeFileWithoutMarks() {
    Buffer b = buf("A", "B", "C");
    ClipService.Result r = ClipService.cut(b, cut(), marks(), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "B", "C"), assertDoesNotThrow(() -> store().load("DEFAULT")));
    assertEquals(3, b.size());
  }

  @Test public void cutWholeFileKeepsExcludedRows() {
    Buffer b = buf("A", "B", "C");
    b.line(1).setExcluded(true);
    assertTrue(ClipService.cut(b, cut(), marks(), store()).ok);
    assertEquals(List.of("A", "B", "C"), assertDoesNotThrow(() -> store().load("DEFAULT")));
  }

  @Test public void cutRangeCopiesAndDoesNotMove() {
    Buffer b = buf("A", "B", "C", "D");
    ClipService.Result r = ClipService.cut(b, cut("2", "3", "RNG"), marks(), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("B", "C"), assertDoesNotThrow(() -> store().load("RNG")));
    assertEquals(4, b.size());
  }

  @Test public void cutMarksMoveOnlyTheSelectedRows() {
    Buffer b = buf("A", "B", "C", "D");
    ClipService.Result r = ClipService.cut(b, cut("MYBUF"), marks(1, "M2"), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("B", "C"), assertDoesNotThrow(() -> store().load("MYBUF")));
    assertEquals(List.of("A", "D"), List.of(b.text(0), b.text(1)));
  }

  @Test public void cutXOnlyCopiesExcludedRowsAndMovesOnlyThem() {
    Buffer b = buf("A", "B", "C");
    b.line(1).setExcluded(true);
    ClipService.Result r = ClipService.cut(b, cut("X", "XCLIP"), marks(0, "M3"), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("B"), assertDoesNotThrow(() -> store().load("XCLIP")));
    assertEquals(2, b.size());
    assertEquals("A", b.text(0));
    assertEquals("C", b.text(1));
  }

  @Test public void cutNxSkipsExcludedRows() {
    Buffer b = buf("A", "B", "C");
    b.line(1).setExcluded(true);
    assertTrue(ClipService.cut(b, cut("NX", "NXCLIP"), marks(), store()).ok);
    assertEquals(List.of("A", "C"), assertDoesNotThrow(() -> store().load("NXCLIP")));
  }

  @Test public void cutAppendAddsToTheClipboard() {
    assertTrue(ClipService.cut(buf("A"), cut("APP"), marks(), store()).ok);
    assertTrue(ClipService.cut(buf("B"), cut("APP", "APPEND"), marks(), store()).ok);
    assertEquals(List.of("A", "B"), assertDoesNotThrow(() -> store().load("APP")));
  }

  @Test public void cutAppendOnAnUnreadableClipboardIsAnError() throws Exception {
    java.nio.file.Files.write(dir.resolve("BAD.clip"),
        new byte[] {1, 2, 3, 4, 5});
    ClipService.Result r = ClipService.cut(buf("A"), cut("BAD", "APPEND"), marks(), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("not readable"), r.message);
  }

  @Test public void cutReplaceOverwritesAnUnreadableClipboard() throws Exception {
    java.nio.file.Files.write(dir.resolve("BAD.clip"),
        new byte[] {1, 2, 3, 4, 5});
    ClipService.Result r = ClipService.cut(buf("A"), cut("BAD", "REPLACE"), marks(), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A"), store().load("BAD"));
  }

  @Test public void cutDisplayIsNotSupported() {
    ClipService.Result r = ClipService.cut(buf("A"), cut("DISPLAY"), marks(), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("not supported"), r.message);
  }

  @Test public void cutOnEmptyFileIsNeutral() {
    ClipService.Result r = ClipService.cut(buf(), cut(), marks(), store());
    assertTrue(r.ok, r.message);
    assertEquals("No lines to cut", r.message);
  }

  @Test public void cutInvalidNameKeepsMarksOnError() {
    ClipService.Result r = ClipService.cut(buf("A"), cut("bad.name"), marks(0, "C"), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("Invalid buffer name"), r.message);
  }

  @Test public void cutUnknownLabelIsAnError() {
    ClipService.Result r = ClipService.cut(buf("A"), cut(".NOPE", ".ZLAST"), marks(), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("not found"), r.message);
  }

  @Test public void cutRangeOutOfBoundsIsAnError() {
    ClipService.Result r = ClipService.cut(buf("A"), cut("1", "99"), marks(), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("out of range"), r.message);
  }

  // ---- PASTE ----

  @Test public void pasteAtMarks() {
    assertTrue(ClipService.cut(buf("X"), cut("MYBUF"), marks(), store()).ok);
    Buffer b = buf("A", "B");
    ClipService.Result r = ClipService.paste(b, paste("MYBUF"), marks(0, "A"), store());
    assertTrue(r.ok, r.message);
    assertEquals(3, b.size());
    assertEquals("X", b.text(1));
    assertEquals(1, r.cursorRow);
  }

  @Test public void pasteAtTheTopOfDataMarkerTarget() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    Buffer b = buf("A", "B");
    // A on Top of Data folds to B on the -1 sentinel (before line 1)
    ClipService.Result r = ClipService.paste(b, paste("B"), marks(-1, "B"), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("X", "A", "B"), List.of(b.text(0), b.text(1), b.text(2)));
    assertEquals(0, r.cursorRow);
  }

  @Test public void pasteAtTheBottomOfDataMarkerTarget() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    Buffer b = buf("A", "B");
    // B on Bottom of Data folds to A on the size sentinel (after the last line)
    ClipService.Result r = ClipService.paste(b, paste("B"), marks(2, "A"), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "B", "X"), List.of(b.text(0), b.text(1), b.text(2)));
    assertEquals(2, r.cursorRow);
  }

  @Test public void pasteAfterLabel() {
    assertTrue(ClipService.cut(buf("X", "Y"), cut("MYBUF"), marks(), store()).ok);
    Buffer b = buf("A", "B");
    b.setLabel(1, "END");
    ClipService.Result r = ClipService.paste(b, paste("MYBUF", "AFTER", ".END"), marks(), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "B", "X", "Y"), List.of(b.text(0), b.text(1), b.text(2), b.text(3)));
    assertEquals(2, r.cursorRow);
  }

  @Test public void pasteBeforeLabel() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    Buffer b = buf("A", "B");
    b.setLabel(1, "SECOND");
    ClipService.Result r = ClipService.paste(b, paste("B", "BEFORE", ".SECOND"), marks(), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("A", "X", "B"), List.of(b.text(0), b.text(1), b.text(2)));
    assertEquals(1, r.cursorRow);
  }

  @Test public void pasteIntoAnEmptyFileNeedsNoLabel() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    Buffer b = buf();
    ClipService.Result r = ClipService.paste(b, paste("B"), marks(), store());
    assertTrue(r.ok, r.message);
    assertEquals("X", b.text(0));
    assertEquals(0, r.cursorRow);
  }

  @Test public void pasteIntoANonEmptyFileNeedsAMarkOrLabel() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    ClipService.Result r = ClipService.paste(buf("A"), paste("B"), marks(), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("AFTER/BEFORE"), r.message);
  }

  @Test public void aFileWithOneEmptyLineIsNotEmpty() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    ClipService.Result r = ClipService.paste(buf(""), paste("B"), marks(), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("AFTER/BEFORE"), r.message);
  }

  @Test public void pasteLabelAndMarksTogetherIsAnError() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    Buffer b = buf("A");
    ClipService.Result r = ClipService.paste(b, paste("B", "AFTER", ".ZLAST"), marks(0, "A"), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("not both"), r.message);
  }

  @Test public void pasteUnknownClipboardIsAnError() {
    ClipService.Result r = ClipService.paste(buf("A"), paste("NOPE"), marks(0, "A"), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("does not exist"), r.message);
  }

  @Test public void aLateJoinerCannotReadAnExistingClip() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    ClipStore late = new ClipStore(dir, otherCtx);
    ClipService.Result r = ClipService.paste(buf(), paste("B"), marks(), late);
    assertFalse(r.ok);
    assertTrue(r.message.contains("another session"), r.message);
  }

  @Test public void anAppendFromAWindowThatSeesTheNewInstanceReopensTheClip() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    ctx.live.add("other");
    assertTrue(ClipService.cut(buf("Y"), cut("B", "APPEND"), marks(), store()).ok);    ClipStore late = new ClipStore(dir, otherCtx);
    ClipService.Result r = ClipService.paste(buf(), paste("B"), marks(), late);
    assertTrue(r.ok, r.message);
  }

  @Test public void replaceOfAClipFromAnotherSessionNotesIt() {
    ClipStore other = new ClipStore(dir, otherCtx);
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), other).ok);
    ClipService.Result r = ClipService.cut(buf("Y"), cut("B"), marks(), store());
    assertTrue(r.ok, r.message);
    assertTrue(r.message.contains("not readable"), r.message);
  }

  @Test public void appendToAClipFromAnotherSessionIsAnError() {
    ClipStore other = new ClipStore(dir, otherCtx);
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), other).ok);
    ClipService.Result r = ClipService.cut(buf("Y"), cut("B", "APPEND"), marks(), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("REPLACE"), r.message);
  }

  @Test public void pasteAfterOnAnEmptyFileIsAnError() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    ClipService.Result r = ClipService.paste(buf(), paste("B", "AFTER", ".ZLAST"), marks(), store());
    assertFalse(r.ok);
    assertTrue(r.message.contains("not found"), r.message);
  }

  @Test public void pasteDeleteRemovesTheClipboard() {
    assertTrue(ClipService.cut(buf("X"), cut("B"), marks(), store()).ok);
    ClipService.Result r = ClipService.paste(buf(), paste("B", "DELETE"), marks(), store());
    assertTrue(r.ok, r.message);
    assertTrue(r.message.contains("deleted"), r.message);
    assertFalse(store().exists("B"));
  }

  @Test public void pasteFixedTruncatesInsertedRowsByCodePoint() {
    assertTrue(ClipService.cut(buf("ABCDE", "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00"),
        cut("B"), marks(), store()).ok);
    Buffer b = new Buffer();
    b.setFixedLrecl(3);
    ClipService.Result r = ClipService.paste(b, paste("B"), marks(), store());
    assertTrue(r.ok, r.message);
    assertEquals("ABC", b.text(0));
    assertEquals("\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00", b.text(1));
    assertTrue(r.message.contains("(2 truncated)"), r.message);
  }

  @Test public void fixedCutAndPasteKeepControlBytes() throws Exception {
    // A fixed record is bytes: 0x0A/0x0D/NUL are data and must not become spaces
    List<String> rows = List.of("AB\nCD", "EF\rGH", "IJ\\KL", "N\u0000UL");
    Buffer src = buf(rows.toArray(new String[0]));
    src.setFixedLrecl(8);
    ClipService.Result cut = ClipService.cut(src, cut("B"), marks(0, "CC", 3, "CC"), store());
    assertTrue(cut.ok, cut.message);
    assertEquals(rows, store().load("B"));

    Buffer dst = new Buffer();
    dst.setFixedLrecl(8);
    ClipService.Result paste = ClipService.paste(dst, paste("B"), marks(), store());
    assertTrue(paste.ok, paste.message);
    assertEquals(rows.size(), dst.size());
    for (int i = 0; i < rows.size(); i++) assertEquals(rows.get(i), dst.text(i));
  }

  // ---- LOCK ----

  @Test public void lockedCutWithMoveMarksOnlyCopies() {
    Buffer b = buf("A", "B", "C");
    b.setLocked(true);
    ClipService.Result r = ClipService.cut(b, cut("LOCK"), marks(1, "M1"), store());
    assertTrue(r.ok, r.message);
    assertEquals(List.of("B"), assertDoesNotThrow(() -> store().load("LOCK")));
    assertEquals(3, b.size(), "bloccato: M copia soltanto, le righe restano");
    assertEquals(List.of("A", "B", "C"), List.of(b.text(0), b.text(1), b.text(2)));
    assertTrue(b.isLocked());
  }

  @Test public void lockedPasteIsRefusedWithoutTouchingTheBuffer() {
    assertTrue(ClipService.cut(buf("X"), cut("LOCKP"), marks(), store()).ok);
    Buffer b = buf("A");
    b.setLocked(true);
    ClipService.Result r = ClipService.paste(b, paste("LOCKP", "AFTER", "1"), marks(), store());
    assertFalse(r.ok);
    assertEquals("Command not available while locked (read-only): PASTE", r.message);
    assertEquals(1, b.size());
    assertEquals("A", b.text(0));
    assertTrue(b.isLocked());
  }
}
