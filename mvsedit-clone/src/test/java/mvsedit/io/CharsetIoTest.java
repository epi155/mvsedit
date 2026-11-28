package mvsedit.io;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Charset File: which encoding a file is read with, the UTF-8 fallback, and what is written. */
public class CharsetIoTest {
  private static Path temp(String prefix) throws Exception {
    Path p = Files.createTempFile(prefix, ".cbl");
    p.toFile().deleteOnExit();
    return p;
  }
  private static int indexOf(byte[] b, int... seq) {
    outer: for (int i = 0; i + seq.length <= b.length; i++) {
      for (int k = 0; k < seq.length; k++) if ((b[i + k] & 0xFF) != seq[k]) continue outer;
      return i;
    }
    return -1;
  }

  @Test public void validUtf8StaysUtf8() throws Exception {
    Path p = temp("utf8");
    Files.write(p, "       MOVE 'caffè' TO X.\n".getBytes(StandardCharsets.UTF_8));
    assertEquals(StandardCharsets.UTF_8, Adapters.resolveCharset(p, StandardCharsets.UTF_8));
    Buffer b = Adapters.load(p, StandardCharsets.UTF_8);
    assertEquals("UTF-8", b.getReadCharset());
    assertTrue(b.line(0).getText().contains("caffè"), b.line(0).getText());
  }

  @Test public void invalidUtf8FallsBackToLatin1InsteadOfFailing() throws Exception {
    // a legacy ISO-8859-1 file must open (it used to end up as an empty buffer)
    Path p = temp("latin1");
    Files.write(p, "       MOVE 'caffè' TO X.\n".getBytes(StandardCharsets.ISO_8859_1));
    assertEquals(StandardCharsets.ISO_8859_1, Adapters.resolveCharset(p, StandardCharsets.UTF_8));
    Buffer b = Adapters.load(p, StandardCharsets.UTF_8);
    assertEquals("ISO-8859-1", b.getReadCharset()); // the tag shows what really happened
    assertTrue(b.line(0).getText().contains("caffè"), b.line(0).getText());
    // the fallback is one-way: asking for Latin-8859-1 means Latin-1, no guessing
    assertEquals(StandardCharsets.ISO_8859_1, Adapters.resolveCharset(p, StandardCharsets.ISO_8859_1));
    Buffer c = Adapters.load(p, StandardCharsets.ISO_8859_1);
    assertEquals("ISO-8859-1", c.getReadCharset());
  }

  @Test public void resolveValidatesTheWholeFileInStreaming() throws Exception {
    // UTF-8 valido per 2 MB e un solo byte non valido in fondo: il fallback
    // deve scattare (la validazione non si ferma al primo buffer)
    byte[] big = new byte[2 * 1024 * 1024 + 1];
    java.util.Arrays.fill(big, (byte) 'a');
    big[big.length - 1] = (byte) 0xE8; // 0xE8 da solo non è UTF-8 valido
    java.nio.file.Path p = temp("late-bad");
    java.nio.file.Files.write(p, big);
    assertEquals(StandardCharsets.ISO_8859_1, Adapters.resolveCharset(p, StandardCharsets.UTF_8));
    java.util.Arrays.fill(big, (byte) 'b'); // tutto ASCII: resta UTF-8
    java.nio.file.Path q = temp("late-ok");
    java.nio.file.Files.write(q, big);
    assertEquals(StandardCharsets.UTF_8, Adapters.resolveCharset(q, StandardCharsets.UTF_8));
    // un file assente non fa esplodere il resolve: resta il charset preferito
    assertEquals(StandardCharsets.UTF_8,
        Adapters.resolveCharset(dirMissing().resolve("nope.txt"), StandardCharsets.UTF_8));
  }

  private java.nio.file.Path dirMissing() throws Exception {
    return java.nio.file.Files.createTempDirectory("mvsedit-missing");
  }

  @Test public void resolveKeepsAnExplicitNonUtf8Choice() throws Exception {
    Path p = temp("explicit");
    Files.write(p, "plain ascii\n".getBytes(StandardCharsets.UTF_8));
    assertEquals(StandardCharsets.ISO_8859_1, Adapters.resolveCharset(p, StandardCharsets.ISO_8859_1));
    assertEquals(StandardCharsets.UTF_8, Adapters.resolveCharset(p, StandardCharsets.UTF_8));
  }

  @Test public void freeTextSaveWritesTheChosenEncoding() throws Exception {
    Buffer b = new Buffer();
    b.getLines().add(new Line("MOVE 'caffè'"));
    Path q = temp("out-lat");
    new FreeTextAdapter(StandardCharsets.ISO_8859_1).save(b, q);
    byte[] raw = Files.readAllBytes(q);
    assertEquals("ISO-8859-1", b.getReadCharset()); // the file on disk is now Latin-1
    assertTrue(indexOf(raw, 0xC3, 0xA8) < 0, "Latin-1 writes a single byte");
    assertEquals(0xE8, raw[raw.length - 3] & 0xFF); // "MOVE 'caffè'\n": è sits 3 bytes from the end
    Path r = temp("out-lat2");
    new FreeTextAdapter(StandardCharsets.ISO_8859_1).save(b, r);
    Buffer back = new FreeTextAdapter(StandardCharsets.ISO_8859_1).load(r);
    assertEquals("MOVE 'caffè'", back.line(0).getText());
  }

  @Test public void saveWritesUtf8WhenThatIsTheSetting() throws Exception {
    Buffer b = new Buffer();
    b.getLines().add(new Line("MOVE 'caffè'"));
    Path q = temp("out-utf");
    new FreeTextAdapter(StandardCharsets.UTF_8).save(b, q);
    byte[] raw = Files.readAllBytes(q);
    assertEquals("UTF-8", b.getReadCharset());
    assertTrue(indexOf(raw, 0xC3, 0xA8) >= 0, "UTF-8 writes two bytes for è");
    Buffer back = new FreeTextAdapter(StandardCharsets.UTF_8).load(q);
    assertTrue(back.line(0).getText().contains("caffè"), back.line(0).getText());
  }

  @Test public void loadTagsTheReadCharset() throws Exception {
    Path p = temp("tag");
    Files.write(p, "000001       IDENTIFICATION DIVISION.\n".getBytes(StandardCharsets.UTF_8));
    Buffer b = new FreeTextAdapter(StandardCharsets.UTF_8).load(p);
    assertEquals("UTF-8", b.getReadCharset());
    assertTrue(b.line(0).getText().contains("IDENTIFICATION"));
    assertEquals("UTF-8", new Buffer().getReadCharset()); // untouched buffer: the Save default
  }

  @Test public void everyAdaptersCharsetRoundTrips() throws Exception {
    for (Charset cs : new Charset[] { StandardCharsets.ISO_8859_1, StandardCharsets.UTF_8 }) {
      Buffer b = new Buffer();
      b.getLines().add(new Line("caffè"));
      Path q = temp("rt-" + cs.name());
      new FreeTextAdapter(cs).save(b, q);
      Buffer back = new FreeTextAdapter(cs).load(q);
      assertEquals("caffè", back.line(0).getText(), cs.name());
      assertEquals(cs.name(), back.getReadCharset());
    }
  }
}
