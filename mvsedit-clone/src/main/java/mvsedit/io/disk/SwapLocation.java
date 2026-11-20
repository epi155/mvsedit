package mvsedit.io.disk;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Cartella del journal di EDIT su disco: {@code --swap-dir}, altrimenti la
 * variabile d'ambiente {@code MVSEDIT_SWAP_DIR}, altrimenti la cartella
 * temporanea di sistema ({@code java.io.tmpdir}) oppure, se questa e' su un
 * filesystem in RAM, {@code ~/.mvsedit/swap}.
 *
 * <p>Serve a mandare lo swap su un disco vero quando la cartella di default
 * (o {@code /tmp}) e' un ramdisk: lo scopo del journal e' superare la RAM, non
 * consumarla. La directory indicata deve <b>esistere ed essere scrivibile</b>:
 * un {@code --swap-dir} non valido e' un errore d'uso (non si ripiega in
 * silenzio su un'altra cartella), mentre una variabile d'ambiente non valida
 * viene ignorata con un avviso e si usa il default.
 *
 * <p>La guardia sul ramdisk vale solo per il default: {@code --swap-dir /tmp} o
 * {@code MVSEDIT_SWAP_DIR=/tmp} sono scelte esplicite e vengono rispettate.
 *
 * <p>La logica di scelta ({@link #pick}, {@link #chooseDefault},
 * {@link #ramBacked}) e' pura e testabile senza display.
 */
public final class SwapLocation {
  /** Variabile d'ambiente con la cartella di swap. */
  public static final String ENV = "MVSEDIT_SWAP_DIR";

  private static volatile Path cliDir;

  private SwapLocation() {}

  /** Scelta: cartella del journal piu' l'eventuale avviso sull'ambiente. */
  public static final class Choice {
    public final Path dir;
    public final String warning;
    Choice(Path dir, String warning) {
      this.dir = dir;
      this.warning = warning;
    }
  }

  /** Cartella storica sotto la home, ripiego del default (e da ripulire). */
  public static Path homeDir() {
    String home = System.getProperty("user.home", ".");
    return Path.of(home, ".mvsedit", "swap");
  }

  /**
   * Cartella standard: {@code java.io.tmpdir} se esiste, si puo' scrivere e non
   * e' un filesystem in RAM; altrimenti {@code ~/.mvsedit/swap}.
   */
  public static Path defaultDir() {
    Path tmp = null;
    try {
      String t = System.getProperty("java.io.tmpdir");
      if (t != null && !t.isBlank()) tmp = Path.of(t);
    } catch (RuntimeException ignored) { /* proprieta' non valida */ }
    return chooseDefault(tmp, storeType(tmp), homeDir());
  }

  /**
   * Regola pura del default: {@code tmp} se utilizzabile e non in RAM,
   * altrimenti la cartella sotto la home.
   */
  public static Path chooseDefault(Path tmp, String tmpType, Path home) {
    if (tmp == null || !usable(tmp)) return home;
    if (ramBacked(tmpType)) return home;
    return tmp.toAbsolutePath().normalize();
  }

  /** True per i filesystem che vivono in RAM ({@code tmpfs}, {@code ramfs}). */
  public static boolean ramBacked(String type) {
    if (type == null) return false;
    String t = type.trim().toLowerCase(Locale.ROOT);
    return t.equals("tmpfs") || t.equals("ramfs");
  }

  /** Tipo del filesystem di {@code dir}, oppure null se non determinabile. */
  public static String storeType(Path dir) {
    if (dir == null) return null;
    try {
      return Files.getFileStore(dir).type();
    } catch (IOException | RuntimeException e) {
      return null;
    }
  }

  /** {@code --swap-dir}: gia' validato dal parser della riga di comando. */
  public static void setCli(Path dir) {
    cliDir = dir == null ? null : dir.toAbsolutePath().normalize();
  }

  /** Cartella effettiva del journal (priorita': CLI, ambiente, default). */
  public static Path resolve() {
    return pick(cliDir, System.getenv(ENV), defaultDir()).dir;
  }

  /** Avviso sull'ultima risoluzione (ambiente non valido), oppure null. */
  public static String warning() {
    return pick(cliDir, System.getenv(ENV), defaultDir()).warning;
  }

  /**
   * Priorita' pura: {@code cli} (se dato, gia' validato), poi {@code env} se e'
   * una cartella esistente e scrivibile, poi {@code fallback}.
   */
  public static Choice pick(Path cli, String env, Path fallback) {
    if (cli != null) return new Choice(cli.toAbsolutePath().normalize(), null);
    if (env != null && !env.isBlank()) {
      Path d = null;
      try {
        d = Path.of(env.trim()).toAbsolutePath().normalize();
      } catch (RuntimeException ignored) { /* percorso non valido */ }
      if (usable(d)) return new Choice(d, null);
      return new Choice(fallback, ENV + " ignored: not an existing writable directory: "
          + env.trim());
    }
    return new Choice(fallback, null);
  }

  /** True quando {@code dir} esiste, e' una cartella e si puo' scrivere. */
  public static boolean usable(Path dir) {
    try {
      return dir != null && Files.isDirectory(dir) && Files.isWritable(dir);
    } catch (RuntimeException e) {
      return false;
    }
  }
}
