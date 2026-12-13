package mvsedit.edit;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** CREATE/REPLACE: selezione (range/marche/tutto) e scrittura atomica. */
public class CreateServiceTest {
  @TempDir Path dir;

  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  private CreateSpec spec(String... a) { return CreateSpec.parse(List.of(a)); }

  private Map<Integer, String> marks(Object... kv) {
    Map<Integer, String> m = new HashMap<>();
    for (int i = 0; i < kv.length; i += 2) m.put((Integer) kv[i], (String) kv[i + 1]);
    return m;
  }

  // ---- selezione ----

  @Test public void aRangeSelectsTheInclusiveRows() {
    Buffer b = buf("A", "B", "C", "D");
    CreateService.Selection s = CreateService.select(b, spec("2", "3"), marks(), "CREATE");
    assertTrue(s.ok, s.error);
    assertEquals(List.of(1, 2), s.rows);
    assertFalse(s.move);
    assertFalse(s.wholeFile);
  }

  @Test public void labelsResolveToTheirRows() {
    Buffer b = buf("A", "B", "C");
    b.setLabel(0, "TOP");
    b.setLabel(2, "BOT");
    CreateService.Selection s = CreateService.select(b,
        spec(".TOP", ".ZLAST"), marks(), "CREATE");
    assertTrue(s.ok, s.error);
    assertEquals(List.of(0, 1, 2), s.rows);
  }

  @Test public void cMarksSelectTheBlockAndMAsksForAMove() {
    Buffer b = buf("A", "B", "C", "D");
    CreateService.Selection copy = CreateService.select(b,
        spec(), marks(1, "CC", 2, "CC"), "CREATE");
    assertTrue(copy.ok, copy.error);
    assertEquals(List.of(1, 2), copy.rows);
    assertFalse(copy.move);

    CreateService.Selection move = CreateService.select(b,
        spec(), marks(1, "MM", 2, "MM"), "REPLACE");
    assertTrue(move.ok, move.error);
    assertEquals(List.of(1, 2), move.rows);
    assertTrue(move.move);
  }

  @Test public void noSelectionMeansTheWholeBuffer() {
    Buffer b = buf("A", "B", "C");
    CreateService.Selection s = CreateService.select(b, spec(), marks(), "CREATE");
    assertTrue(s.ok, s.error);
    assertEquals(List.of(0, 1, 2), s.rows);
    assertTrue(s.wholeFile);
  }

  @Test public void rangeAndMarksTogetherAreAnError() {
    Buffer b = buf("A", "B", "C");
    CreateService.Selection s = CreateService.select(b,
        spec("1", "2"), marks(0, "C"), "CREATE");
    assertFalse(s.ok);
    assertTrue(s.error.contains("not both"), s.error);
  }

  @Test public void aBadRangeIsAnError() {
    Buffer b = buf("A", "B");
    assertFalse(CreateService.select(b, spec("2", "1"), marks(), "CREATE").ok);
    assertFalse(CreateService.select(b, spec("1", "9"), marks(), "CREATE").ok);
    assertFalse(CreateService.select(b, spec(".NOPE", "1"), marks(), "CREATE").ok);
  }

  @Test public void onlyCMarksAreAccepted() {
    Buffer b = buf("A", "B");
    CreateService.Selection s = CreateService.select(b, spec(), marks(0, "X"), "CREATE");
    assertFalse(s.ok);
    assertTrue(s.error.startsWith("CREATE"), s.error);
    assertTrue(s.error.contains("C/CC/M/MM"), s.error);
  }

  // ---- scrittura testo ----

  @Test public void createWritesTheLines() throws Exception {
    Path p = dir.resolve("out.txt");
    CreateService.write(p, false, List.of("one", "two"),
        StandardCharsets.UTF_8, null, 0);
    assertEquals("one\ntwo\n", Files.readString(p, StandardCharsets.UTF_8));
  }

  @Test public void createFailsWhenTheTargetExists() throws Exception {
    Path p = dir.resolve("out.txt");
    Files.writeString(p, "old");
    assertThrows(java.nio.file.FileAlreadyExistsException.class,
        () -> CreateService.write(p, false, List.of("new"),
            StandardCharsets.UTF_8, null, 0));
    assertEquals("old", Files.readString(p));
  }

  @Test public void replaceOverwritesAnExistingFile() throws Exception {
    Path p = dir.resolve("out.txt");
    Files.writeString(p, "old");
    CreateService.write(p, true, List.of("new"), StandardCharsets.UTF_8, null, 0);
    assertEquals("new\n", Files.readString(p));
  }

