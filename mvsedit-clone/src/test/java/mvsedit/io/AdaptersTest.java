package mvsedit.io;

import mvsedit.charset.CharsetSelection;
import mvsedit.model.Buffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Load from bytes vs from a file: the bundled sample lives in the TEST
 *  resources and loads from the classpath with no path. */
public class AdaptersTest {
  @TempDir Path tmp;

  @Test public void sampleResourceIsOnTheClasspath() {
    assertNotNull(AdaptersTest.class.getResource("/sample.txt"));
  }

  @Test public void bundledSampleLoadsWithoutAPath() throws Exception {
    Buffer b = loadBundledSample();
    assertFalse(b.getLines().isEmpty());
    assertEquals("sample.txt", b.getDatasetName());
    assertFalse(b.isDirty());
  }

  @Test public void bytesLoadMatchesTheFileLoad() throws Exception {
    // loadBytes must make exactly the same auto-detect decision as load(Path)
    byte[] fb;
    try (InputStream in = AdaptersTest.class.getResourceAsStream("/sample.txt")) {
      fb = in.readAllBytes(); // the bundled sample is a screenshot transcription
    }
    Buffer viaFile = Adapters.load(writeTemp("sample.txt", fb), StandardCharsets.UTF_8);
    Buffer viaBytes = Adapters.loadBytes(fb, StandardCharsets.UTF_8, "sample.txt");
    assertEquals(viaFile.getLrecl(), viaBytes.getLrecl());
    assertEquals(viaFile.getDatasetName(), viaBytes.getDatasetName());
    assertEquals(viaFile.getLines().size(), viaBytes.getLines().size());
    for (int i = 0; i < viaFile.getLines().size(); i++)
      assertEquals(viaFile.getLines().get(i).getText(), viaBytes.getLines().get(i).getText());
  }

  @Test public void freeTextAlsoRoundTripsThroughBytes() throws Exception {
    byte[] raw = "prima riga\nseconda riga\n".getBytes(StandardCharsets.UTF_8);
    Path p = writeTemp("free.txt", raw);
    Buffer viaFile = Adapters.load(p, StandardCharsets.UTF_8);
    Buffer viaBytes = Adapters.loadBytes(raw, StandardCharsets.UTF_8, "free.txt");
    assertEquals(2, viaBytes.getLines().size());
    assertEquals(12, viaBytes.getLrecl()); // record width = longest line
    assertEquals(viaFile.getLines().get(0).getText(), viaBytes.getLines().get(0).getText());
  }

  private Path writeTemp(String name, byte[] data) throws Exception {
    Path p = tmp.resolve(name);
    Files.write(p, data);
    return p;
  }

  /**
   * The sample is test data (`src/test/resources/sample.txt`), not an app
   * resource: it loads like a file, but with no path, so SAVE asks where to
   * write.
   */
  private static Buffer loadBundledSample() throws Exception {
    try (InputStream in = AdaptersTest.class.getResourceAsStream("/sample.txt")) {
      assertNotNull(in, "sample.txt must be on the test classpath");
      return Adapters.loadBytes(in.readAllBytes(), CharsetSelection.fileCharset(), "sample.txt");
    }
  }
}
