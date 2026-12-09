package mvsedit.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Atomic replacement: a complete new file or the untouched old one, never a partial write. */
public class AtomicFileTest {
  @TempDir Path dir;

  @Test public void writesACompleteFileAndLeavesNoTempBehind() throws Exception {
    Path p = dir.resolve("out.txt");
    AtomicFile.write(p, "hello world".getBytes(StandardCharsets.UTF_8));
    assertEquals("hello world", Files.readString(p));
    assertEquals(0, tmpCount());
  }

  @Test public void replacesOldContentEntirely() throws Exception {
    Path p = dir.resolve("out.txt");
    StringBuilder old = new StringBuilder();
    for (int i = 0; i < 500; i++) old.append("0123456789");
    Files.writeString(p, old.toString());
    AtomicFile.write(p, "short".getBytes(StandardCharsets.UTF_8));
    assertEquals("short", Files.readString(p)); // no residue of the longer old file
    assertEquals(0, tmpCount());
  }

  @Test public void failedMoveKeepsTheTargetAndCleansTheTempFile() throws Exception {
    // target is a directory: bytes are written to the temp, the rename cannot happen -
    // the previous content must stay and no ".tmp" may litter the directory
    Path victim = Files.createDirectories(dir.resolve("victim"));
    Files.writeString(victim.resolve("inner.txt"), "keep me");
    assertThrows(IOException.class,
        () -> AtomicFile.write(victim, "x".getBytes(StandardCharsets.UTF_8)));
    assertEquals("keep me", Files.readString(victim.resolve("inner.txt")));
    assertEquals(0, tmpCount());
  }

  @Test public void missingParentDirectoryFailsWithoutSideEffects() throws Exception {
    Path p = dir.resolve("nope/out.txt");
    assertThrows(IOException.class, () -> AtomicFile.write(p, "x".getBytes(StandardCharsets.UTF_8)));
    assertFalse(Files.exists(dir.resolve("nope")));
    assertEquals(0, tmpCount());
  }

  @Test public void parentThatIsARegularFileFailsAndLeavesItUntouched() throws Exception {
    // the pre-fix launch path ("<jar>/sample.txt"): the parent is the jar FILE
    Path notADir = dir.resolve("app.jar");
    Files.writeString(notADir, "iamazip");
    Path target = notADir.resolve("sample.txt");
    assertThrows(IOException.class,
        () -> AtomicFile.write(target, "x".getBytes(StandardCharsets.UTF_8)));
    assertEquals("iamazip", Files.readString(notADir));
    assertFalse(Files.exists(target));
    assertEquals(0, tmpCount());
  }

  @Test public void writeTextStreamsLinesWithATrailingNewline() throws Exception {
    Path p = dir.resolve("lines.txt");
    AtomicFile.writeText(p, StandardCharsets.UTF_8, java.util.List.of("uno", "caffè", "", "due"));
    assertEquals("uno\ncaffè\n\ndue\n", Files.readString(p));
    assertEquals(0, tmpCount());
  }

  @Test public void writeTextReplacesTheOldContent() throws Exception {
    Path p = dir.resolve("lines.txt");
    Files.writeString(p, "vecchio contenuto molto più lungo\n".repeat(100));
    AtomicFile.writeText(p, StandardCharsets.ISO_8859_1, java.util.List.of("caffè"));
    assertArrayEquals("caffè\n".getBytes(StandardCharsets.ISO_8859_1), Files.readAllBytes(p));
    assertEquals(0, tmpCount());
  }

  @Test public void writeTextTreatsANullLineAsEmptyAndRejectsADirectory() throws Exception {
    Path p = dir.resolve("null.txt");
    AtomicFile.writeText(p, StandardCharsets.UTF_8, java.util.Arrays.asList("a", null, "b"));
    assertEquals("a\n\nb\n", Files.readString(p));
    Path victim = Files.createDirectories(dir.resolve("victim2"));
    Files.writeString(victim.resolve("inner.txt"), "keep me");
    assertThrows(IOException.class,
        () -> AtomicFile.writeText(victim, StandardCharsets.UTF_8, java.util.List.of("x")));
    assertEquals("keep me", Files.readString(victim.resolve("inner.txt")));
    assertEquals(0, tmpCount());
  }

