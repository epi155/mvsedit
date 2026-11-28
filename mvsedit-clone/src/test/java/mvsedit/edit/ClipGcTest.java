package mvsedit.edit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ClipGcTest {
  @TempDir Path dir;

  @Test public void deadRecipientsAreRemovedAliveRecipientsAreKept() throws Exception {
    ClipTestContext self = new ClipTestContext("host", "self");
    ClipTestContext dead = new ClipTestContext("host", "dead");
    ClipStore s = new ClipStore(dir, self);
    s.save("KEEP", List.of("a"));
    new ClipStore(dir, dead).save("DEAD", List.of("b"));
    int removed = ClipGc.collect(s, List.of("self"), "host");
    assertEquals(1, removed);
    assertTrue(s.exists("KEEP"));
    assertFalse(s.exists("DEAD"));
  }

  @Test public void clipWithNoRecipientsIsRemoved() throws Exception {
    ClipStore noCtx = new ClipStore(dir);
    noCtx.save("NOBODY", List.of("a"));
    assertEquals(1, ClipGc.collect(noCtx, List.of("self"), "host"));
    assertFalse(noCtx.exists("NOBODY"));
  }

  @Test public void clipsFromAnotherHostAreNotTouched() throws Exception {
    ClipTestContext other = new ClipTestContext("otherhost", "dead");
    ClipStore s = new ClipStore(dir, other);
    s.save("REMOTE", List.of("a"));
    assertEquals(0, ClipGc.collect(s, List.of("self"), "host"));
    assertTrue(s.exists("REMOTE"));
  }

  @Test public void legacyClipsAreRemoved() throws Exception {
    java.nio.file.Files.write(dir.resolve("OLD.clip"),
        "ISRCLIP 1\nold\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    ClipStore s = new ClipStore(dir);
    assertEquals(1, ClipGc.collect(s, List.of("self"), "host"));
    assertFalse(s.exists("OLD"));
  }

  @Test public void emptyDirectoryIsAQuietNoOp() {
    ClipStore s = new ClipStore(dir);
    assertEquals(0, ClipGc.collect(s, List.of("self"), "host"));
  }
}
