package mvsedit.control;

import mvsedit.io.FileStamp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Il sensore porta un'impronta catturata dal worker: la decisione pero' si
 * prende sullo stato attuale del file, perche' un SAVE puo' essere avvenuto nel
 * frattempo.
 */
public class FreshDiskChangeTest {
  @TempDir Path dir;

  private Path file(String text) throws Exception {
    Path f = dir.resolve("data.txt");
    Files.writeString(f, text, StandardCharsets.UTF_8);
    return f;
  }

  @Test public void noBaseMeansNothingToPrompt() throws Exception {
    Path f = file("one\n");
    FileStamp stamp = FileStamp.capture(f);
    assertNull(EditController.freshDiskChange(null, null, f));
    assertNull(EditController.freshDiskChange(stamp, null, null));
  }

  @Test public void aStaleEventThatTheFileNoLongerConfirmsIsIgnored() throws Exception {
    Path f = file("one\n");
    FileStamp stamp = FileStamp.capture(f);
    // il sensore aveva visto un cambiamento, ma ora il file e' di nuovo quello noto
    // (es. l'utente ha ripristinato il contenuto, o l'evento e' del nostro SAVE)
    assertNull(EditController.freshDiskChange(stamp, null, f));
  }

  @Test public void aRealChangeIsReported() throws Exception {
    Path f = file("one\n");
    FileStamp stamp = FileStamp.capture(f);
    Files.writeString(f, "one changed\n", StandardCharsets.UTF_8);
    FileStamp fresh = EditController.freshDiskChange(stamp, null, f);
    assertNotNull(fresh);
    assertEquals("one changed\n".length(), fresh.size());
  }

  @Test public void aKeptVersionSilencesTheNextCheck() throws Exception {
    Path f = file("one\n");
    Files.writeString(f, "changed\n", StandardCharsets.UTF_8);
    FileStamp ignored = FileStamp.capture(f); // l'utente ha scelto Keep
    assertNull(EditController.freshDiskChange(FileStamp.missing(f), ignored, f));
  }

  @Test public void aDeletedFileIsReported() throws Exception {
    Path f = file("one\n");
    FileStamp stamp = FileStamp.capture(f);
    Files.delete(f);
    FileStamp fresh = EditController.freshDiskChange(stamp, null, f);
    assertNotNull(fresh);
    assertFalse(fresh.exists());
  }
}
