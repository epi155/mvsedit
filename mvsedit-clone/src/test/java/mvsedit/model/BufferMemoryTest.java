package mvsedit.model;

import mvsedit.io.view.ViewSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Stima della memoria di un buffer per il budget condiviso dei tab. */
public class BufferMemoryTest {
  private static final long MB = 1024 * 1024;

  @Test public void emptyBufferHasNoTextCost() {
    assertEquals(0, new Buffer().memoryBytes());
  }

  @Test public void textAndLinesIncreaseTheEstimate() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("abc"));
    long one = b.memoryBytes();
    assertTrue(one >= 2L * 3, "testo UTF-16 contato");
    b.getLines().add(new Line("0123456789"));
    assertTrue(b.memoryBytes() > one, "piu' righe, piu' memoria");
  }

  @Test public void undoHistoryCountsInTheEstimate() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("abc"));
    b.snapshot();
    b.setText(0, "0123456789");
    assertTrue(b.undoBytes() > 0);
    assertEquals(64 + 2L * 10 + b.undoBytes(), b.memoryBytes(),
        "testo piu' pre-immagini undo");
  }

  @Test public void viewBufferReportsItsCacheBudget(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("v.txt");
    Files.write(f, "a\nb\n".getBytes(StandardCharsets.UTF_8));
    ViewSession s = ViewSession.startSync(f, StandardCharsets.UTF_8, 8 * MB);
    try {
      Buffer b = Buffer.view(s, "v.txt");
      assertEquals(s.memoryBytes(), b.memoryBytes());
      assertEquals(8 * MB, b.memoryBytes());
    } finally {
      s.close();
    }
  }
}
