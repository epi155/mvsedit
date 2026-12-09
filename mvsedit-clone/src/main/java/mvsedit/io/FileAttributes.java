package mvsedit.io;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.*;
import java.util.EnumSet;
import java.util.Set;

/**
 * Attributes of a saved file, the ones the file would have had without the
 * write-to-temp-then-rename trick.
 *
 * <p>A <b>new</b> file is created <b>0644</b> (rw-r--r--), narrowed by the
 * process umask when the mask is stricter (umask 077 -> 0600); group and others
 * never get write permission, whatever the mask allows. On Windows the mode
 * does not exist and the temp file simply inherits the directory's ACL, exactly
 * like a file created from scratch.
 *
 * <p>An <b>overwritten</b> file keeps the attributes of the file it replaces,
 * because the rename would otherwise make the temp file's own attributes
 * (0600) those of the saved file: POSIX permissions, group and owner (owner
 * and group only when the platform allows it - they need privileges),
 * read-only/hidden/system/archive and the ACL on Windows, the ACL on the file
 * systems that expose one. Every copy is best effort: an attribute the
 * platform refuses (privileges, unsupported view, network share) is skipped
 * and never fails the save.
 *
 * <p>Pure java.nio, no Swing: headless-testable.
 */
public final class FileAttributes {
  private FileAttributes() {}

  /** Mode requested for a new file (0644); the umask can only narrow it. */
  private static final Set<PosixFilePermission> NEW_FILE =
      PosixFilePermissions.fromString("rw-r--r--");

  /**
   * Massimo numero di <b>code point</b> del prefisso del temporaneo. Con il
   * caso peggiore di 4 byte per code point restano 128 byte, poi il suffisso
   * casuale di {@code createTempFile} e {@code .tmp}: sotto il limite di 255
   * byte dei nomi POSIX anche per un target dal nome lunghissimo.
   */
  private static final int MAX_PREFIX_CODE_POINTS = 32;

  /**
   * Temp file to write a save of {@code target} into (same directory, so the
   * rename stays atomic).
   *
   * <p>New target: created with the new-file mode, so the final file is 0644
   * (umask permitting) instead of the 0600 of a temp file. Existing target:
   * private 0600 while the bytes are written; its own attributes are copied
   * over by {@link #copy(Path, Path)} before the rename, so the file never
   * becomes more readable than it was.
   */
  public static Path tempFile(Path target) throws IOException {
    Path abs = target.toAbsolutePath();
    Path dir = abs.getParent();
    String prefix = tempPrefix(abs);
    if (!Files.exists(abs) && supportsPosix(dir)) {
      try {
        Path tmp = Files.createTempFile(dir, prefix, ".tmp",
            PosixFilePermissions.asFileAttribute(NEW_FILE));
        ensureWritable(tmp);
        return tmp;
      } catch (UnsupportedOperationException e) {
        // no POSIX view after all (or an exotic provider): fall through
      }
    }
    return Files.createTempFile(dir, prefix, ".tmp");
  }

  /** Prefisso del temporaneo, accorciato per non superare NAME_MAX. */
  private static String tempPrefix(Path target) {
    String name = target.getFileName() == null ? "file" : target.getFileName().toString();
    String prefix = "." + name + ".";
    if (prefix.codePointCount(0, prefix.length()) <= MAX_PREFIX_CODE_POINTS) return prefix;
    return prefix.substring(0, prefix.offsetByCodePoints(0, MAX_PREFIX_CODE_POINTS));
  }

  /**
   * Best-effort fsync del temporaneo prima della move atomica: i byte devono
   * essere sul disco, non solo nella cache, prima che il rename li renda
   * visibili. Un filesystem che non supporta {@code force} non fa fallire il
   * salvataggio (la move resta atomica).
   */
  public static void force(Path file) {
    if (file == null) return;
    try (FileChannel ch = FileChannel.open(file, StandardOpenOption.WRITE)) {
      ch.force(true);
    } catch (IOException | RuntimeException ignored) {
      /* best effort */
    }
  }

