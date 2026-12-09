package mvsedit.edit;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Registro delle istanze dell'applicazione, una per JVM (una per finestra).
 *
 * <p>Ogni istanza crea {@code <id>.lock} e ne tiene il {@link FileLock}: il lock
 * e' la prova di vita, non il PID (che puo' essere riusato). All'uscita il file
 * viene rimosso; dopo un crash resta, ma la sua liveness e' falsa perche' il
 * lock e' stato rilasciato dal sistema operativo e la prossima scansione lo
 * elimina. L'id non contiene l'host: l'host e' scritto nell'intestazione di
 * lock e chiave pubblica, cosi' i file di un'altra macchina che condivide la
 * home non vengono mai scambiati per residui.
 *
 * <p>La directory e' iniettabile, quindi la classe e' headless-testabile.
 */
public final class InstanceRegistry {
  /** Intestazione scritta nel lock e nella chiave pubblica: registra l'host. */
  static final String MAGIC = "MVSINST";
  static final String VERSION = "1";

  private final Path dir;
  private final String host;
  private final String id;
  private final KeyPair keys;
  private Path lockFile;
  private Path pubFile;
  private FileChannel channel;
  private FileLock lock;
  private boolean closed;

  private InstanceRegistry(Path dir, String host, String id, KeyPair keys) {
    this.dir = dir;
    this.host = host;
    this.id = id;
    this.keys = keys;
  }

