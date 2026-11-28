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

/** {@code NULLS ON/OFF}: a display-only session flag (no file changes). */
public class PrimaryNullsTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void togglesAndIsReportedInTheProfile() {
    Buffer b = buf("HELLO  ");
    PrimaryEngine e = new PrimaryEngine();
    PrimaryEngine.Outcome o = e.exec(b, "NULLS ON", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("NULLS ON", o.message);
    assertTrue(b.getProfile().nulls);
    assertTrue(e.exec(b, "PROFILE", 20, 72).message.contains("NULLS ON"));
    // a bare NULLS toggles back, exactly like CAPS
    assertEquals("NULLS OFF", e.exec(b, "NULLS", 20, 72).message);
    assertFalse(b.getProfile().nulls);
    assertFalse(b.isDirty(), "NULLS is display-only: it never dirties the file");
  }

  @Test public void nullsWorksInATextView(@TempDir Path tmp) throws Exception {
    Path file = tmp.resolve("view.txt");
    Files.write(file, "HELLO  \n".getBytes(StandardCharsets.ISO_8859_1));
    try (ViewSession view = ViewSession.startSync(file, StandardCharsets.ISO_8859_1)) {
      Buffer b = Buffer.view(view, "view.txt");
      PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "NULLS ON", 20, 72);
      assertTrue(o.ok, o.message);
      assertTrue(b.getProfile().nulls);
      assertFalse(b.isDirty());
    }
  }

  @Test public void aFixedRecordViewRefusesNullsOn(@TempDir Path tmp) throws Exception {
    Path file = tmp.resolve("fixed.dat");
    Files.write(file, "abcdefgh".getBytes(StandardCharsets.ISO_8859_1));
    try (ViewSession view = ViewSession.startFixed(file, StandardCharsets.ISO_8859_1, 4)) {
      Buffer b = Buffer.view(view, "fixed.dat");
      assertTrue(b.isFixedLrecl());
      PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "NULLS ON", 20, 72);
      assertFalse(o.ok, o.message);
      assertTrue(o.message.contains("padding is 0x00"), o.message);
      assertFalse(b.getProfile().nulls, "the flag must stay off");
      // NULLS OFF is harmless
      assertTrue(new PrimaryEngine().exec(b, "NULLS OFF", 20, 72).ok);
    }
  }
}
