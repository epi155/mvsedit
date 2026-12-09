package mvsedit.io.disk;

import mvsedit.io.Adapters;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** EDIT su disco di un file a record fissi ({@code --lrecl}). */
class FixedDiskEditTest {
  private static final int LRECL = 10;

  /** Un record di LRECL byte: testo + padding {@code pad}. */
  private static byte[] rec(String text, int pad) {
    byte[] out = new byte[LRECL];
    Arrays.fill(out, (byte) pad);
    byte[] b = text.getBytes(StandardCharsets.ISO_8859_1);
    System.arraycopy(b, 0, out, 0, b.length);
    return out;
  }

  private static byte[] concat(byte[]... parts) {
    int n = 0;
    for (byte[] p : parts) n += p.length;
    byte[] out = new byte[n];
    int at = 0;
    for (byte[] p : parts) {
      System.arraycopy(p, 0, out, at, p.length);
      at += p.length;
    }
    return out;
  }

  private static Buffer openBuf(Path file, Path swap) throws IOException {
    return Adapters.loadDiskEditFixed(file, StandardCharsets.ISO_8859_1, LRECL, swap,
        1024 * 1024);
  }

  @Test void readsLogicalRecordsWithoutTrailingPadding(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("f.dat");
    Files.write(f, concat(rec("ABCDEFGHIJ", 0), rec("KLMNO", ' '), rec("PQ", 0x00)));
    Buffer b = openBuf(f, tmp.resolve("swap"));
    assertEquals(3, b.size());
    assertTrue(b.isDiskEdit());
    assertTrue(b.isFixedLrecl());
    assertEquals(LRECL, b.getLrecl());
    assertEquals("ABCDEFGHIJ", b.text(0));
    assertEquals("KLMNO     ", b.text(1)); // gli spazi sono dati, non padding
    assertEquals("PQ", b.text(2));         // gli 0x00 finali non sono testo
    // i byte grezzi del record originale restano disponibili per le righe hex
    assertArrayEquals(rec("KLMNO", ' '), b.rowBytes(1));
    b.getDisk().close();
  }

  @Test void aBulkDeleteOverTheUndoBudgetStopsCloningAndDropsTheHistory(@TempDir Path tmp)
      throws Exception {
    Path f = tmp.resolve("f.dat");
    byte[][] recs = new byte[10][];
    for (int i = 0; i < recs.length; i++) recs[i] = rec("ROW" + i, 0);
    Files.write(f, concat(recs));
    Buffer b = openBuf(f, tmp.resolve("swap"));
    try {
      b.setUndoBudget(200); // 3 pre-images of 68 bytes exceed it, 2 do not
      b.snapshot();
      b.setText(0, "CHANGED");
      b.snapshot();
      assertFalse(b.removeRows(1, 5), "history must be dropped");
      assertEquals(5, b.size()); // the deletion itself is applied
      assertTrue(b.undoDropped());
      assertFalse(b.undo(), "the huge delete is not undoable");
    } finally {
      b.getDisk().close();
    }
  }

  @Test void saveCopiesUntouchedRecordsAndRewritesChangedOnes(@TempDir Path tmp)
      throws Exception {
    Path f = tmp.resolve("f.dat");
    Path out = tmp.resolve("out.dat");
    byte[] original = concat(rec("ABCDEFGHIJ", 0), rec("KLMNO", ' '), rec("PQ", 0x00));
    Files.write(f, original);
    DiskEditSession s = DiskEditSession.openFixed(f, StandardCharsets.ISO_8859_1, LRECL,
        tmp.resolve("swap"), 1024 * 1024);
    try {
      s.setText(0, "1234567890", true);
      s.setText(1, "HELLO", true);
      s.insert(2, new mvsedit.model.Line("NEW")); // prima del record "PQ"
      assertEquals(4, s.size());
      s.saveFixed(out, null);
    } finally {
      s.close();
    }
    byte[] saved = Files.readAllBytes(out);
    assertEquals(4 * LRECL, saved.length);
    assertArrayEquals(rec("1234567890", 0), Arrays.copyOfRange(saved, 0, LRECL));
    assertArrayEquals(rec("HELLO", 0), Arrays.copyOfRange(saved, LRECL, 2 * LRECL));
    assertArrayEquals(rec("NEW", 0), Arrays.copyOfRange(saved, 2 * LRECL, 3 * LRECL));
    // record non modificato: byte identici all'originale (padding compreso)
    assertArrayEquals(rec("PQ", 0x00), Arrays.copyOfRange(saved, 3 * LRECL, 4 * LRECL));
  }

  @Test void aShortLastRecordIsPaddedToLrecl(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("f.dat");
    Path out = tmp.resolve("out.dat");
    Files.write(f, concat(rec("FULL", 0), "TAIL".getBytes(StandardCharsets.ISO_8859_1)));
    DiskEditSession s = DiskEditSession.openFixed(f, StandardCharsets.ISO_8859_1, LRECL,
        tmp.resolve("swap"), 1024 * 1024);
    try {
      assertEquals(2, s.size());
      assertEquals("TAIL", s.text(1));
      s.setText(0, "FULL", true); // salvataggio che riscrive comunque tutto
      s.saveFixed(out, null);
    } finally {
      s.close();
    }
    byte[] saved = Files.readAllBytes(out);
    assertEquals(2 * LRECL, saved.length);
    assertArrayEquals(rec("TAIL", 0), Arrays.copyOfRange(saved, LRECL, 2 * LRECL));
  }

