package mvsedit.io.view;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/** Soglia EDIT/VIEW: formula, campione, limiti. */
public class OpenPolicyTest {
  @TempDir Path dir;

  private static final long MB = 1024 * 1024;
  private static final long HEAP = 1024 * MB; // 1 GiB, il default della app

  @Test public void estimatesLinesFromTheSample() {
    // 256 KB di campione con 1000 righe => 262,144 byte/riga => 1 GiB = 4,096 M righe
    long n = OpenPolicy.estimatedLines(1024 * MB, 256 * 1024, 1000);
    assertEquals(4_096_000, n);
    assertEquals(1, OpenPolicy.estimatedLines(1000, 10, 0)); // campione senza righe: almeno 1
    assertEquals(0, OpenPolicy.estimatedLines(0, 0, 0));
    assertEquals(1, OpenPolicy.estimatedLines(10, 0, 0));
    assertEquals(10, OpenPolicy.estimatedLines(10, 100, 100)); // campione ipotetico più grande del file
  }

  @Test public void formulaIncludesTextUndoAndOverhead() {
    assertEquals(Math.ceil(1.2 * 1000 + 1800.0 * 10 + 64 * MB),
        OpenPolicy.requiredBytes(1000, 10), 0.0);
    assertEquals(OpenPolicy.OVERHEAD_BYTES, OpenPolicy.requiredBytes(0, 0));
    assertTrue(OpenPolicy.requiredBytes(200 * MB, 1000) > 200 * MB);
  }

  @Test public void smallFileStaysInEdit() {
    assertEquals(OpenPolicy.Mode.EDIT, OpenPolicy.decide(1 * MB, 1000, HEAP));
    assertEquals(OpenPolicy.Mode.EDIT, OpenPolicy.decide(0, 0, HEAP));
  }

  @Test public void bigAbsoluteSizeForcesView() {
    assertEquals(OpenPolicy.Mode.VIEW, OpenPolicy.decide(257 * MB, 100, HEAP));
    assertEquals(OpenPolicy.Mode.VIEW, OpenPolicy.decide(257 * MB, 100, 64 * 1024 * MB));
    // appena sotto il tetto, con heap grande, resta EDIT
    assertEquals(OpenPolicy.Mode.EDIT, OpenPolicy.decide(256 * MB, 100, 64 * 1024 * MB));
  }

  @Test public void undoDominatedNarrowFileGoesToViewSooner() {
    // 100 MB stretti: 100 MB / 81 byte = ~1,3 M righe => undo ~2,3 GB
    long lines = OpenPolicy.estimatedLines(100 * MB, 256 * 1024, 256 * 1024 / 81);
    assertEquals(OpenPolicy.Mode.VIEW, OpenPolicy.decide(100 * MB, lines, HEAP));
    // 100 MB larghi (20.000 byte/riga): poche righe, undo trascurabile
    long wide = OpenPolicy.estimatedLines(100 * MB, 256 * 1024, 256 * 1024 / 20_001);
    assertEquals(OpenPolicy.Mode.EDIT, OpenPolicy.decide(100 * MB, wide, HEAP));
  }

  @Test public void heapEdges() {
    assertEquals(OpenPolicy.Mode.VIEW, OpenPolicy.decide(1 * MB, 10, 0));
    // 64 MB di overhead non stanno nel 55% di 100 MB
    assertEquals(OpenPolicy.Mode.VIEW, OpenPolicy.decide(1, 0, 100 * MB));
    assertEquals(OpenPolicy.Mode.EDIT, OpenPolicy.decide(1, 0, 128 * MB));
  }

  @Test public void sampleCountsCrLfOnceAndHandlesTruncation() throws Exception {
    Path f = dir.resolve("s.txt");
    Files.write(f, "a\nb\r\nc\rd".getBytes(StandardCharsets.UTF_8)); // 3 terminatori, "d" aperta
    OpenPolicy.Sample s = OpenPolicy.sample(f, 1000);
    assertEquals(8, s.bytes);
    assertEquals(3, s.lines);
    assertEquals(3, s.estimatedLines()); // stima per byte/riga: l'ultima riga aperta pesa poco
    OpenPolicy.Sample cut = OpenPolicy.sample(f, 2); // "a\n": un solo terminatore
    assertEquals(2, cut.bytes);
    assertEquals(1, cut.lines);
    assertEquals(OpenPolicy.Mode.EDIT, OpenPolicy.decideFor(f, HEAP).mode);
  }

  @Test public void fixedDecisionCountsExactRecords() {
    OpenPolicy.Decision empty = OpenPolicy.decideFixed(0, 80, HEAP);
    assertEquals(0, empty.estimatedLines);
    assertEquals(OpenPolicy.Mode.EDIT, empty.mode);

    OpenPolicy.Decision d = OpenPolicy.decideFixed(100, 30, HEAP);
    assertEquals(4, d.estimatedLines); // ceil(100 / 30)
    assertEquals(100, d.fileSize);
    assertEquals(OpenPolicy.Mode.EDIT, d.mode);

    OpenPolicy.Decision huge = OpenPolicy.decideFixed(257 * MB, 80, 64 * 1024 * MB);
    assertEquals(OpenPolicy.Mode.VIEW, huge.mode);
  }

  @Test public void fixedDecisionReadsTheFileSize(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("fixed.dat");
    Files.write(f, new byte[100]);
    OpenPolicy.Decision d = OpenPolicy.decideFixedFor(f, 40, HEAP);
    assertEquals(100, d.fileSize);
    assertEquals(3, d.estimatedLines);
  }

  @Test public void sampleOfBigFileDoesNotReadItAll() throws Exception {
    Path f = dir.resolve("big.txt");
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 100_000; i++) sb.append("0123456789\n");
    Files.write(f, sb.toString().getBytes(StandardCharsets.UTF_8));
    OpenPolicy.Sample s = OpenPolicy.sample(f, 256 * 1024);
    assertEquals(256 * 1024, s.bytes);
    assertEquals(256 * 1024 / 11, s.lines);
    // 1,1 MB stretti: nel 1 GiB di heap l'undo (100k righe) sta ancora
    OpenPolicy.Decision d = OpenPolicy.decideFor(f, HEAP);
    assertEquals(OpenPolicy.Mode.EDIT, d.mode);
    assertEquals(Files.size(f), d.fileSize);
  }
}
