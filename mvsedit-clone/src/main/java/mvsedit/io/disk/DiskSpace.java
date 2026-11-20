package mvsedit.io.disk;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Spazio disponibile per l'EDIT su disco: journal nella cartella di swap e
 * file temporaneo di salvataggio nella cartella del file.
 *
 * <p>Puro e headless-testabile salvo le due chiamate a {@link Files}: la
 * decisione (soglie) e' separata in {@link #decide} per i test.
 */
public final class DiskSpace {
  /** Sotto questo journal non vale la pena offrire l'EDIT su disco. */
  public static final long MIN_JOURNAL = 64L * 1024 * 1024;
  /** Margine lasciato libero nella cartella di swap. */
  public static final long SWAP_RESERVE = 256L * 1024 * 1024;
  /** Margine lasciato libero nella cartella del file (copia di salvataggio). */
  public static final long SAVE_RESERVE = 64L * 1024 * 1024;

  /** Esito della verifica. */
  public static final class Plan {
    public final boolean possible;
    public final long journalCap;
    public final long freeSwap;
    public final long freeTarget;

    Plan(boolean possible, long journalCap, long freeSwap, long freeTarget) {
      this.possible = possible;
      this.journalCap = journalCap;
      this.freeSwap = freeSwap;
      this.freeTarget = freeTarget;
    }
  }

  private DiskSpace() {}

  /**
   * Regola: journal utile = spazio libero nello swap meno il margine, al
   * massimo la dimensione del file (non si modifica piu' testo di cosi');
   * serve almeno {@link #MIN_JOURNAL}. Il salvataggio richiede una copia
   * temporanea del file nella sua cartella: se non c'e' spazio, l'EDIT su disco
   * non viene offerto.
   */
  public static Plan decide(long freeSwap, long freeTarget, long fileSize) {
    long usableSwap = Math.max(0, freeSwap - SWAP_RESERVE);
    long cap = Math.min(usableSwap, Math.max(MIN_JOURNAL, fileSize));
    boolean saveRoom = freeTarget >= fileSize + SAVE_RESERVE
        || (fileSize < 0 && freeTarget >= SAVE_RESERVE);
    boolean possible = usableSwap >= MIN_JOURNAL && saveRoom;
    return new Plan(possible, possible ? cap : 0, freeSwap, freeTarget);
  }

  /** Verifica sul filesystem (crea la cartella di swap se manca). */
  public static Plan check(Path file, Path swapDir) {
    long size;
    try {
      size = Files.size(file);
    } catch (IOException e) {
      return new Plan(false, 0, 0, 0);
    }
    try {
      Files.createDirectories(swapDir);
    } catch (IOException | RuntimeException e) {
      return new Plan(false, 0, 0, 0);
    }
    long freeSwap;
    try {
      freeSwap = storeSpace(swapDir);
    } catch (IOException | RuntimeException e) {
      return new Plan(false, 0, 0, 0);
    }
    long freeTarget;
    try {
      Path dir = file.toAbsolutePath().getParent();
      freeTarget = storeSpace(dir == null ? Path.of(".") : dir);
    } catch (IOException | RuntimeException e) {
      freeTarget = 0;
    }
    return decide(freeSwap, freeTarget, size);
  }

  private static long storeSpace(Path dir) throws IOException {
    FileStore fs = Files.getFileStore(dir);
    return fs.getUsableSpace();
  }
}