  @Test public void writeTextOfALargeBufferIsExact() throws Exception {
    Path p = dir.resolve("big.txt");
    java.util.List<String> lines = new java.util.ArrayList<>();
    for (int i = 0; i < 50_000; i++) lines.add("riga " + i + " " + "x".repeat(i % 97));
    AtomicFile.writeText(p, StandardCharsets.UTF_8, lines);
    assertEquals(lines, Files.readAllLines(p, StandardCharsets.UTF_8));
    assertEquals(0, tmpCount());
  }

  @Test public void writeTextRefusesARowWithAnEmbeddedLineBreak() throws Exception {
    Path p = dir.resolve("broken.txt");
    Files.writeString(p, "keep me");
    IOException ex = assertThrows(IOException.class,
        () -> AtomicFile.writeText(p, StandardCharsets.UTF_8,
            java.util.List.of("uno", "due\nspezzata")));
    assertTrue(ex.getMessage().contains("line 2"), ex.getMessage());
    assertTrue(ex.getMessage().contains("embedded line break"), ex.getMessage());
    assertEquals("keep me", Files.readString(p));
    assertEquals(0, tmpCount());
  }

  @Test public void writeTextRefusesACharacterTheCharsetCannotRepresent() throws Exception {
    Path p = dir.resolve("strict.txt");
    Files.writeString(p, "keep me");
    IOException ex = assertThrows(IOException.class,
        () -> AtomicFile.writeText(p, StandardCharsets.ISO_8859_1,
            java.util.List.of("caffè", "€")));
    assertTrue(ex.getMessage().contains("not representable"), ex.getMessage());
    assertEquals("keep me", Files.readString(p));
    assertEquals(0, tmpCount());
  }

  @Test public void writeTextWithoutReplaceNeverOverwritesAnExistingFile() throws Exception {
    Path p = dir.resolve("existing.txt");
    Files.writeString(p, "old");
    assertThrows(java.nio.file.FileAlreadyExistsException.class,
        () -> AtomicFile.writeText(p, StandardCharsets.UTF_8,
            java.util.List.of("new"), false));
    assertEquals("old", Files.readString(p));
    assertEquals(0, tmpCount());
  }

  @Test public void writeTextWithoutReplaceCreatesANewFile() throws Exception {
    Path p = dir.resolve("new-only.txt");
    AtomicFile.writeText(p, StandardCharsets.UTF_8, java.util.List.of("one"), false);
    assertEquals("one\n", Files.readString(p));
    assertEquals(0, tmpCount());
  }

  @Test public void writeRecordsWithoutReplaceNeverOverwritesAnExistingFile() throws Exception {
    Path p = dir.resolve("fixed.dat");
    Files.writeString(p, "old");
    assertThrows(java.nio.file.FileAlreadyExistsException.class,
        () -> AtomicFile.writeRecords(p, 2, 1,
            java.util.List.of(new byte[] { 'A', 'B' }), false));
    assertEquals("old", Files.readString(p));
    assertEquals(0, tmpCount());
  }

  @Test public void aSaveFollowsASymlinkAndKeepsIt() throws Exception {
    assumeTrue(posix(), "symlink di test disponibili solo su POSIX");
    Path real = dir.resolve("real.txt");
    Files.writeString(real, "old");
    Path link = dir.resolve("link.txt");
    Files.createSymbolicLink(link, real.getFileName());
    AtomicFile.writeText(link, StandardCharsets.UTF_8, java.util.List.of("new"));
    assertTrue(Files.isSymbolicLink(link));
    assertEquals("new\n", Files.readString(real));
    assertEquals(0, tmpCount());
  }

  // ---- attributi del file salvato (permessi) ----

  @Test public void aNewFileIsCreatedAsA0644File() throws Exception {
    // il temp file nasce 0600: senza il fix il file salvato restava privato
    assumeTrue(posix(), "permessi POSIX non disponibili");
    Set<PosixFilePermission> want = mode0644(dir);
    Path p = dir.resolve("new.txt");
    AtomicFile.write(p, "x".getBytes(StandardCharsets.UTF_8));
    Set<PosixFilePermission> perms = Files.getPosixFilePermissions(p);
    assertEquals(want, perms); // 0644, ridotto dalla umask se piu' stretta
    assertTrue(perms.contains(PosixFilePermission.OWNER_READ));
    assertTrue(perms.contains(PosixFilePermission.OWNER_WRITE));
    assertFalse(perms.contains(PosixFilePermission.OWNER_EXECUTE));
    assertFalse(perms.contains(PosixFilePermission.GROUP_WRITE));
    assertFalse(perms.contains(PosixFilePermission.OTHERS_WRITE));
  }