  /** Crea la directory, sceglie un id libero e prende il lock della propria istanza. */
  public static InstanceRegistry open(Path dir) throws IOException {
    Files.createDirectories(dir);
    dirPerms(dir);
    String host = hostName();
    KeyPair keys;
    try {
      keys = ClipCrypto.generateKeyPair();
    } catch (GeneralSecurityException e) {
      throw new IOException("Cannot create the instance key: " + e.getMessage(), e);
    }
    SecureRandom rnd = new SecureRandom();
    for (int attempt = 0; attempt < 16; attempt++) {
      StringBuilder hex = new StringBuilder();
      for (int i = 0; i < 4; i++) hex.append(String.format("%02x", rnd.nextInt(256)));
      String id = ProcessHandle.current().pid() + "-" + hex;
      Path f = dir.resolve(id + ".lock");
      FileChannel ch;
      try {
        // CREATE_NEW e' gia' il controllo atomico: il vecchio exists()+open
        // poteva perdere la corsa con un'altra istanza e far fallire l'avvio.
        ch = FileChannel.open(f, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
      } catch (FileAlreadyExistsException e) {
        continue; // id gia' preso nel frattempo: se ne prova un altro
      }
      filePerms(f);
      try {
        FileLock l = ch.tryLock();
        if (l == null) { ch.close(); continue; }
        InstanceRegistry r = new InstanceRegistry(dir, host, id, keys);
        r.lockFile = f;
        r.pubFile = dir.resolve(id + ".pub");
        r.channel = ch;
        r.lock = l;
        try {
          // L'host nel lock serve alle altre macchine (home condivisa): un lock
          // di un altro host non va mai rimosso, perche' la sua liveness non e'
          // verificabile da qui. force(true): un'altra macchina deve vederlo
          // subito, non dopo la chiusura del canale.
          writeIdentity(ch, host);
          r.publishPublicKey();
        } catch (IOException | GeneralSecurityException e) {
          r.close();
          throw new IOException("Cannot publish the instance key: " + e.getMessage(), e);
        }
        return r;
      } catch (OverlappingFileLockException e) {
        ch.close();
      }
    }
    throw new IOException("Cannot register the editor instance in " + dir);
  }

  public String id() { return id; }

  public String host() { return host; }

  /** Directory del registro (lock e chiavi pubbliche delle istanze). */
  public Path dir() { return dir; }

  /** Chiave pubblica di questa istanza (X.509 Base64). */
  public String publicKeyB64() {
    try {
      return ClipCrypto.encodePublic(keys.getPublic());
    } catch (GeneralSecurityException e) {
      return null;
    }
  }

  /** Chiave privata dell'istanza (mai scritta su disco). */
  public java.security.PrivateKey privateKey() { return keys.getPrivate(); }

  /**
   * Chiave pubblica di un'istanza viva (X.509 Base64), oppure null se il file
   * non c'e' o non e' leggibile. L'id arriva da {@link #aliveIds()}. Il formato
   * nuovo porta una riga d'intestazione con l'host; i file della versione
   * precedente (solo chiave) restano leggibili.
   */
  public String publicKeyB64(String instanceId) {
    if (instanceId == null) return null;
    if (instanceId.equals(id)) return publicKeyB64();
    Path p = dir.resolve(instanceId + ".pub");
    try {
      if (!Files.isRegularFile(p)) return null;
      List<String> lines = Files.readAllLines(p, StandardCharsets.US_ASCII);
      if (lines.isEmpty()) return null;
      String key = isIdentityLine(lines.get(0))
          ? (lines.size() > 1 ? lines.get(1).trim() : "")
          : String.join("\n", lines).trim();
      return key.isEmpty() ? null : key;
    } catch (IOException e) {
      return null;
    }
  }

  /**
   * Scrive la chiave pubblica in modo atomico: un'altra istanza che legge il
   * file nello stesso momento vede la versione vecchia o quella nuova, mai un
   * file troncato. Il temporaneo e' nella stessa directory (rename atomico) ed
   * e' gia' 0600.
   */
  private void publishPublicKey() throws IOException, GeneralSecurityException {
    String pub = ClipCrypto.encodePublic(keys.getPublic());
    String content = MAGIC + " " + VERSION + " " + host + "\n" + pub + "\n";
    Path tmp = Files.createTempFile(dir, ".pub-", ".tmp");
    boolean moved = false;
    try {
      Files.writeString(tmp, content, StandardCharsets.US_ASCII,
          StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
      filePerms(tmp);
      try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
        ch.force(true);
      }
      try {
        Files.move(tmp, pubFile, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      } catch (java.nio.file.AtomicMoveNotSupportedException e) {
        Files.move(tmp, pubFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      }
      moved = true;
    } finally {
      if (!moved) deleteQuietly(tmp);
    }
  }

  /**
   * Id delle istanze vive in questo momento (questa compresa). I lock rilasciati
   * da processi morti <b>di questa macchina</b> vengono eliminati qui, come
   * effetto collaterale. Un lock o una chiave di un altro host non viene mai
   * toccato: la liveness di un'altra macchina non e' verificabile da qui, e
   * l'id resta fra i vivi (prudenza: le clipboard che lo nominano non vengono
   * raccolte).
   */
  public List<String> aliveIds() {
    List<String> out = new ArrayList<>();
    if (!closed) out.add(id); // questa istanza: il proprio lock non e' riacquisibile
    if (!Files.isDirectory(dir)) return out;
    try (var stream = Files.list(dir)) {
      List<Path> files = new ArrayList<>();
      stream.forEach(files::add);
      for (Path f : files) {
        String name = f.getFileName().toString();
        if (name.endsWith(".lock")) {
          String other = name.substring(0, name.length() - ".lock".length());
          if (other.equals(id)) continue;
          String otherHost = hostOfLock(f);
          if (isForeign(otherHost)) {
            out.add(other); // altra macchina: non si cancella e si considera viva
            continue;
          }
          if (isAlive(f)) out.add(other);
          else {
            deleteQuietly(f);
            deleteQuietly(dir.resolve(other + ".pub")); // lock morto: chiave orfana
          }
        }
      }
      // chiavi pubbliche rimaste senza lock (crash fra lock e cleanup)
      for (Path f : files) {
        String name = f.getFileName().toString();
        if (!name.endsWith(".pub")) continue;
        String other = name.substring(0, name.length() - ".pub".length());
        if (other.equals(id) || Files.exists(dir.resolve(other + ".lock"))) continue;
        if (isForeign(hostOfPub(f))) continue; // chiave di un'altra macchina: intatta
        deleteQuietly(f);
      }
    } catch (IOException ignored) {
      // scansione best-effort: in caso di errore si tiene solo la propria istanza
    }
    return out;
  }

  /** True quando l'host letto dal file e' noto e diverso dal nostro. */
  private boolean isForeign(String otherHost) {
    return otherHost != null && !otherHost.isEmpty() && !otherHost.equals(host);
  }

  /** Scrive {@code MVSINST 1 <host>} nel lock e forza la visibilità su disco. */
  private static void writeIdentity(FileChannel ch, String host) throws IOException {
    byte[] line = (MAGIC + " " + VERSION + " " + host + "\n").getBytes(StandardCharsets.US_ASCII);
    ByteBuffer b = ByteBuffer.wrap(line);
    while (b.hasRemaining()) ch.write(b);
    ch.force(true);
  }

  /** True quando la riga e' l'intestazione {@code MVSINST 1 ...}. */
  private static boolean isIdentityLine(String line) {
    if (line == null) return false;
    String[] t = line.trim().split(" ", 3);
    return t.length >= 2 && MAGIC.equals(t[0]) && VERSION.equals(t[1]);
  }

  /** Host registrato nel lock, oppure null per un file della versione precedente. */
  static String hostOfLock(Path lock) {
    return hostOf(lock);
  }

  /** Host registrato nella chiave pubblica, oppure null per un file vecchio. */
  static String hostOfPub(Path pub) {
    return hostOf(pub);
  }

  private static String hostOf(Path p) {
    try {
      if (!Files.isRegularFile(p)) return null;
      List<String> lines = Files.readAllLines(p, StandardCharsets.US_ASCII);
      if (lines.isEmpty() || !isIdentityLine(lines.get(0))) return null;
      String[] t = lines.get(0).trim().split(" ", 3);
      return t.length < 3 ? "" : t[2].trim();
    } catch (IOException | RuntimeException e) {
      return null;
    }
  }

  private static boolean isAlive(Path f) {
    try (FileChannel ch = FileChannel.open(f, StandardOpenOption.WRITE)) {
      FileLock l = ch.tryLock();
      if (l == null) return true; // qualcuno lo tiene: viva
      l.release();
      return false;
    } catch (OverlappingFileLockException e) {
      return true; // tenuto da questa JVM
    } catch (IOException e) {
      return true; // non verificabile: prudenza, non cancellare nulla
    }
  }

  /** Rilascia il lock e rimuove il file (best-effort, idempotente). */
  public void close() {
    if (closed) return;
    closed = true;
    try { if (lock != null) lock.release(); } catch (IOException ignored) { /* gia' rilasciato */ }
    try { if (channel != null) channel.close(); } catch (IOException ignored) { /* chiuso */ }
    deleteQuietly(pubFile);  // la chiave pubblica non serve piu'
    deleteQuietly(lockFile); // dopo la chiusura del channel: su Windows il file e' ancora aperto
  }

  private static void deleteQuietly(Path p) {
    if (p == null) return;
    try { Files.deleteIfExists(p); } catch (IOException ignored) { /* in uso o gia' sparito */ }
  }

  /** Nome host normalizzato (senza spazi), o "unknown". */
  public static String hostName() {
    String h = null;
    try {
      h = java.net.InetAddress.getLocalHost().getHostName();
    } catch (Exception ignored) { /* risoluzione non disponibile */ }
    if (h == null || h.isBlank()) h = System.getenv("COMPUTERNAME");
    if (h == null || h.isBlank()) h = System.getenv("HOSTNAME");
    if (h == null || h.isBlank()) h = "unknown";
    String t = h.trim().replaceAll("[^A-Za-z0-9_.-]", "_");
    return t.isEmpty() ? "unknown" : t;
  }

  private static void dirPerms(Path p) {
    try {
      Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwx------"));
    } catch (IOException | UnsupportedOperationException ignored) { /* Windows */ }
  }

  private static void filePerms(Path p) {
    try {
      Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rw-------"));
    } catch (IOException | UnsupportedOperationException ignored) { /* Windows */ }
  }
}
