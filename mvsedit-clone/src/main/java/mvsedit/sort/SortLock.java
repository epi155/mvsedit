package mvsedit.sort;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lock esclusivo dello spazio di swap del merge esterno del SORT.
 *
 * <p>Due SORT concorrenti (anche due finestre in JVM diverse) leggerebbero lo
 * stesso spazio libero e, pianificandolo entrambi, lo esaurirebbero a meta'
 * merge: il primo finisce, il secondo no. Il lock serializza i merge: chi non
 * lo prende subito riceve un messaggio "riprova piu' tardi" e non tocca il
 * buffer.
 *
 * <p>Il lock e' un {@link FileLock} su {@value #FILE_NAME} nella cartella di
 * swap: la prova di vita e' il lock del sistema operativo, non il PID (che puo'
 * essere riusato). Dopo un crash il file resta, ma il lock e' stato rilasciato
 * dal sistema operativo e la prossima acquisizione lo riusa.
 *
 * <p>Il file <b>non viene cancellato</b> al rilascio di proposito: cancellarlo
 * mentre un altro processo ha gia' aperto lo stesso inode ma non ha ancora
 * preso il lock permetterebbe a un terzo processo di creare un file nuovo e
 * prendere un secondo lock, rompendo la mutua esclusione. Un file piccolo e
 * persistente nella cartella di swap e' il prezzo corretto.
 *
 * <p>Il nome fisso non e' un file temporaneo {@code O_EXCL}: in una cartella
 * condivisa un symlink preesistente non va mai seguito, per non troncare il
 * file puntato ({@link LinkOption#NOFOLLOW_LINKS}).
 *
 * <p>Nella stessa JVM un secondo tentativo si ferma su un insieme statico
 * <b>prima</b> di aprire il file: su POSIX chiudere un secondo descrittore
 * dello stesso file puo' rilasciare il lock {@code fcntl} dell'intero processo.
 *
 * <p>Headless-testabile: la cartella e' iniettabile e non tocca Swing.
 */
public final class SortLock implements AutoCloseable {
  /** Nome del file di lock dentro la cartella di swap. */
  public static final String FILE_NAME = "sort-space.lck";
  static final String MAGIC = "MVSSORT";
  static final String VERSION = "1";

  /**
   * Serializzazione dentro la stessa JVM. Su POSIX chiudere un secondo
   * descrittore dello stesso file puo' rilasciare il lock fcntl del processo:
   * un tentativo concorrente non deve nemmeno aprire il file, quindi si ferma
   * qui prima di toccarlo.
   */
  private static final Set<Path> HELD = ConcurrentHashMap.newKeySet();

  private final Path key;
  private final Path file;
  private final FileChannel channel;
  private final FileLock lock;
  private boolean closed;

  private SortLock(Path key, Path file, FileChannel channel, FileLock lock) {
    this.key = key;
    this.file = file;
    this.channel = channel;
    this.lock = lock;
  }

  /**
   * Prova a prendere il lock della cartella di swap, senza attendere.
   *
   * @return il lock, oppure {@code null} se un altro SORT (stessa JVM o un
   *         altro processo) lo sta tenendo
   * @throws IOException se il file di lock non puo' essere creato o scritto
   */
  public static SortLock tryAcquire(Path dir) throws IOException {
    if (dir == null) throw new IOException("swap directory not set");
    Files.createDirectories(dir);
    SortFiles.secureDir(dir);
    // La chiave dell'insieme statico segue la directory reale: due finestre
    // della stessa JVM non devono poterla nominare in due modi diversi.
    Path realDir;
    try {
      realDir = dir.toRealPath();
    } catch (IOException | RuntimeException e) {
      realDir = dir.toAbsolutePath().normalize();
    }
    Path f = realDir.resolve(FILE_NAME);
    Path key = f;
    if (!HELD.add(key)) return null;
    boolean ok = false;
    try {
      // NOFOLLOW_LINKS: mai scrivere attraverso un symlink in una cartella
      // condivisa. Un provider che non lo supporta ripiega sull'apertura
      // normale (come SortFiles.openWrite), invece di rifiutare ogni SORT.
      FileChannel ch;
      try {
        ch = FileChannel.open(f, StandardOpenOption.CREATE,
            StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
      } catch (UnsupportedOperationException e) {
        ch = FileChannel.open(f, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
      }
      SortFiles.secureFile(f);
      FileLock l;
      try {
        l = ch.tryLock();
      } catch (OverlappingFileLockException e) {
        closeQuietly(ch);
        return null; // tenuto da questa JVM: un altro SORT e' in corso
      } catch (IOException | RuntimeException e) {
        closeQuietly(ch);
        throw e;
      }
      if (l == null) {
        closeQuietly(ch);
        return null;
      }
      try {
        writeIdentity(ch);
      } catch (IOException | RuntimeException e) {
        try { l.release(); } catch (IOException ignored) { /* best effort */ }
        closeQuietly(ch);
        throw e;
      }
      SortLock held = new SortLock(key, f, ch, l);
      ok = true;
      return held;
    } finally {
      if (!ok) HELD.remove(key);
    }
  }

  /** File di lock (per i test e per la diagnostica). */
  public Path path() { return file; }

  /** True finche' il lock e' tenuto. */
  public boolean isHeld() { return !closed; }

  @Override public void close() {
    if (closed) return;
    closed = true;
    try { if (lock != null) lock.release(); } catch (IOException ignored) { /* best effort */ }
    closeQuietly(channel);
    HELD.remove(key);
    // Il file resta: vedi il commento della classe.
  }

  /** Scrive {@code MVSSORT 1 <pid>} e forza la visibilita' su disco. */
  private static void writeIdentity(FileChannel ch) throws IOException {
    ch.truncate(0);
    ch.position(0);
    byte[] line = (MAGIC + " " + VERSION + " "
        + ProcessHandle.current().pid() + "\n").getBytes(StandardCharsets.US_ASCII);
    ByteBuffer b = ByteBuffer.wrap(line);
    while (b.hasRemaining()) ch.write(b);
    ch.force(true);
  }

  private static void closeQuietly(FileChannel ch) {
    try { if (ch != null) ch.close(); } catch (IOException ignored) { /* best effort */ }
  }
}
