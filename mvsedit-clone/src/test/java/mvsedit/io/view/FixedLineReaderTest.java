package mvsedit.io.view;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Record a lunghezza fissa (--lrecl): una riga e' un blocco di {@code lrecl}
 * byte (spezzatura per passo byte, i terminatori di riga non contano), l'ultima
 * riga corta viene completata con il byte di spazio del charset e un file vuoto
 * ha zero righe. La posizione di una riga e' aritmetica, senza indice.
 */
public class FixedLineReaderTest {
  @TempDir Path dir;

  private static final Charset IBM037 = Charset.forName("IBM037");
  private static final Charset LATIN1 = StandardCharsets.ISO_8859_1;
  private static final Charset UTF8 = StandardCharsets.UTF_8;

  private Path write(String name, byte[] bytes) throws IOException {
    Path p = dir.resolve(name);
    Files.write(p, bytes);
    return p;
  }

  /** {@code n} byte che valgono {@code n % 251} (nessun terminatore di riga). */
  private static byte[] ramp(int n) {
    byte[] b = new byte[n];
    for (int i = 0; i < n; i++) b[i] = (byte) (i % 251);
    return b;
  }

  @Test public void recordsAreByteStepsNotLineBreaks() throws Exception {
    // 600 byte con 0x0A e 0x0D dentro: non sono a capo, sono byte del record
    byte[] data = ramp(600);
    data[3] = 0x0A;
    data[4] = 0x0D;
    try (FixedLineReader r = FixedLineReader.open(write("a.dat", data), LATIN1, 250)) {
      assertEquals(600, r.size());
      assertEquals(3, r.lineCount());            // ceil(600/250)
      assertEquals(250, r.maxLineBytes());
      assertEquals(250, r.lrecl());
      assertEquals(LATIN1, r.charset());
      assertEquals(0, r.lineStart(0));
      assertEquals(250, r.lineStart(1));
      assertEquals(500, r.lineStart(2));
      assertEquals(600, r.lineStart(3));
      assertArrayEquals(Arrays.copyOfRange(data, 0, 250), r.readLine(0).bytes);
      assertArrayEquals(Arrays.copyOfRange(data, 250, 500), r.readLine(1).bytes);
      assertEquals(0, r.readLine(0).lineNo);
      assertEquals(250, r.readLine(1).start);
      assertEquals(500, r.readLine(1).end);
      assertFalse(r.readLine(0).last);
      assertTrue(r.readLine(2).last);
      assertNull(r.readLine(3));
    }
  }

  @Test public void theLastShortRecordIsPaddedWithTheCharsetSpace() throws Exception {
    byte[] data = "ciao".getBytes(LATIN1); // 4 byte, lrecl 8
    try (FixedLineReader r = FixedLineReader.open(write("b.dat", data), LATIN1, 8)) {
      assertEquals(1, r.lineCount());
      RawLine line = r.readLine(0);
      assertEquals(8, line.bytes.length);
      assertArrayEquals(new byte[] {'c', 'i', 'a', 'o', ' ', ' ', ' ', ' '}, line.bytes);
      assertEquals(0, line.start);
      assertEquals(4, line.end);   // il padding non e' nel file
      assertTrue(line.last);
      // il prefisso corto non aggiunge padding oltre quanto chiesto
      assertEquals(2, r.readLinePrefix(0, 2).length);
      assertArrayEquals(new byte[] {'c', 'i'}, r.readLinePrefix(0, 2));
      // chiedendo piu' del record si ottiene il record intero, paddato
      assertEquals(8, r.readLinePrefix(0, 99).length);
    }
  }

  @Test public void ebcdicPaddingIsTheEbcdicSpace() throws Exception {
    // 'A' in IBM037 e' 0xC1; il padding deve essere 0x40, non 0x20
    byte[] data = new byte[] {(byte) 0xC1};
    try (FixedLineReader r = FixedLineReader.open(write("c.dat", data), IBM037, 4)) {
      assertArrayEquals(new byte[] {(byte) 0xC1, 0x40, 0x40, 0x40}, r.readLine(0).bytes);
      assertEquals(0x40, r.padByte() & 0xFF);
      assertEquals('A' + "   ", new String(r.readLine(0).bytes, IBM037));
    }
    assertEquals(0x40, FixedLineReader.spaceByte(IBM037) & 0xFF);
    assertEquals(0x20, FixedLineReader.spaceByte(LATIN1) & 0xFF);
    assertEquals(0x20, FixedLineReader.spaceByte(null) & 0xFF);
  }