  @Test void aRowLongerThanLreclFailsTheSaveAndLeavesTheOriginal(@TempDir Path tmp)
      throws Exception {
    Path f = tmp.resolve("f.dat");
    Path out = tmp.resolve("out.dat");
    byte[] original = concat(rec("OK", 0), rec("TWO", 0));
    Files.write(f, original);
    DiskEditSession s = DiskEditSession.openFixed(f, StandardCharsets.ISO_8859_1, LRECL,
        tmp.resolve("swap"), 1024 * 1024);
    try {
      s.setText(0, "12345678901", true); // 11 > LRECL 10
      IOException e = assertThrows(IOException.class, () -> s.saveFixed(out, null));
      assertTrue(e.getMessage().contains("LRECL"), e.getMessage());
    } finally {
      s.close();
    }
    assertArrayEquals(original, Files.readAllBytes(f));
    assertFalse(Files.exists(out));
  }

  @Test void anUnmappableCharacterIsAnExplicitSaveError(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("f.dat");
    Path out = tmp.resolve("out.dat");
    Files.write(f, rec("OK", 0));
    DiskEditSession s = DiskEditSession.openFixed(f, StandardCharsets.ISO_8859_1, LRECL,
        tmp.resolve("swap"), 1024 * 1024);
    try {
      s.setText(0, "€", true); // non rappresentabile in ISO-8859-1
      IOException e = assertThrows(IOException.class, () -> s.saveFixed(out, null));
      assertTrue(e.getMessage().contains("ISO-8859-1"), e.getMessage());
    } finally {
      s.close();
    }
    assertFalse(Files.exists(out));
  }

  @Test void progressReportsEveryRecord(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("f.dat");
    Path out = tmp.resolve("out.dat");
    Files.write(f, concat(rec("A", 0), rec("B", 0), rec("C", 0)));
    DiskEditSession s = DiskEditSession.openFixed(f, StandardCharsets.ISO_8859_1, LRECL,
        tmp.resolve("swap"), 1024 * 1024);
    long[] last = new long[2];
    try {
      s.saveFixed(out, (done, total) -> { last[0] = done; last[1] = total; });
    } finally {
      s.close();
    }
    assertEquals(3, last[0]);
    assertEquals(3, last[1]);
    assertTrue(Files.exists(out));
  }

  @Test void deletedRecordsAreNotWritten(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("f.dat");
    Path out = tmp.resolve("out.dat");
    Files.write(f, concat(rec("A", 0), rec("B", 0), rec("C", 0)));
    DiskEditSession s = DiskEditSession.openFixed(f, StandardCharsets.ISO_8859_1, LRECL,
        tmp.resolve("swap"), 1024 * 1024);
    try {
      s.remove(1);
      assertEquals(2, s.size());
      s.saveFixed(out, null);
    } finally {
      s.close();
    }
    byte[] saved = Files.readAllBytes(out);
    assertEquals(2 * LRECL, saved.length);
    assertArrayEquals(rec("A", 0), Arrays.copyOfRange(saved, 0, LRECL));
    assertArrayEquals(rec("C", 0), Arrays.copyOfRange(saved, LRECL, 2 * LRECL));
  }

  @Test void aFailedRenameKeepsAFixedSessionReadable(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("f.dat");
    byte[] original = concat(rec("A", 0), rec("B", 0));
    Files.write(f, original);
    DiskEditSession s = DiskEditSession.openFixed(f, StandardCharsets.ISO_8859_1, LRECL,
        tmp.resolve("swap"), 1024 * 1024);
    try {
      s.setText(1, "BB", true);
      s.setExcluded(1, true);
      s.setMoverForTest((src, target) -> { throw new IOException("busy"); });
      IOException e = assertThrows(IOException.class, () -> s.saveFixed(f, null));
      assertEquals("busy", e.getMessage());
      // lettore riaperto sul file originale, flag ancora sulla riga giusta
      assertEquals("A", s.text(0));
      assertEquals("BB", s.text(1));
      assertTrue(s.isExcluded(1));
      assertTrue(s.hasChangedRows());
      assertArrayEquals(original, Files.readAllBytes(f));
    } finally {
      s.close();
    }
  }

  @Test void aFixedRenameRetriedWithTheReaderClosedRebases(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("f.dat");
    Files.write(f, concat(rec("A", 0), rec("B", 0)));
    DiskEditSession s = DiskEditSession.openFixed(f, StandardCharsets.ISO_8859_1, LRECL,
        tmp.resolve("swap"), 1024 * 1024);
    try {
      s.setText(1, "BB", true);
      s.insert(2, new Line("C"));
      s.setExcluded(1, true);
      s.setLabel(1, "TAG");
      AtomicInteger calls = new AtomicInteger();
      s.setMoverForTest((src, target) -> {
        if (calls.getAndIncrement() == 0) throw new IOException("busy");
        Files.move(src, target, StandardCopyOption.REPLACE_EXISTING);
      });
      s.saveFixed(f, null);

      assertEquals(2, calls.get());
      assertEquals(3 * LRECL, Files.size(f));
      assertEquals("A", s.text(0));
      assertEquals("BB", s.text(1));
      assertEquals("C", s.text(2));
      assertTrue(s.isExcluded(1));
      assertEquals("TAG", s.label(1));
      assertFalse(s.hasChangedRows());
      // record originale intatto: padding 0x00 conservato
      byte[] saved = Files.readAllBytes(f);
      assertArrayEquals(rec("A", 0), Arrays.copyOfRange(saved, 0, LRECL));
      assertArrayEquals(rec("BB", 0), Arrays.copyOfRange(saved, LRECL, 2 * LRECL));
      assertArrayEquals(rec("C", 0), Arrays.copyOfRange(saved, 2 * LRECL, 3 * LRECL));

      // nessun id positivo salvato torna su un inserimento successivo
      s.insert(3, new Line("D"));
      assertFalse(s.isExcluded(3));
      assertNull(s.label(3));
    } finally {
      s.close();
    }
  }
}
