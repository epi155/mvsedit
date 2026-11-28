package mvsedit.io.view;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lettura a accesso casuale contro il riferimento: {@code Files.readAllLines}
 * (stesse regole di {@code BufferedReader.readLine}: LF, CRLF, CR isolato).
 * Fuzz su file casuali con finestra e indice volutamente minuscoli.
 */
public class FileLineReaderTest {
  @TempDir Path dir;

  private static final Charset UTF8 = StandardCharsets.UTF_8;
  private static final Charset LATIN1 = StandardCharsets.ISO_8859_1;

  // ---- casi puntuali -------------------------------------------------------

  @Test public void emptyFileHasNoLines() throws Exception {
    Path p = write("empty.txt", "");
    checkAll(p, UTF8);
    try (FileLineReader r = FileLineReader.open(p, UTF8)) {
      assertEquals(0, r.lineCount());
      assertNull(r.readLine(0));
      assertNull(r.readNextLine(0));
      assertNull(r.readPrevLine(0));
      assertNull(r.readPrevLine(r.size()));
    }
  }

  @Test public void singleEmptyLine() throws Exception {
    Path p = write("nl.txt", "\n");
    checkAll(p, UTF8);
  }

  @Test public void noTrailingTerminator() throws Exception {
    Path p = write("last.txt", "a\nb\nc");
    checkAll(p, UTF8);
    List<String> l = lines(p, UTF8);
    assertEquals(List.of("a", "b", "c"), l);
  }

  @Test public void crlfAndLoneCr() throws Exception {
    Path p = write("mixed.txt", "a\r\nb\rc\n\r\nd\r\r");
    checkAll(p, UTF8);
    assertEquals(List.of("a", "b", "c", "", "d", ""), lines(p, UTF8));
  }

