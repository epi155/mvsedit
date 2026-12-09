package mvsedit.io;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every file is plain text: the whole line is kept and the record width
 *  (LRECL) is the length of the longest line. */
public class FreeTextAdapterTest {
  @TempDir Path tmp;

  @Test public void keepsTheWholeLine() throws Exception {
    Path p = tmp.resolve("wide.txt");
    String line = "0123456789".repeat(9); // 90 chars
    Files.write(p, (line + "\nshort\n").getBytes(StandardCharsets.UTF_8));
    Buffer b = new FreeTextAdapter().load(p);
    assertEquals(2, b.size());
    assertEquals(line, b.line(0).getText()); // nothing is cut at column 72
    assertEquals("short", b.line(1).getText());
  }

  @Test public void lreclIsTheLongestLine() throws Exception {
    Path p = tmp.resolve("lrecl.txt");
    Files.write(p, "abc\nabcdefgh\nab\n".getBytes(StandardCharsets.UTF_8));
    Buffer b = new FreeTextAdapter().load(p);
    assertEquals(8, b.getLrecl());
    assertEquals(8, b.getProfile().rightBound); // BOUNDS default: the whole record
  }

  @Test public void roundTripKeepsTheContent() throws Exception {
    Path p = tmp.resolve("rt.txt");
    Files.write(p, "prima riga\nseconda riga\n".getBytes(StandardCharsets.UTF_8));
    Buffer b = new FreeTextAdapter().load(p);
    Path q = tmp.resolve("rt-out.txt");
    new FreeTextAdapter().save(b, q);
    assertEquals("prima riga\nseconda riga\n",
        new String(Files.readAllBytes(q), StandardCharsets.UTF_8));
  }

  @Test public void saveReportsProgressPerRow() throws Exception {
    Path p = tmp.resolve("prog.txt");
    Files.write(p, "a\nb\nc\n".getBytes(StandardCharsets.UTF_8));
    Buffer b = new FreeTextAdapter().load(p);
    java.util.List<long[]> seen = new java.util.ArrayList<>();
    new FreeTextAdapter().save(b, tmp.resolve("prog-out.txt"),
        (done, total) -> seen.add(new long[] { done, total }));
    assertEquals(3, seen.size());
    assertEquals(1, seen.get(0)[0]);
    assertEquals(3, seen.get(2)[0]);
    assertEquals(3, seen.get(2)[1]);
  }

  @Test public void saveRefusesARowWithAnEmbeddedLineBreak() throws Exception {
    Buffer b = new Buffer();
    b.getLines().add(new Line("prima"));
    b.getLines().add(new Line("due\nrighe"));
    Path q = tmp.resolve("bad.txt");
    IOException ex = assertThrows(IOException.class, () -> new FreeTextAdapter().save(b, q));
    assertTrue(ex.getMessage().contains("line 2"), ex.getMessage());
    assertTrue(ex.getMessage().contains("embedded line break"), ex.getMessage());
    assertFalse(Files.exists(q), "nothing may be written");
  }

  @Test public void anEmptyFileGetsOneBlankLine() throws Exception {
    Path p = tmp.resolve("empty.txt");
    Files.write(p, new byte[0]);
    Buffer b = new FreeTextAdapter().load(p);
    assertEquals(1, b.size());
    assertEquals("", b.line(0).getText());
  }
}
