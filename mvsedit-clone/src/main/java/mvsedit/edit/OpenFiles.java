package mvsedit.edit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Registro dei file aperti in <b>modifica</b>, condiviso fra le finestre
 * dell'applicazione (JVM separate). Directory di default:
 * {@code ~/.mvsedit/open}; un file {@code <istanza>.files} per finestra.
 *
 * <p>Ogni finestra scrive (in modo atomico) l'elenco dei path canonici dei
 * propri tab in EDIT; i tab in VIEW non entrano nel registro, perche' non
 * possono sovrascrivere nulla. Prima di aprire un file, {@link #otherOwners}
 * dice quali altre finestre <b>vive</b> lo stanno gia' modificando: la vita di
 * un'istanza e' provata dal {@link java.nio.channels.FileLock FileLock} di
 * {@link InstanceRegistry}, non dal PID, quindi i file di finestre terminate
 * (anche per crash) vengono eliminati alla prima scansione.
 *
 * <p>Il formato e' testuale con un'intestazione che porta l'host: due macchine
 * che condividono la home non si avvisano a vicenda (i loro lock non sono
 * affidabili). I path sono protetti per i caratteri di controllo. La classe e'
 * headless-testabile: directory, id e prova di vita sono iniettabili.
 */
public final class OpenFiles {
  /** Estensione dei file di elenco. */
  static final String EXT = ".files";
  /** Intestazione del formato. */
  static final String MAGIC = "MVSOPEN";
  static final int VERSION = 1;
  /** Eta' oltre la quale un {@code .tmp} e' un residuo, non una scrittura in corso. */
  static final long TMP_MAX_AGE_MS = 3_600_000L;

  private static volatile OpenFiles instance;

  private final Path dir;
  private final String instanceId;
  private final String host;
  private final Supplier<List<String>> aliveIds;
  private final Set<String> paths = new LinkedHashSet<>();

  OpenFiles(Path dir, String instanceId, String host, Supplier<List<String>> aliveIds) {
    this.dir = dir;
    this.instanceId = instanceId;
    this.host = host == null ? "unknown" : host;
    this.aliveIds = aliveIds;
  }

  /**
   * Registro della sessione corrente, oppure null se la home non e' scrivibile
   * o la sessione clipboard non esiste: in quel caso resta solo il controllo
   * dentro la stessa finestra.
   */
  public static OpenFiles get() {
    OpenFiles s = instance;
    if (s != null) return s;
    synchronized (OpenFiles.class) {
      if (instance != null) return instance;
      ClipSession session = ClipSession.get();
      if (session == null) return null;
      try {
        Path dir = session.baseDir().resolve("open");
        Files.createDirectories(dir);
        dirPerms(dir);
        OpenFiles created = new OpenFiles(dir, session.registry().id(),
            session.registry().host(), () -> session.registry().aliveIds());
        created.collect(); // pulizia dei residui di finestre crashate
        instance = created;
        return instance;
      } catch (IOException | RuntimeException e) {
        return null; // registro non disponibile: nessun avviso fra finestre
      }
    }
  }

  /** Variante per i test: directory, id, host e prova di vita espliciti. */
  public static OpenFiles open(Path dir, String instanceId, String host,
                               Supplier<List<String>> aliveIds) {
    return new OpenFiles(dir, instanceId, host, aliveIds);
  }

  /** Aggiunge un file in modifica (path gia' canonico) e riscrive l'elenco. */
  public synchronized void add(Path identity) {
    if (identity == null) return;
    if (paths.add(identity.toString())) write();
  }

  /** Toglie un file in modifica (tab chiuso, Replace, Save As). */
  public synchronized void remove(Path identity) {
    if (identity == null) return;
    if (paths.remove(identity.toString())) write();
  }

  /** Elenco dei path registrati da questa finestra (per i test). */
  public synchronized List<String> ownPaths() {
    return new ArrayList<>(paths);
  }

  /** Uscita: elimina il proprio file e ripulisce i residui. Best-effort. */
  public synchronized void close() {
    paths.clear();
    deleteQuietly(ownFile());
    collect();
  }

  /**
   * Pulizia della directory: elimina i file delle istanze morte di questa
   * macchina (crash compresi) e i {@code .tmp} piu' vecchi di
   * {@link #TMP_MAX_AGE_MS}. I file delle altre macchine e delle istanze vive
   * non vengono toccati. Best-effort: non lancia mai.
   *
   * @return quanti file sono stati rimossi
   */
  public synchronized int collect() {
    return collectIn(dir, instanceId, host, aliveIds);
  }

  /**
   * Implementazione di {@link #collect()} con parametri espliciti, cosi' e'
   * testabile senza una sessione. Un file il cui host non e' leggibile resta
   * se la sua istanza risulta viva, altrimenti viene rimosso. Prima di
   * cancellare rilegge la lista dei vivi: una finestra puo' essere nata dopo
   * lo snapshot iniziale e il suo file non va perso.
   */
  static int collectIn(Path dir, String instanceId, String host,
                       Supplier<List<String>> aliveIds) {
    if (dir == null) return 0;
    String mine = host == null ? "unknown" : host;
    List<String> alive = aliveIds == null ? null : aliveIds.get();
    boolean refreshed = false;
    int removed = 0;
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
      for (Path f : stream) {
        String name = f.getFileName().toString();
        if (name.endsWith(".tmp")) {
          // un .tmp recente puo' essere la scrittura atomica in corso di
          // un'altra finestra: solo i residui vecchi sono da rimuovere
          if (isOlderThan(f, TMP_MAX_AGE_MS) && deleteQuietly(f)) removed++;
          continue;
        }
        if (!name.endsWith(EXT)) continue;
        String id = name.substring(0, name.length() - EXT.length());
        if (id.equals(instanceId) || id.isEmpty() || id.contains("/") || id.contains("\\"))
          continue;
        String other = hostOf(f);
        // un file di un'altra macchina non si tocca: qui la sua liveness non vale
        if (other != null && !other.equals(mine)) continue;
        if (alive != null && alive.contains(id)) continue;
        if (!refreshed && aliveIds != null) {
          alive = aliveIds.get(); // una finestra puo' essere nata nel frattempo
          refreshed = true;
          if (alive != null && alive.contains(id)) continue;
        }
        if (deleteQuietly(f)) removed++;
      }
    } catch (IOException | RuntimeException ignored) {
      // scansione best-effort: al massimo resta un residuo
    }
    return removed;
  }

  /**
   * Id delle altre istanze vive che hanno il file in modifica. I file delle
   * istanze morte <b>di questa macchina</b> vengono eliminati qui; quelli di
   * un'altra macchina restano (la liveness locale non li riguarda).
   */
  public List<String> otherOwners(Path identity) {
    List<String> out = new ArrayList<>();
    if (identity == null || dir == null) return out;
    String want = identity.toString();
    List<String> alive = aliveIds == null ? null : aliveIds.get();
    boolean refreshed = false;
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
      for (Path f : stream) {
        String name = f.getFileName().toString();
        if (name.endsWith(".tmp")) {
          // solo i residui di un crash: un .tmp recente puo' essere la
          // scrittura atomica in corso di un'altra finestra
          if (isOlderThan(f, TMP_MAX_AGE_MS)) deleteQuietly(f);
          continue;
        }
        if (!name.endsWith(EXT)) continue;
        String id = name.substring(0, name.length() - EXT.length());
        if (id.equals(instanceId) || id.isEmpty() || id.contains("/") || id.contains("\\")) continue;
        if (alive != null && !alive.contains(id)) {
          if (!refreshed) {
            alive = aliveIds.get(); // una finestra puo' essere nata nel frattempo
            refreshed = true;
          }
          if (alive == null || !alive.contains(id)) {
            String other = hostOf(f);
            if (other == null || other.equals(host)) deleteQuietly(f);
            continue;
          }
        }
        List<String> pathsOf = read(f, host);
        if (pathsOf != null && pathsOf.contains(want)) out.add(id);
      }
    } catch (IOException | RuntimeException ignored) {
      // scansione best-effort: al massimo non si avvisa
    }
    return out;
  }

  private Path ownFile() {
    return dir == null ? null : dir.resolve(instanceId + EXT);
  }

  private void write() {
    Path target = ownFile();
    if (target == null) return;
    if (paths.isEmpty()) { deleteQuietly(target); return; }
    Path tmp = null;
    try {
      Files.createDirectories(dir);
      tmp = Files.createTempFile(dir, instanceId + "-", ".tmp");
      StringBuilder sb = new StringBuilder();
      sb.append(MAGIC).append(' ').append(VERSION).append(' ').append(host).append('\n');
      for (String p : paths) sb.append(escape(p)).append('\n');
      Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8,
          StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
      filePerms(tmp);
      try {
        Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException atomicFailed) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
      tmp = null;
    } catch (IOException | RuntimeException ignored) {
      // best-effort: il registro non deve mai impedire l'uso dell'editor
    } finally {
      if (tmp != null) deleteQuietly(tmp);
    }
  }

  /**
   * Elenco dei path di un file del registro, oppure null se il file e' di
   * un'altra macchina, illeggibile o non e' nel formato atteso.
   *
   * @param host nome host di questa macchina: un file di un altro host viene
   *             ignorato (i lock non sono affidabili su una home condivisa)
   */
  static List<String> read(Path file, String host) {
    try {
      List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
      if (lines.isEmpty()) return null;
      String[] head = lines.get(0).split(" ", 3);
      if (head.length < 3 || !MAGIC.equals(head[0]) || !String.valueOf(VERSION).equals(head[1]))
        return null;
      if (!head[2].equals(host)) return null; // altra macchina
      List<String> out = new ArrayList<>();
      for (int i = 1; i < lines.size(); i++) {
        String raw = lines.get(i);
        if (raw.isEmpty()) continue;
        out.add(unescape(raw));
      }
      return out;
    } catch (IOException | RuntimeException e) {
      return null;
    }
  }

  /** Nome host nell'intestazione, oppure null se il file non e' leggibile. */
  static String hostOf(Path file) {
    try {
      List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
      if (lines.isEmpty()) return null;
      String[] head = lines.get(0).split(" ", 3);
      if (head.length < 3 || !MAGIC.equals(head[0]) || !String.valueOf(VERSION).equals(head[1]))
        return null;
      return head[2];
    } catch (IOException | RuntimeException e) {
      return null;
    }
  }

  /** Un path su una riga: {@code \\}, {@code \n} e {@code \r} sfuggiti. */
  static String escape(String p) {
    StringBuilder sb = new StringBuilder(p.length());
    for (int i = 0; i < p.length(); i++) {
      char c = p.charAt(i);
      if (c == '\\') sb.append("\\\\");
      else if (c == '\n') sb.append("\\n");
      else if (c == '\r') sb.append("\\r");
      else sb.append(c);
    }
    return sb.toString();
  }

  static String unescape(String s) {
    StringBuilder sb = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c != '\\' || i + 1 >= s.length()) { sb.append(c); continue; }
      char n = s.charAt(++i);
      if (n == 'n') sb.append('\n');
      else if (n == 'r') sb.append('\r');
      else sb.append(n == '\\' ? '\\' : n);
    }
    return sb.toString();
  }

  private static boolean deleteQuietly(Path p) {
    if (p == null) return false;
    try { return Files.deleteIfExists(p); } catch (IOException ignored) { return false; }
  }

  private static boolean isOlderThan(Path p, long millis) {
    try {
      return Files.getLastModifiedTime(p).toMillis() < System.currentTimeMillis() - millis;
    } catch (IOException e) {
      return false; // non verificabile: non cancellare
    }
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