  @Test public void anExactMultipleHasNoExtraRecord() throws Exception {
    try (FixedLineReader r = FixedLineReader.open(write("d.dat", ramp(500)), LATIN1, 250)) {
      assertEquals(2, r.lineCount());
      assertTrue(r.readLine(1).last);
      assertNull(r.readLine(2));
    }
  }

  @Test public void anEmptyFileHasZeroRecords() throws Exception {
    try (FixedLineReader r = FixedLineReader.open(write("e.dat", new byte[0]), LATIN1, 250)) {
      assertEquals(0, r.lineCount());
      assertEquals(0, r.size());
      assertNull(r.readLine(0));
      assertEquals(0, r.readLinePrefix(0, 10).length);
      assertNull(r.readNextLine(0));
      assertNull(r.readPrevLine(0));
    }
  }

  @Test public void readingBothWays() throws Exception {
    try (FixedLineReader r = FixedLineReader.open(write("f.dat", ramp(26)), LATIN1, 10)) {
      assertEquals(3, r.lineCount()); // 10 + 10 + 6
      assertEquals(0, r.readNextLine(0).lineNo);
      assertEquals(1, r.readNextLine(10).lineNo);
      assertEquals(2, r.readNextLine(20).lineNo);
      assertNull(r.readNextLine(26));
      assertEquals(1, r.readPrevLine(20).lineNo);
      assertEquals(0, r.readPrevLine(10).lineNo);
      assertNull(r.readPrevLine(0));
      assertEquals(25, r.readPrevLine(26).bytes[5]);
      // l'ultimo record e' corto nel file (end = 26) ma la riga e' paddata
      assertEquals(10, r.readNextLine(20).bytes.length);
      assertEquals(26, r.readNextLine(20).end);
      assertEquals(0x20, r.readNextLine(20).bytes[9] & 0xFF);
    }
  }

  @Test public void ebcdicAliasBytesKeepTheirValue() throws Exception {
    // 0x15 e 0x25 decodificano entrambi a U+000A: il carattere non basta a
    // ricostruire il byte (l'encoder restituisce sempre 0x15), i RawLine no
    byte[] data = new byte[4];
    Arrays.fill(data, (byte) 0x40);
    data[0] = (byte) 0xC8;
    data[1] = 0x25;
    data[2] = 0x00;
    try (FixedLineReader r = FixedLineReader.open(write("g.dat", data), IBM037, 4)) {
      assertArrayEquals(data, r.readLine(0).bytes);
      assertEquals(0x25, r.readLine(0).bytes[1] & 0xFF);
      String text = new String(r.readLine(0).bytes, IBM037);
      assertEquals(0x0A, text.charAt(1));
      assertEquals(0x15, text.getBytes(IBM037)[1] & 0xFF); // byte perso
      // 0x15 invece torna: la codifica canonica di U+000A e' 0x15
      byte[] nl = new byte[] {0x15, 0x40, 0x40, 0x40};
      assertEquals(0x15, new String(nl, IBM037).getBytes(IBM037)[0] & 0xFF);
    }
  }

  @Test public void aNonPositiveLreclIsRefused() throws Exception {
    Path p = write("h.dat", ramp(4));
    assertThrows(IllegalArgumentException.class, () -> FixedLineReader.open(p, LATIN1, 0));
    assertThrows(IllegalArgumentException.class, () -> FixedLineReader.open(p, LATIN1, -1));
  }

  @Test public void aMultibyteCharsetIsRefused() throws Exception {
    Path p = write("i.dat", ramp(4));
    IllegalArgumentException e =
        assertThrows(IllegalArgumentException.class, () -> FixedLineReader.open(p, UTF8, 4));
    assertTrue(e.getMessage().contains("single-byte"), e.getMessage());
  }
}
