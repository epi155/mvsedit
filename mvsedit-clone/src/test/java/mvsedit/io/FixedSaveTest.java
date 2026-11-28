package mvsedit.io;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Salvataggio binario fixed: padding 0x00, nessun terminatore, round-trip. */
public class FixedSaveTest {
  @TempDir Path dir;

  private static Buffer fixed(int lrecl, String... lines) {
    Buffer b = new Buffer();
    b.setFixedLrecl(lrecl);
    b.setReadCharset("ISO-8859-1");
    for (String s : lines) b.getLines().add(new Line(s));
    b.setDirty(true);
    return b;
  }

  @Test public void padsToLreclWithoutNewlines() throws Exception {
    Path f = dir.resolve("out.dat");
    Buffer b = fixed(5, "ABC");
    new FixedRecordAdapter(StandardCharsets.ISO_8859_1, 5).save(b, f);
    byte[] got = Files.readAllBytes(f);
    assertArrayEquals(new byte[] {'A', 'B', 'C', 0, 0}, got);
    assertFalse(b.isDirty());
    assertSame(Files.size(f), 5L);
  }

  @Test public void everyByteRoundTrips() throws Exception {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 256; i++) sb.append((char) i);
    Buffer b = fixed(257, sb.toString());
    Path f = dir.resolve("all.dat");
    new FixedRecordAdapter(StandardCharsets.ISO_8859_1, 257).save(b, f);
    byte[] got = Files.readAllBytes(f);
    assertEquals(257, got.length);
    for (int i = 0; i < 256; i++) assertEquals(i, got[i] & 0xFF, "byte " + i);
    assertEquals(0, got[256]);

    Buffer back = Adapters.loadFixedEdit(f, StandardCharsets.ISO_8859_1, 257);
    assertEquals(1, back.size());
    assertEquals(256, back.text(0).length());
    for (int i = 0; i < 256; i++) assertEquals((char) i, back.text(0).charAt(i));
  }

  @Test public void lineFeedInsideTheTextIsDataNotATerminator() throws Exception {
    Path f = dir.resolve("lf.dat");
    Buffer b = fixed(4, "A\nB");
    new FixedRecordAdapter(StandardCharsets.ISO_8859_1, 4).save(b, f);
    byte[] got = Files.readAllBytes(f);
    assertEquals(4, got.length);
    assertArrayEquals(new byte[] {'A', '\n', 'B', 0}, got);
  }

  @Test public void saveAsOfAFixedBufferStaysBinary() throws Exception {
    Path a = dir.resolve("a.dat");
    Path b = dir.resolve("b.dat");
    Buffer buf = fixed(3, "XY");
    FixedRecordAdapter ad = new FixedRecordAdapter(StandardCharsets.ISO_8859_1, 3);
    ad.save(buf, a);
    ad.save(buf, b);
    assertArrayEquals(Files.readAllBytes(a), Files.readAllBytes(b));
    assertEquals(3, Files.size(b));
  }

  @Test public void unmappableCharacterIsAnExplicitError() {
    Buffer b = fixed(4, "\u20AC"); // euro, non in ISO-8859-1
    assertThrows(IOException.class, () ->
        new FixedRecordAdapter(StandardCharsets.ISO_8859_1, 4).save(b, dir.resolve("e.dat")));
    assertTrue(b.isDirty(), "un salvataggio fallito non deve pulire il dirty");
  }

  @Test public void anEmptyBufferWritesZeroRecords() throws Exception {
    Path f = dir.resolve("empty.dat");
    Buffer b = fixed(4);
    new FixedRecordAdapter(StandardCharsets.ISO_8859_1, 4).save(b, f);
    assertEquals(0, Files.size(f));
  }
}
