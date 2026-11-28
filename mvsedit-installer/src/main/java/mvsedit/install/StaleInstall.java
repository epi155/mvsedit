package mvsedit.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Vecchie versioni rimaste nella cartella di installazione.
 *
 * <p>La cartella di installazione non e' versionata (ad esempio
 * {@code ~/.local/share/mvsedit}): estrarre il jar della nuova versione con un
 * altro nome lascerebbe i jar delle versioni precedenti accanto al nuovo, senza
 * che nulla li usi piu'. Il lanciatore punta sempre al jar corrente, quindi
 * l'installazione puo' rimuoverli. La selezione e' pura e testabile; la
 * cancellazione avviene in {@link Installer} ed e' best effort (un jar in uso
 * su Windows puo' non essere cancellabile: si avvisa e si prosegue).
 */
public final class StaleInstall {
  /** Prefisso dei jar dell'editor (le versioni cambiano solo il nome file). */
  static final String JAR_PREFIX = "mvsedit-clone-";
  static final String JAR_SUFFIX = ".jar";

  private StaleInstall() {}

  /**
   * I jar dell'editor presenti in {@code installDir} tranne quello corrente,
   * in ordine di nome. Solo file regolari nella cartella, nessuna ricorsione:
   * il jar dell'applicazione vive sempre nella radice dell'installazione.
   */
  public static List<Path> staleJars(Path installDir, String currentJarName) {
    List<Path> out = new ArrayList<>();
    if (installDir == null || currentJarName == null) return out;
    if (!Files.isDirectory(installDir)) return out;
    try (var entries = Files.list(installDir)) {
      entries.filter(Files::isRegularFile)
          .filter(p -> isEditorJar(p.getFileName().toString()))
          .filter(p -> !p.getFileName().toString().equals(currentJarName))
          .sorted(Comparator.comparing(p -> p.getFileName().toString()))
          .forEach(out::add);
    } catch (IOException e) {
      return out; // best effort: un errore di lettura non deve fermare l'install
    }
    return out;
  }

  /** True per un nome di jar dell'editor ({@code mvsedit-clone-*.jar}). */
  static boolean isEditorJar(String name) {
    return name != null && name.startsWith(JAR_PREFIX) && name.endsWith(JAR_SUFFIX)
        && name.length() > JAR_PREFIX.length() + JAR_SUFFIX.length();
  }
}