  @Test public void aNewTextFileIsCreatedAsA0644File() throws Exception {
    assumeTrue(posix(), "permessi POSIX non disponibili");
    Path p = dir.resolve("new-lines.txt");
    AtomicFile.writeText(p, StandardCharsets.UTF_8, java.util.List.of("uno", "due"));
    assertEquals(mode0644(dir), Files.getPosixFilePermissions(p));
  }

  @Test public void overwritingKeepsThePermissionsOfTheOriginalFile() throws Exception {
    assumeTrue(posix(), "permessi POSIX non disponibili");
    Path p = dir.resolve("keep.txt");
    Files.writeString(p, "vecchio contenuto");
    Set<PosixFilePermission> mode = PosixFilePermissions.fromString("rw-r-----");
    Files.setPosixFilePermissions(p, mode);
    AtomicFile.write(p, "nuovo".getBytes(StandardCharsets.UTF_8));
    assertEquals("nuovo", Files.readString(p));
    assertEquals(mode, Files.getPosixFilePermissions(p));
  }

  @Test public void overwritingWithWriteTextKeepsThePermissionsToo() throws Exception {
    assumeTrue(posix(), "permessi POSIX non disponibili");
    Path p = dir.resolve("keep-lines.txt");
    Files.writeString(p, "vecchio\nripetuto\n");
    Set<PosixFilePermission> mode = PosixFilePermissions.fromString("rw-rw-r--");
    Files.setPosixFilePermissions(p, mode);
    AtomicFile.writeText(p, StandardCharsets.UTF_8, java.util.List.of("nuovo"));
    assertEquals(mode, Files.getPosixFilePermissions(p));
  }

  @Test public void aReadOnlyFileStaysReadOnlyAfterTheSave() throws Exception {
    // su POSIX il rename in una directory scrivibile sostituisce anche un file
    // 0444: i permessi devono tornare quelli di prima, non 0644
    assumeTrue(posix(), "permessi POSIX non disponibili");
    Path p = dir.resolve("ro.txt");
    Files.writeString(p, "old");
    Set<PosixFilePermission> mode = PosixFilePermissions.fromString("r--r--r--");
    Files.setPosixFilePermissions(p, mode);
    AtomicFile.write(p, "new".getBytes(StandardCharsets.UTF_8));
    assertEquals("new", Files.readString(p));
    assertEquals(mode, Files.getPosixFilePermissions(p));
    assertEquals(0, tmpCount());
  }

  @Test public void anUnreadableAttributeNeverFailsTheSave() throws Exception {
    // copy() e' best effort: un attributo rifiutato (privilegi, vista assente)
    // non deve mai far fallire il salvataggio
    Path p = dir.resolve("plain.txt");
    Path tmp = Files.createTempFile(dir, ".plain.", ".tmp");
    Files.writeString(p, "x");
    FileAttributes.copy(p, tmp); // non lancia
    FileAttributes.copy(dir.resolve("missing.txt"), tmp); // target assente: no-op
    FileAttributes.deleteQuietly(tmp);
    assertFalse(Files.exists(tmp));
  }

  /** The mode a file created asking for 0644 gets: 0644, or less with a strict umask. */
  private static Set<PosixFilePermission> mode0644(Path dir) throws IOException {
    Path ref = Files.createTempFile(dir, ".mode-ref", ".tmp",
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-r--r--")));
    try {
      return Files.getPosixFilePermissions(ref);
    } finally {
      Files.deleteIfExists(ref);
    }
  }

  private boolean posix() {
    try {
      return Files.getFileStore(dir).supportsFileAttributeView(PosixFileAttributeView.class);
    } catch (IOException e) {
      return false;
    }
  }

  private long tmpCount() throws IOException {
    try (Stream<Path> s = Files.list(dir)) {
      return s.filter(f -> f.getFileName().toString().endsWith(".tmp")).count();
    }
  }
}
