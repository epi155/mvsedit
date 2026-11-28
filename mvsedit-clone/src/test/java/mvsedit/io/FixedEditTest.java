package mvsedit.io;

import mvsedit.model.Buffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Lettura EDIT a record fissi: testo logico senza padding, ultimo record corto. */
public class FixedEditTest {
  @TempDir Path dir;

  @Test public void readsLogicalTextWithoutTrailingZeros() throws Exception {
    Path f = dir.resolve("fixed.dat");
    Files.write(f, new byte[] {'A', 'B', 0, 0, 'C', 'D', 0, 0, 'E'});
    Buffer b = Adapters.loadFixedEdit(f, StandardCharsets.ISO_8859_1, 4);
    assertTrue(b.isFixedEdit());
    assertTrue(b.isFixedLrecl());
    assertFalse(b.isView());
    assertEquals(4, b.getLrecl());
    assertEquals(3, b.size());
    assertEquals("AB", b.text(0));
    assertEquals("CD", b.text(1));
    assertEquals("E", b.text(2)); // ultimo record corto, resta corto in memoria
    assertEquals(0x00, b.spaceByte());
    assertEquals(StandardCharsets.ISO_8859_1, b.viewCharset());
    assertArrayEquals(new byte[] {'A', 'B', 0, 0}, b.rowBytes(0));
    assertArrayEquals(new byte[] {'C', 'D', 0, 0}, b.rowBytes(1));
    assertArrayEquals(new byte[] {'E', 0, 0, 0}, b.rowBytes(2));
    assertFalse(b.isDirty());
  }

  @Test public void aRealZeroInTheMiddleStays() throws Exception {
    Path f = dir.resolve("fixed.dat");
    Files.write(f, new byte[] {'A', 0, 'B', 0});
    Buffer b = Adapters.loadFixedEdit(f, StandardCharsets.ISO_8859_1, 4);
    assertEquals("A\u0000B", b.text(0));
  }

  @Test public void emptyFileHasZeroRecords() throws Exception {
    Path f = dir.resolve("empty.dat");
    Files.write(f, new byte[0]);
    Buffer b = Adapters.loadFixedEdit(f, StandardCharsets.ISO_8859_1, 80);
    assertEquals(0, b.size());
    assertEquals(80, b.getLrecl());
  }

  @Test public void ebcdicOneToOneVariantRoundTrips() throws Exception {
    Charset cs = Charset.forName("IBM037-B");
    Path f = dir.resolve("fixed.ebc");
    byte[] r1 = "HELLO".getBytes(cs);
    byte[] r2 = "WORLD".getBytes(cs);
    byte[] data = new byte[12];
    System.arraycopy(r1, 0, data, 0, r1.length);
    System.arraycopy(r2, 0, data, 6, r2.length);
    Files.write(f, data);
    Buffer b = Adapters.loadFixedEdit(f, cs, 6);
    assertEquals(2, b.size());
    assertEquals("HELLO", b.text(0));
    assertEquals("WORLD", b.text(1));
    assertArrayEquals(data, concat(b.rowBytes(0), b.rowBytes(1)));
  }

  @Test public void typingPastTheRecordIsRefused() {
    Buffer b = new Buffer();
    b.setFixedLrecl(4);
    b.getLines().add(new mvsedit.model.Line("ABCD"));
    assertFalse(b.fitsRecord("ABCDE"));
    assertTrue(b.fitsRecord("ABCD"));
    assertNull(mvsedit.edit.GridTyping.type("ABCD", 4, 'E', false, b.getLrecl()));
  }

  @Test public void insertAndSplitKeepTheInvariant() {
    Buffer b = new Buffer();
    b.setFixedLrecl(6);
    b.getLines().add(new mvsedit.model.Line("ABCDEF"));
    mvsedit.prefix.PrefixEngine.Result r =
        new mvsedit.prefix.PrefixEngine().apply(b, java.util.Map.of(0, "TS"), 0, 2);
    assertTrue(r.ok, r.message);
    for (int i = 0; i < b.size(); i++)
      assertTrue(b.text(i).length() <= 6, "riga " + i + ": '" + b.text(i) + "'");
  }

  private static byte[] concat(byte[] a, byte[] b) {
    byte[] out = Arrays.copyOf(a, a.length + b.length);
    System.arraycopy(b, 0, out, a.length, b.length);
    return out;
  }
}
