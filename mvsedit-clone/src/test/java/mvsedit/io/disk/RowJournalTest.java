package mvsedit.io.disk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Formato cifrato del journal di EDIT su disco. */
class RowJournalTest {

  private static boolean posix(Path dir) {
    try {
      return Files.getFileStore(dir).supportsFileAttributeView("posix");
    } catch (Exception e) {
      return false;
    }
  }

  private static boolean contains(byte[] haystack, byte[] needle) {
    outer:
    for (int i = 0; i + needle.length <= haystack.length; i++) {
      for (int k = 0; k < needle.length; k++) {
        if (haystack[i + k] != needle[k]) continue outer;
      }
      return true;
    }
    return false;
  }

  @Test void roundTripKeepsEveryChar(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("j.jrnl");
    try (RowJournal j = RowJournal.open(f, 1024 * 1024)) {
      List<String> rows = List.of("", "A", "riga con spazi  ", "àèìòù €😀", "x".repeat(500));
      List<Long> offs = new ArrayList<>();
      List<Integer> lens = new ArrayList<>();
      for (int i = 0; i < rows.size(); i++) {
        long off = j.write(1000 + i, rows.get(i));
        assertTrue(off > 0);
        offs.add(off);
        lens.add(j.lastPayloadLen());
      }
      // rilettura in ordine inverso (accesso casuale)
      for (int i = rows.size() - 1; i >= 0; i--) {
        assertEquals(rows.get(i), j.read(offs.get(i), lens.get(i)));
      }
      // riscrivere lo stesso id crea un record nuovo, non riusa la nonce
      String again = "riscritta";
      long off = j.write(1000, again);
      assertEquals(again, j.read(off, j.lastPayloadLen()));
      assertEquals(rows.get(0), j.read(offs.get(0), lens.get(0)));
    }
  }

  @Test void fileContainsNoPlainText(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("j.jrnl");
    String secret = "DATI RISERVATI DEL DATASET";
    try (RowJournal j = RowJournal.open(f, 1024 * 1024)) {
      long off = j.write(7, secret);
      assertEquals(secret, j.read(off, j.lastPayloadLen()));
      byte[] disk = Files.readAllBytes(f);
      assertTrue(disk.length >= 12 + secret.length() * 2 + 16);
      assertFalse(contains(disk, secret.getBytes(StandardCharsets.UTF_16BE)));
      assertFalse(contains(disk, secret.getBytes(StandardCharsets.UTF_8)));
      // nemmeno l'id in chiaro aiuta a leggere il testo: il payload e' cifrato
      assertFalse(contains(disk, "RISERVATI".getBytes(StandardCharsets.US_ASCII)));
    }
  }

  @Test void capCountsHeaderAndTag(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("j.jrnl");
    String text = "0123456789"; // 20 byte UTF-16BE
    long need = 12 + 20 + 16;
    try (RowJournal j = RowJournal.open(f, need - 1)) {
      assertEquals(-1, j.write(1, text));
      assertFalse(j.full());
    }
    try (RowJournal j = RowJournal.open(f, need)) {
      assertTrue(j.write(1, text) > 0);
      assertEquals(need, j.written());
      assertTrue(j.full());
      assertEquals(-1, j.write(2, text)); // cap raggiunto: resta in memoria
    }
  }

  @Test void tamperedRecordIsRejected(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("j.jrnl");
    try (RowJournal j = RowJournal.open(f, 1024 * 1024)) {
      long off = j.write(1, "testo originale");
      int len = j.lastPayloadLen();
      assertEquals("testo originale", j.read(off, len));

      byte[] disk = Files.readAllBytes(f);
      // 1) un byte del ciphertext
      byte[] bad = disk.clone();
      bad[(int) off + 3] ^= 0x40;
      Files.write(f, bad);
      assertNull(j.read(off, len));

      // 2) il tag
      bad = disk.clone();
      bad[(int) off + len + 5] ^= 0x01;
      Files.write(f, bad);
      assertNull(j.read(off, len));

      // 3) l'header (AAD)
      bad = disk.clone();
      bad[8] ^= 0x01; // id
      Files.write(f, bad);
      assertNull(j.read(off, len));

      // 4) lunghezza diversa da quella scritta
      Files.write(f, disk);
      assertNull(j.read(off, len - 2));
    }
  }

  @Test void truncatedFileReadsAsNull(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("j.jrnl");
    try (RowJournal j = RowJournal.open(f, 1024 * 1024)) {
      long off = j.write(1, "abcdefgh");
      int len = j.lastPayloadLen();
      byte[] disk = Files.readAllBytes(f);
      Files.write(f, java.util.Arrays.copyOf(disk, disk.length - 4));
      assertNull(j.read(off, len));
    }
  }

  @Test void swapDirAndJournalArePrivate(@TempDir Path dir) throws Exception {
    assumeTrue(posix(dir), "filesystem senza permessi POSIX");
    Path swap = dir.resolve("swap");
    Path f = swap.resolve("j.jrnl");
    try (RowJournal j = RowJournal.open(f, 1024 * 1024)) {
      assertTrue(j.available());
      assertEquals(PosixFilePermissions.fromString("rw-------"),
          Files.getPosixFilePermissions(f));
      assertEquals(PosixFilePermissions.fromString("rwx------"),
          Files.getPosixFilePermissions(swap));
    }
    assertFalse(Files.exists(f));
  }

  @Test void existingJournalPermissionsAreTightened(@TempDir Path dir) throws Exception {
    assumeTrue(posix(dir), "filesystem senza permessi POSIX");
    Path f = dir.resolve("j.jrnl");
    Files.write(f, new byte[0]);
    Files.setPosixFilePermissions(f, PosixFilePermissions.fromString("rw-r--r--"));
    try (RowJournal j = RowJournal.open(f, 1024 * 1024)) {
      assertTrue(j.available());
      assertEquals(PosixFilePermissions.fromString("rw-------"),
          Files.getPosixFilePermissions(f));
    }
  }

  @Test void createUsesARandomNameWithThePid(@TempDir Path dir) throws Exception {
    String prefix = "edit-" + ProcessHandle.current().pid() + "-";
    try (RowJournal a = RowJournal.create(dir, 1024 * 1024);
         RowJournal b = RowJournal.create(dir, 1024 * 1024)) {
      assertTrue(a.path().getFileName().toString().startsWith(prefix), a.path().toString());
      assertTrue(a.path().getFileName().toString().endsWith(".jrnl"), a.path().toString());
      assertNotEquals(a.path(), b.path(), "due journal non possono avere lo stesso nome");
      assertTrue(Files.exists(a.path()));
      assertTrue(a.available());
      a.write(1, "testo");
    }
  }

  @Test void createBuildsTheDirectoryAndTheFileIsPrivate(@TempDir Path dir) throws Exception {
    assumeTrue(posix(dir), "filesystem senza permessi POSIX");
    Path swap = dir.resolve("swap");
    try (RowJournal j = RowJournal.create(swap, 1024 * 1024)) {
      assertEquals(PosixFilePermissions.fromString("rw-------"),
          Files.getPosixFilePermissions(j.path()));
      assertEquals(PosixFilePermissions.fromString("rwx------"),
          Files.getPosixFilePermissions(swap));
    }
  }

  @Test void closeDeletesAndReadStopsWorking(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("j.jrnl");
    RowJournal j = RowJournal.open(f, 1024 * 1024);
    long off = j.write(1, "testo");
    int len = j.lastPayloadLen();
    assertNotNull(j.read(off, len));
    j.close();
    assertFalse(Files.exists(f));
    assertNull(j.read(off, len));
    assertFalse(j.available());
  }
}
