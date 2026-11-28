package mvsedit.io.view;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Indice sparso: conteggio righe, larghezza, ASCII, àncore sempre allineate. */
public class LineIndexerTest {
  @TempDir Path dir;

  @Test public void emptyFile() throws Exception {
    LineIndex i = build("");
    assertEquals(0, i.lineCount());
    assertEquals(0, i.maxLineBytes());
    assertEquals(0, i.anchors());
    assertTrue(i.lastLineTerminated());
  }

  @Test public void countsLinesLikeBufferedReader() throws Exception {
    assertEquals(List.of(1, 1, 2, 2, 3),
        List.of(build("a").lineCount(), build("a\n").lineCount(), build("a\nb").lineCount(),
            build("a\r\nb").lineCount(), build("a\n\nb").lineCount()));
    assertEquals(3, build("a\r\nb\rc").lineCount());
    assertEquals(2, build("\n\n").lineCount());
    assertEquals(1, build("\n").lineCount());
  }

  @Test public void lastLineTerminated() throws Exception {
    assertTrue(build("a\n").lastLineTerminated());
    assertFalse(build("a").lastLineTerminated());
    assertTrue(build("").lastLineTerminated());
    assertFalse(build("a\nb").lastLineTerminated());
  }

  @Test public void maxLineLengthInBytesAndAsciiFlag() throws Exception {
    LineIndex i = build("ab\ncittà\n𝄞\n");
    assertEquals(6, i.maxLineBytes());     // "città" in UTF-8
    assertFalse(i.asciiOnly());
    assertTrue(build("plain\nascii\n").asciiOnly());
  }

  @Test public void crlfSplitAtTheOneMegabyteBoundaryIsOneTerminator() throws Exception {
    byte[] b = new byte[(1 << 20) + 2];
    java.util.Arrays.fill(b, (byte) 'a');
    b[(1 << 20) - 1] = '\r';       // ultimo byte della prima lettura (1 MiB)
    b[1 << 20] = '\n';             // primo byte della seconda
    b[(1 << 20) + 1] = 'b';
    Path p = dir.resolve("edge.bin");
    Files.write(p, b);
    LineIndex i = LineIndexer.build(p);
    assertEquals(2, i.lineCount());
    assertEquals((1 << 20) - 1, i.maxLineBytes());
    assertFalse(i.lastLineTerminated());
  }

  @Test public void anchorsAreRealLineStarts() throws Exception {
    StringBuilder sb = new StringBuilder();
    for (int n = 0; n < 2000; n++) sb.append("riga-").append(n).append('\n');
    Path p = dir.resolve("anchors.txt");
    Files.write(p, sb.toString().getBytes(StandardCharsets.UTF_8));
    int[] steps = {1, 17, 256};
    int[] maxLines = {1, 3, 50};
    for (int s = 0; s < steps.length; s++) {
      LineIndex idx = LineIndexer.build(p, steps[s], maxLines[s], null);
      assertEquals(2000, idx.lineCount());
      assertTrue(idx.anchors() > 1);
      try (FileLineReader r = FileLineReader.open(p, StandardCharsets.UTF_8,
          steps[s], maxLines[s], 256)) {
        for (int k = 0; k < idx.anchors(); k++) {
          int row = idx.rowAt(k);
          assertTrue(row >= 0 && row <= idx.lineCount());
          assertEquals(idx.offsetAt(k), r.lineStart(row), "blocco " + k);
          assertTrue(idx.blockOf(row) >= k);
        }
      }
    }
  }

  @Test public void blockOfFindsTheNearestAnchorBeforeTheRow() throws Exception {
    long[] offs = {0, 100, 250, 400};
    int[] rows = {0, 10, 20, 30};
    LineIndex idx = new LineIndex(500, 40, 9, true, false, offs, rows);
    assertEquals(0, idx.blockOf(0));
    assertEquals(0, idx.blockOf(9));
    assertEquals(1, idx.blockOf(10));
    assertEquals(1, idx.blockOf(19));
    assertEquals(2, idx.blockOf(25));
    assertEquals(3, idx.blockOf(999));
    assertEquals(40, idx.lineCount());
    assertEquals(4, idx.anchors());
  }

  @Test public void progressReportsTheWholeFile() throws Exception {
    StringBuilder sb = new StringBuilder();
    for (int n = 0; n < 5000; n++) sb.append("0123456789").append('\n');
    Path p = dir.resolve("progress.txt");
    Files.write(p, sb.toString().getBytes(StandardCharsets.UTF_8));
    List<long[]> calls = new ArrayList<>();
    LineIndex idx = LineIndexer.build(p, 4096, 100, (read, total, lines) -> calls.add(new long[] {read, total, lines}));
    assertEquals(5000, idx.lineCount());
    assertFalse(calls.isEmpty());
    long[] last = calls.get(calls.size() - 1);
    assertEquals(Files.size(p), last[0]);
    assertEquals(Files.size(p), last[1]);
    assertEquals(5000, last[2]);
  }

  private LineIndex build(String content) throws Exception {
    Path p = dir.resolve("f" + Math.abs(content.hashCode()) + "-" + content.length() + ".txt");
    Files.write(p, content.getBytes(StandardCharsets.UTF_8));
    return LineIndexer.build(p);
  }
}