  /**
   * Best-effort fsync della cartella dopo la move: senza questo un crash puo'
   * perdere la voce di directory anche se il contenuto del file e' sul disco.
   */
  public static void forceDirectory(Path file) {
    if (file == null) return;
    Path dir = file.toAbsolutePath().getParent();
    if (dir == null) return;
    try (FileChannel ch = FileChannel.open(dir, StandardOpenOption.READ)) {
      ch.force(true);
    } catch (IOException | RuntimeException ignored) {
      /* Windows e alcuni provider non permettono di aprire una directory */
    }
  }

  /**
   * Copy the attributes of {@code target} over {@code tmp}; no-op when
   * {@code target} does not exist (a new file keeps the mode it was created
   * with). Best effort, never throws.
   */
  public static void copy(Path target, Path tmp) {
    if (!Files.isRegularFile(target)) return; // new file, or a directory that the move will refuse
    copyPosix(target, tmp);
    copyDos(target, tmp);
    copyAcl(target, tmp);
  }

  /** Delete a temp file that could not be moved; never throws. */
  public static void deleteQuietly(Path tmp) {
    try {
      Files.deleteIfExists(tmp);
      return;
    } catch (IOException | RuntimeException ignored) {
      // a read-only file (Windows) cannot be deleted: clear the flag and retry
    }
    try {
      Files.setAttribute(tmp, "dos:readonly", false);
      Files.deleteIfExists(tmp);
    } catch (IOException | RuntimeException ignored) {
      /* best effort: the temp stays behind, the save already failed */
    }
  }

  /** True when the file system of dir has POSIX permissions. */
  static boolean supportsPosix(Path dir) {
    try {
      return Files.getFileStore(dir).supportsFileAttributeView(PosixFileAttributeView.class);
    } catch (IOException e) {
      return false; // the write will report the real problem (missing dir, ...)
    }
  }

  /**
   * A umask that strips the owner write bit (pathological, but possible) would
   * make the temp file unwritable: fall back to 0600, which is what a new file
   * could be with such a mask anyway.
   */
  private static void ensureWritable(Path tmp) {
    try {
      if (!Files.isWritable(tmp))
        Files.setPosixFilePermissions(tmp, EnumSet.of(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
    } catch (IOException | RuntimeException ignored) {
      /* the write will report it */
    }
  }

  /** Permissions, group and owner (the last two need privileges: skipped). */
  private static void copyPosix(Path from, Path to) {
    try {
      PosixFileAttributeView src = Files.getFileAttributeView(from, PosixFileAttributeView.class);
      PosixFileAttributeView dst = Files.getFileAttributeView(to, PosixFileAttributeView.class);
      if (src == null || dst == null) return;
      PosixFileAttributes a = src.readAttributes();
      try { dst.setGroup(a.group()); } catch (IOException | RuntimeException ignored) { /* privileges */ }
      try { dst.setOwner(a.owner()); } catch (IOException | RuntimeException ignored) { /* privileges */ }
      // permissions last: a chown clears the setuid/setgid bits
      dst.setPermissions(a.permissions());
    } catch (IOException | RuntimeException ignored) {
      /* best effort */
    }
  }

  /** Windows flags: read-only, hidden, system, archive. */
  private static void copyDos(Path from, Path to) {
    try {
      DosFileAttributeView src = Files.getFileAttributeView(from, DosFileAttributeView.class);
      DosFileAttributeView dst = Files.getFileAttributeView(to, DosFileAttributeView.class);
      if (src == null || dst == null) return;
      DosFileAttributes a = src.readAttributes();
      dst.setHidden(a.isHidden());
      dst.setSystem(a.isSystem());
      dst.setArchive(a.isArchive());
      dst.setReadOnly(a.isReadOnly()); // last: it would block the other writes
    } catch (IOException | RuntimeException ignored) {
      /* best effort */
    }
  }

  /** Access control list (Windows; other platforms usually have no view). */
  private static void copyAcl(Path from, Path to) {
    try {
      AclFileAttributeView src = Files.getFileAttributeView(from, AclFileAttributeView.class);
      AclFileAttributeView dst = Files.getFileAttributeView(to, AclFileAttributeView.class);
      if (src == null || dst == null) return;
      dst.setAcl(src.getAcl());
    } catch (IOException | RuntimeException ignored) {
      /* best effort */
    }
  }
}
