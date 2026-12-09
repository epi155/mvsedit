package mvsedit.install;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

/**
 * Scritture atomiche dell'installer: temporaneo nella stessa cartella, poi
 * move atomico. Un'interruzione non lascia mai un file di configurazione
 * troncato (profilo, {@code mimeapps.list}, desktop entry, icona).
 *
 * <p>Un target che e' un symlink viene risolto e il link resta: si scrive il
 * file puntato. I permessi del file esistente vengono conservati; un file nuovo
 * nasce 0644 (umask permettendo).
 */
final class InstallFiles {
  private InstallFiles() {}

  /** Percorso reale da scrivere: segue i symlink e risolve la cartella. */
  static Path resolved(Path p) {
    Path abs = p.toAbsolutePath();
    try {
      if (Files.exists(abs)) return abs.toRealPath();
      Path parent = abs.getParent();
      if (parent != null) return parent.toRealPath().resolve(abs.getFileName());
    } catch (IOException | RuntimeException ignored) {
      /* link pendente o provider esotico: si tiene il path com'e' */
    }
    return abs;
  }

  static void writeString(Path target, String text) throws IOException {
    writeString(target, text, StandardCharsets.UTF_8, false);
  }

  static void writeString(Path target, String text, Charset cs) throws IOException {
    writeString(target, text, cs, false);
  }

  /**
   * Scrittura per i file personali (profili di shell): un file nuovo nasce
   * 0600, non 0644, perche' puo' contenere variabili private; un file
   * esistente mantiene i suoi permessi.
   */
  static void writePrivate(Path target, String text) throws IOException {
    writeString(target, text, StandardCharsets.UTF_8, true);
  }

  private static void writeString(Path target, String text, Charset cs,
      boolean privateNew) throws IOException {
    writeBytes(target, text.getBytes(cs), privateNew);
  }

  static void writeBytes(Path target, byte[] bytes) throws IOException {
    writeBytes(target, bytes, false);
  }

  private static void writeBytes(Path target, byte[] bytes, boolean privateNew)
      throws IOException {
    Path abs = resolved(target);
    Path dir = abs.getParent();
    if (dir == null) throw new IOException("no parent directory: " + target);
    Files.createDirectories(dir);
    Path tmp = Files.createTempFile(dir, ".mvsedit-", ".tmp");
    try {
      Files.write(tmp, bytes);
      copyPermissions(abs, tmp, privateNew);
      move(tmp, abs);
      tmp = null;
    } finally {
      if (tmp != null) Files.deleteIfExists(tmp);
    }
  }

  /** Copia un file (icona, payload) con lo stesso schema atomico. */
  static void copy(Path source, Path target) throws IOException {
    Path abs = resolved(target);
    Path dir = abs.getParent();
    if (dir == null) throw new IOException("no parent directory: " + target);
    Files.createDirectories(dir);
    Path tmp = Files.createTempFile(dir, ".mvsedit-", ".tmp");
    try (InputStream in = Files.newInputStream(source)) {
      Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
      copyPermissions(abs, tmp, false);
      move(tmp, abs);
      tmp = null;
    } finally {
      if (tmp != null) Files.deleteIfExists(tmp);
    }
  }

  private static void move(Path tmp, Path target) throws IOException {
    try {
      Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException e) {
      Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  /**
   * Permessi (e, quando possibile, owner/group) del file sostituito; per un
   * file nuovo 0644, oppure 0600 quando e' privato. Best effort: Windows e i
   * filesystem senza POSIX ignorano.
   */
  private static void copyPermissions(Path existing, Path tmp, boolean privateNew) {
    try {
      if (Files.exists(existing)) {
        PosixFileAttributeView src =
            Files.getFileAttributeView(existing, PosixFileAttributeView.class);
        PosixFileAttributeView dst =
            Files.getFileAttributeView(tmp, PosixFileAttributeView.class);
        if (src != null && dst != null) {
          PosixFileAttributes a = src.readAttributes();
          try { dst.setOwner(a.owner()); } catch (IOException | RuntimeException ignored) { }
          try { dst.setGroup(a.group()); } catch (IOException | RuntimeException ignored) { }
          dst.setPermissions(a.permissions());
          return;
        }
      }
      Set<PosixFilePermission> mode = PosixFilePermissions.fromString(
          privateNew ? "rw-------" : "rw-r--r--");
      Files.setPosixFilePermissions(tmp, mode);
    } catch (IOException | RuntimeException ignored) {
      /* niente POSIX: il file resta con i permessi di default */
    }
  }
}