  @Test public void veryLongLineBeyondTheWindow() throws Exception {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 300_000; i++) sb.append((char) ('a' + i % 26));
    sb.append('\n').append("tail");
    Path p = write("long.txt", sb.toString());
    checkAll(p, LATIN1);
    try (FileLineReader r = FileLineReader.open(p, LATIN1, 1024, 8, 4096)) {
      assertEquals(300_000, r.maxLineBytes());
      assertEquals(300_000, r.readLine(0).length());
    }
  }

  @Test public void crlfSplitAcrossTheReadWindow() throws Exception {
    // il CR cade esattamente sull'ultimo byte della finestra
    String prefix = "x".repeat(63);
    Path p = write("split.txt", prefix + "\r\ny\r\nz");
    for (int w : new int[] {64, 16, 1}) checkAll(p, UTF8, 1_000_000, 100, w);
    assertEquals(List.of(prefix, "y", "z"), lines(p, UTF8));
  }

  @Test public void utf8MultibyteCharactersKeepTheirBytes() throws Exception {
    Path p = write("acc.txt", "città\n€uro\n𝄞 fine\n\n");
    checkAll(p, UTF8);
    try (FileLineReader r = FileLineReader.open(p, UTF8, 1, 1, 1)) {
      assertEquals(4, r.lineCount());
      assertEquals(9, r.maxLineBytes()); // "𝄞 fine" = 4 byte + spazio + 4
    }
  }

  @Test public void rejectsMultiByteTerminatorCharsets() throws Exception {
    Path p = write("u16.txt", "a\nb\n");
    assertThrows(IllegalArgumentException.class,
        () -> FileLineReader.open(p, StandardCharsets.UTF_16LE));
  }

  @Test public void lineStartAndReadLineAgree() throws Exception {
    Path p = write("starts.txt", "aa\nbbb\n\ncccc");
    try (FileLineReader r = FileLineReader.open(p, UTF8)) {
      assertEquals(12, r.size());
      assertEquals(0, r.lineStart(0));
      assertEquals(3, r.lineStart(1));
      assertEquals(7, r.lineStart(2));
      assertEquals(8, r.lineStart(3));
      assertEquals(12, r.lineStart(4));
      assertEquals(12, r.lineStart(99));
      for (int i = 0; i < 4; i++) assertEquals(r.lineStart(i), r.readLine(i).start);
    }
  }

  @Test public void indexIsSparseButComplete() throws Exception {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 5000; i++) sb.append("riga").append(i).append('\n');
    Path p = write("many.txt", sb.toString());
    // àncore ogni 100 byte e ogni 7 righe: molti blocchi, tutti gli inizi riga esatti
    try (FileLineReader r = FileLineReader.open(p, UTF8, 100, 7, 512)) {
      assertEquals(5000, r.lineCount());
      for (int i = 0; i < 5000; i += 37) assertEquals("riga" + i, text(r.readLine(i)));
      LineIndex idx = r.index();
      assertTrue(idx.anchors() > 1);
      for (int k = 0; k < idx.anchors(); k++) {
        // l'àncora punta esattamente all'inizio della riga rowAt(k)
        assertEquals(idx.offsetAt(k), r.lineStart(idx.rowAt(k)), "àncora " + k + " non allineata");
      }
    }
  }

  // ---- fuzz ----------------------------------------------------------------

  @Test public void fuzzAgainstReadAllLinesUtf8() throws Exception {
    String[] atoms = {"a", "bb", " ", "\n", "\r\n", "\r", "è", "€", "𝄞", "x y"};
    for (int seed = 0; seed < 40; seed++) {
      StringBuilder sb = new StringBuilder();
      Random rnd = new Random(seed);
      int n = 20 + rnd.nextInt(300);
      for (int i = 0; i < n; i++) sb.append(atoms[rnd.nextInt(atoms.length)]);
      Path p = write("fuzz" + seed + ".txt", sb.toString());
      for (int w : new int[] {1, 2, 3, 7, 64, 4096})
        checkAll(p, UTF8, 1 + rnd.nextInt(9), 1 + rnd.nextInt(5), w);
      checkAll(p, UTF8);
    }
  }

  @Test public void fuzzAgainstReadAllLinesLatin1() throws Exception {
    String[] atoms = {"a", "ZZ", " ", "\n", "\r\n", "\r", "à", "§", "0123456789"};
    for (int seed = 0; seed < 30; seed++) {
      StringBuilder sb = new StringBuilder();
      Random rnd = new Random(1000 + seed);
      int n = 10 + rnd.nextInt(200);
      for (int i = 0; i < n; i++) sb.append(atoms[rnd.nextInt(atoms.length)]);
      Path p = write("fuzzl" + seed + ".txt", sb.toString());
      for (int w : new int[] {1, 5, 32}) checkAll(p, LATIN1, 3, 4, w);
      checkAll(p, LATIN1);
    }
  }

  // ---- helper --------------------------------------------------------------

  private static String text(RawLine l) { return new String(l.bytes, UTF8); }

  private List<String> lines(Path p, Charset cs) throws Exception {
    return Files.readAllLines(p, cs);
  }

  private Path write(String name, String content) throws Exception {
    Path p = dir.resolve(name);
    Files.write(p, content.getBytes(UTF8));
    return p;
  }

  // ---- readLinePrefix: il tetto della VIEW ---------------------------------

  @Test public void readLinePrefixStopsAtTheCapOrTheTerminator() throws Exception {
    Path p = write("prefix.txt", "abcdef\nghij\nlast");
    try (FileLineReader r = FileLineReader.open(p, UTF8)) {
      assertArrayEquals("abcdef".getBytes(UTF8), r.readLinePrefix(0, 100));
      assertArrayEquals("abc".getBytes(UTF8), r.readLinePrefix(0, 3));
      assertArrayEquals("ghij".getBytes(UTF8), r.readLinePrefix(1, 100));
      assertArrayEquals("last".getBytes(UTF8), r.readLinePrefix(2, 100));
      assertEquals(0, r.readLinePrefix(9, 100).length);
      assertEquals(0, r.readLinePrefix(-1, 100).length);
      assertEquals(0, r.readLinePrefix(0, 0).length);
    }
  }

  @Test public void readLinePrefixAcrossTheWindowBoundary() throws Exception {
    // riga molto piu' lunga della finestra (64 KB): il prefisso attraversa
    // piu' riempimenti della finestra e si ferma esattamente al tetto
    StringBuilder sb = new StringBuilder();
    String chunk = "0123456789abcdef";
    for (int i = 0; i < 20_000; i++) sb.append(chunk); // 320.000 byte
    Path p = write("long.txt", sb + "\nshort\n");
    try (FileLineReader r = FileLineReader.open(p, UTF8)) {
      assertEquals(100_000, r.readLinePrefix(0, 100_000).length);
      assertEquals(sb.substring(0, 1000), new String(r.readLinePrefix(0, 1000), UTF8));
      assertEquals("short", new String(r.readLinePrefix(1, 100), UTF8));
    }
  }

  // ---- readText: lo stesso testo senza la copia del record -----------------

  @Test public void readTextDecodesTheSamePrefixAsReadLinePrefix() throws Exception {
    Path p = write("text.txt", "abcdef\nghij\nultima riga");
    try (FileLineReader r = FileLineReader.open(p, UTF8)) {
      assertEquals("abcdef", r.readText(0, 100));
      assertEquals("abc", r.readText(0, 3));          // tagliata al tetto
      assertEquals("ghij", r.readText(1, 100));
      assertEquals("ultima riga", r.readText(2, 100));
      assertEquals("", r.readText(9, 100));           // fuori intervallo
      assertEquals("", r.readText(-1, 100));
      assertEquals("", r.readText(0, 0));
      for (int i = 0; i < 3; i++)
        assertEquals(new String(r.readLinePrefix(i, 50), UTF8), r.readText(i, 50));
    }
  }

  @Test public void readTextAcrossTheWindowBoundary() throws Exception {
    StringBuilder sb = new StringBuilder();
    String chunk = "0123456789abcdef";
    for (int i = 0; i < 20_000; i++) sb.append(chunk); // 320.000 byte in una riga
    Path p = write("longtext.txt", sb + "\nshort\n");
    try (FileLineReader r = FileLineReader.open(p, UTF8)) {
      // riga piu' lunga della finestra: percorso generico, stesso taglio
      assertEquals(sb.substring(0, 1000), r.readText(0, 1000));
      assertEquals(sb.substring(0, 100_000), r.readText(0, 100_000));
      assertEquals("short", r.readText(1, 100)); // dentro la finestra: percorso diretto
    }
  }

  /** Verifica in avanti, per indice, all'indietro e con lo scanner. */
  private void checkAll(Path p, Charset cs) throws Exception {
    checkAll(p, cs, LineIndexer.DEFAULT_ENTRY_BYTES,
        LineIndexer.DEFAULT_MAX_LINES_PER_BLOCK, 64 * 1024);
  }

  private void checkAll(Path p, Charset cs, int entryBytes, int maxLines, int window)
      throws Exception {
    List<String> expected = Files.readAllLines(p, cs);
    try (FileLineReader r = FileLineReader.open(p, cs, entryBytes, maxLines, window)) {
      assertEquals(expected.size(), r.lineCount(), "lineCount " + p);
      int maxLen = 0;
      for (String s : expected) maxLen = Math.max(maxLen, s.getBytes(cs).length);
      assertEquals(maxLen, r.maxLineBytes(), "maxLineBytes " + p);

      // in avanti, un solo cursore di posizione
      List<String> fwd = new ArrayList<>();
      long pos = 0;
      while (true) {
        RawLine l = r.readNextLine(pos);
        if (l == null) break;
        assertEquals(pos, l.start);
        fwd.add(new String(l.bytes, cs));
        pos = l.end;
      }
      assertEquals(expected, fwd, "avanti " + p);
      assertEquals(r.size(), pos);

      // per indice, con numero di riga e àncore
      for (int i = 0; i < expected.size(); i++) {
        RawLine l = r.readLine(i);
        assertNotNull(l, "readLine " + i + " " + p);
        assertEquals(i, l.lineNo);
        assertEquals(expected.get(i), new String(l.bytes, cs), "readLine " + i + " " + p);
        assertEquals(r.lineStart(i), l.start);
        assertEquals(i == expected.size() - 1, l.last);
      }

      // per indice, in discesa (usa il cursore all'indietro)
      for (int i = expected.size() - 1; i >= 0; i--)
        assertEquals(expected.get(i), new String(r.readLine(i).bytes, cs), "readLine giu " + i);

      // all'indietro da fine file
      List<String> back = new ArrayList<>();
      long q = r.lineStart(expected.size());
      assertEquals(r.size(), q);
      while (true) {
        RawLine l = r.readPrevLine(q);
        if (l == null) break;
        back.add(0, new String(l.bytes, cs));
        assertEquals(q, l.end, "bordo all'indietro " + p);
        q = l.start;
      }
      assertEquals(expected, back, "indietro " + p);
      assertEquals(0, q);

      // scanner
      LineScanner sc = new LineScanner(r, 0);
      for (int i = 0; i < expected.size(); i++) {
        RawLine l = sc.next();
        assertNotNull(l);
        assertEquals(i, l.lineNo);
        assertEquals(expected.get(i), new String(l.bytes, cs));
      }
      assertNull(sc.next());
      assertEquals(expected.size(), sc.row());
      for (int i = expected.size() - 1; i >= 0; i--) {
        RawLine l = sc.prev();
        assertNotNull(l);
        assertEquals(i, l.lineNo);
        assertEquals(expected.get(i), new String(l.bytes, cs));
      }
      assertNull(sc.prev());
      assertEquals(0, sc.row());
    }
  }
}
