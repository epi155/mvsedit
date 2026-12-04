package mvsedit.diff;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DiffSourceTest {
  @TempDir Path dir;

  @Test public void aTextFileIsSplitOnBothTerminatorsAndTheLastNewlineAddsNoRow() throws Exception {
    Path p = dir.resolve("a.txt");
    Files.write(p, "one\r\ntwo\nthree\n".getBytes(StandardCharsets.UTF_8));
    DiffSource.Result r = DiffSource.read(p, StandardCharsets.UTF_8, 0);
    assertTrue(r.ok(), r.error);
    assertEquals(List.of("one", "two", "three"), r.lines);
  }

  @Test public void anEmptyFileHasNoRows() throws Exception {
    Path p = dir.resolve("empty.txt");
    Files.write(p, new byte[0]);
    DiffSource.Result r = DiffSource.read(p, StandardCharsets.UTF_8, 0);
    assertTrue(r.ok());
    assertTrue(r.lines.isEmpty());
  }

  @Test public void fixedRecordsAreSplitByLreclWithoutTrailingZeros() throws Exception {
    Path p = dir.resolve("fixed.dat");
    byte[] b = new byte[8];
    System.arraycopy("ABCD".getBytes(StandardCharsets.ISO_8859_1), 0, b, 0, 4);
    System.arraycopy("EFGH".getBytes(StandardCharsets.ISO_8859_1), 0, b, 4, 4);
    Files.write(p, b);
    DiffSource.Result r = DiffSource.read(p, StandardCharsets.ISO_8859_1, 4);
    assertTrue(r.ok());
    assertEquals(List.of("ABCD", "EFGH"), r.lines);
  }

  @Test public void aShortLastFixedRecordIsDecoded() throws Exception {
    Path p = dir.resolve("short.dat");
    Files.write(p, "ABC".getBytes(StandardCharsets.ISO_8859_1));
    DiffSource.Result r = DiffSource.read(p, StandardCharsets.ISO_8859_1, 4);
    assertTrue(r.ok());
    assertEquals(List.of("ABC"), r.lines);
  }

  @Test public void aMissingFileIsAnErrorNotAnException() {
    DiffSource.Result r = DiffSource.read(dir.resolve("nope.txt"), StandardCharsets.UTF_8, 0);
    assertFalse(r.ok());
    assertNotNull(r.error);
    assertFalse(r.tooLarge);
  }

  @Test public void theCharsetIsHonoured() throws Exception {
    Path p = dir.resolve("latin.txt");
    Files.write(p, "città".getBytes(StandardCharsets.ISO_8859_1));
    DiffSource.Result r = DiffSource.read(p, StandardCharsets.ISO_8859_1, 0);
    assertEquals(List.of("città"), r.lines);
  }

  @Test public void theEditorSideIsReadWithTheSameLimitsAsTheDiskSide() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("one"));
    b.getLines().add(new Line("two"));
    assertEquals(List.of("one", "two"), DiffSource.fromBuffer(b));
    assertEquals(List.of("one", "two"), DiffSource.fromBuffer(b, 10, 1000));
  }

  @Test public void tooManyRowsOnTheEditorSideAreRefusedBeforeMaterializing() {
    Buffer b = new Buffer();
    for (int i = 0; i < 10; i++) b.getLines().add(new Line("row " + i));
    assertNull(DiffSource.fromBuffer(b, 9, 1000));
    assertNotNull(DiffSource.fromBuffer(b, 10, 1000));
  }

  @Test public void aHugeEditorSideIsRefusedByCharacterBudget() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("x".repeat(400)));
    b.getLines().add(new Line("y".repeat(400)));
    assertNull(DiffSource.fromBuffer(b, 100, 500));
    assertEquals(2, DiffSource.fromBuffer(b, 100, 800).size());
  }

  @Test public void aNullBufferIsAnEmptySide() {
    assertEquals(List.of(), DiffSource.fromBuffer(null));
  }
}
