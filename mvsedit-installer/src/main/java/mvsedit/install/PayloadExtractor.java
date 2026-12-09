package mvsedit.install;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

/**
 * Estrae una risorsa del jar dell'installer in un file, in modo atomico.
 *
 * <p>Il payload (il jar dell'editor, l'icona) va prima scritto in un file
 * temporaneo nella <b>stessa cartella</b> del target e poi spostato con
 * {@link StandardCopyOption#ATOMIC_MOVE}: un disco pieno, un'interruzione o un
 * errore di lettura lasciano il file precedente intatto, invece di troncarlo.
 * Il file estratto e' leggibile da tutti (0644) come un file creato a mano,
 * mentre il temporaneo di {@link Files#createTempFile} nasce 0600.
 */
public final class PayloadExtractor {
  private PayloadExtractor() {}

  public static void extract(String resource, Path target) throws IOException {
    Path dir = target.getParent();
    if (dir != null) Files.createDirectories(dir);
    Path tmp = dir == null
        ? Files.createTempFile("mvsedit-payload-", ".tmp")
        : Files.createTempFile(dir, "mvsedit-payload-", ".tmp");
    try {
      try (InputStream in = PayloadExtractor.class.getResourceAsStream(resource)) {
        if (in == null) throw new IOException("missing resource: " + resource);
        Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
      }
      makeReadable(tmp);
      try {
        Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException | RuntimeException ex) {
      try { Files.deleteIfExists(tmp); } catch (IOException ignored) { /* best effort */ }
      throw ex;
    }
  }

  /** Best effort: 0644 there where POSIX permissions exist. */
  private static void makeReadable(Path p) {
    try {
      Set<PosixFilePermission> perms = PosixFilePermissions.fromString("rw-r--r--");
      Files.setPosixFilePermissions(p, perms);
    } catch (IOException | UnsupportedOperationException ignored) {
      /* Windows o filesystem senza permessi POSIX: il default va bene */
    }
  }
}