  @Test public void replaceCreatesAMissingFile() throws Exception {
    Path p = dir.resolve("sub").resolve("new.txt");
    Files.createDirectories(p.getParent());
    CreateService.write(p, true, List.of("new"), StandardCharsets.UTF_8, null, 0);
    assertEquals("new\n", Files.readString(p));
  }

  @Test public void theCharsetIsUsedForWriting() throws Exception {
    Path p = dir.resolve("latin.txt");
    CreateService.write(p, false, List.of("caffè"),
        StandardCharsets.ISO_8859_1, null, 0);
    assertArrayEquals("caffè\n".getBytes(StandardCharsets.ISO_8859_1),
        Files.readAllBytes(p));
  }

  @Test public void anUnmappableCharacterLeavesTheTargetUntouched() throws Exception {
    Path p = dir.resolve("latin.txt");
    Files.writeString(p, "old");
    java.io.IOException ex = assertThrows(java.io.IOException.class,
        () -> CreateService.write(p, true, List.of("€"),
            StandardCharsets.ISO_8859_1, null, 0));
    assertTrue(ex.getMessage().contains("not representable"), ex.getMessage());
    assertEquals("old", Files.readString(p));
  }

  @Test public void writeAcceptsAStreamingIterableWithItsCount() throws Exception {
    Path p = dir.resolve("stream.txt");
    CreateService.write(p, false, List.of("one", "two"), 2,
        StandardCharsets.UTF_8, null, 0);
    assertEquals("one\ntwo\n", Files.readString(p));
  }

  // ---- record fissi ----

  @Test public void fixedRecordsArePaddedToLrecl() throws Exception {
    Path p = dir.resolve("fixed.dat");
    CreateService.write(p, false, List.of("AB", "C"),
        StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1, 4);
    assertArrayEquals(new byte[] { 'A', 'B', 0, 0, 'C', 0, 0, 0 },
        Files.readAllBytes(p));
  }

  @Test public void aTooLongFixedRecordFailsAndLeavesTheTargetUntouched() throws Exception {
    Path p = dir.resolve("fixed.dat");
    Files.writeString(p, "old");
    Path before = p;
    java.io.IOException ex = assertThrows(java.io.IOException.class,
        () -> CreateService.write(p, true, List.of("TOOLONG"),
            StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1, 4));
    assertTrue(ex.getMessage().contains("LRECL"), ex.getMessage());
    assertEquals("old", Files.readString(before));
  }

  @Test public void anEmptySelectionWritesAnEmptyTextFile() throws Exception {
    Path p = dir.resolve("empty.txt");
    CreateService.write(p, false, List.of(), StandardCharsets.UTF_8, null, 0);
    assertEquals(0, Files.size(p));
  }

  // ---- legame del tab ----

  @Test public void aWholeWriteBindsATabWithoutAFile() {
    Buffer b = buf("A", "B");
    CreateService.Selection s = CreateService.select(b, spec(), marks(), "CREATE");
    assertTrue(s.wholeFile);
    assertTrue(CreateService.bindsTab(null, s));
  }

  @Test public void aTabThatAlreadyHasAFileIsNeverRebound() {
    Buffer b = buf("A", "B");
    CreateService.Selection s = CreateService.select(b, spec(), marks(), "CREATE");
    assertFalse(CreateService.bindsTab(dir.resolve("current.txt"), s));
  }

  @Test public void aPartialSelectionDoesNotBind() {
    Buffer b = buf("A", "B", "C");
    assertFalse(CreateService.bindsTab(null,
        CreateService.select(b, spec("2", "3"), marks(), "CREATE")));
    assertFalse(CreateService.bindsTab(null,
        CreateService.select(b, spec(), marks(1, "C"), "CREATE")));
    assertFalse(CreateService.bindsTab(null,
        CreateService.select(b, spec(), marks(0, "M"), "CREATE")));
  }

  @Test public void anEmptyBufferWrittenWholeBinds() {
    Buffer b = new Buffer();
    CreateService.Selection s = CreateService.select(b, spec(), marks(), "CREATE");
    assertTrue(s.wholeFile);
    assertTrue(CreateService.bindsTab(null, s));
  }

  @Test public void bindsTabNeedsASelection() {
    assertFalse(CreateService.bindsTab(null, null));
  }

  @Test public void theDatasetNameIsTheFileName() {
    assertEquals("foo.txt", CreateService.datasetName(dir.resolve("foo.txt")));
    assertEquals("foo.txt", CreateService.datasetName(Path.of("foo.txt")));
  }

  @Test public void aRootHasItsFullPathAsName() {
    Path root = dir.getRoot(); // "/" su POSIX: getFileName() e' null
    assertEquals(root.toString(), CreateService.datasetName(root));
  }

  @Test public void aNullTargetHasNoName() {
    assertNull(CreateService.datasetName(null));
  }
}
