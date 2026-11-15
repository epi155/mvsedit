package mvsedit.edit;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

public class ClipStoreTest {
  @TempDir Path dir;

  @Test public void roundTripKeepsTrailingBlankLine() throws Exception {
    ClipStore s = new ClipStore(dir);
    s.save("BUF", List.of("one", "", "three"));
    assertEquals(List.of("one", "", "three"), s.load("BUF"));
  }

  @Test public void missingBufferIsEmpty() throws Exception {
    ClipStore s = new ClipStore(dir);
    assertTrue(s.load("NOPE").isEmpty());
    assertFalse(s.exists("NOPE"));
  }

  @Test public void defaultNameWhenBlank() {
    assertEquals("DEFAULT", ClipStore.normalize(""));
    assertEquals("DEFAULT", ClipStore.normalize("  "));
    assertEquals("BUF", ClipStore.normalize(" buf "));
  }

  @Test public void validNames() {
    assertTrue(ClipStore.valid("A"));
    assertTrue(ClipStore.valid("my.buf-1"));
    assertFalse(ClipStore.valid("a/b"));
    assertFalse(ClipStore.valid("a\\b"));
    assertFalse(ClipStore.valid("x".repeat(33)));
  }

  @Test public void invalidNameRejected() {
    ClipStore s = new ClipStore(dir);
    assertThrows(IllegalArgumentException.class, () -> s.save("../evil", List.of("x")));
  }

  @Test public void overwrite() throws Exception {
    ClipStore s = new ClipStore(dir);
    s.save("B", List.of("a", "b"));
    s.save("B", List.of("c"));
    assertEquals(List.of("c"), s.load("B"));
  }

  @Test public void defaultNameWhenOmitted() throws Exception {
    ClipStore s = new ClipStore(dir);
    s.save(ClipStore.normalize(""), List.of("x"));
    assertTrue(s.exists("DEFAULT"));
    assertEquals(List.of("x"), s.load("DEFAULT"));
  }

  @Test public void sharedAcrossInstances() throws Exception {
    // mimics two windows (separate JVMs) sharing the same clip directory
    ClipStore writer = new ClipStore(dir);
    ClipStore reader = new ClipStore(dir);
    writer.save("SHARED", List.of("hello"));
    assertEquals(List.of("hello"), reader.load("SHARED"));
  }
}
