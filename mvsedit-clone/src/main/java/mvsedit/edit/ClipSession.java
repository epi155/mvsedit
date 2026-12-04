package mvsedit.edit;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Sessione di clipboard dell'applicazione: il registro dell'istanza corrente,
 * lo store delle clipboard e il garbage collector.
 *
 * <p>Un processo = una finestra = una istanza; le tab della stessa finestra
 * condividono la stessa JVM e quindi la stessa sessione. La sessione parte una
 * volta sola ({@link #get()}), esegue la pulizia all'avvio e la ripete
 * all'uscita dopo aver rilasciato il proprio lock: le clipboard che nessuna
 * istanza viva puo' piu' leggere vengono rimosse. Un crash non esegue l'hook,
 * ma la pulizia all'avvio successivo rimuove comunque le clipboard orfane.
 *
 * <p>Una sessione chiusa non resta appesa nello statico: {@link #close()}
 * rilascia lock e chiave, rimuove l'hook di uscita e azzera l'istanza, cosi'
 * una richiesta successiva puo' crearne una nuova (utile nei test e se la
 * finestra viene riaperta nella stessa JVM). Se la creazione fallisce a meta'
 * il registro gia' aperto viene chiuso, senza lasciare lock orfani.
 *
 * <p>Directory: {@code ~/.mvsedit/clip} (clipboard) e {@code ~/.mvsedit/inst}
 * (lock e chiavi pubbliche delle istanze). Se il registro non e' disponibile
 * (home in sola lettura, permessi) {@link ClipStore#defaultStore()} usa un
 * contesto di ripiego con una coppia di chiavi per processo: le clipboard
 * restano cifrate ma non sono condivise con le altre finestre e vengono
 * raccolte all'avvio successivo.
 */
public final class ClipSession implements ClipStore.ClipContext {
  private static volatile ClipSession instance;

  private final InstanceRegistry registry;
  private final Path baseDir;
  private ClipStore store;
  private Thread hook;
  private volatile boolean closed;

  private ClipSession(InstanceRegistry registry, Path baseDir) {
    this.registry = registry;
    this.baseDir = baseDir;
  }

  /**
   * Sessione condivisa, creata alla prima richiesta (idempotente).
   *
   * @return la sessione, oppure null se il registro non e' disponibile
   */
  public static ClipSession get() {
    String home = System.getProperty("user.home", ".");
    return getAt(Path.of(home, ".mvsedit"));
  }

  /**
   * Come {@link #get()} con una base esplicita ({@code ~/.mvsedit} nei test).
   * Idempotente finche' la sessione non viene chiusa.
   */
  static ClipSession getAt(Path base) {
    ClipSession s = instance;
    if (s != null) return s;
    synchronized (ClipSession.class) {
      if (instance != null) return instance;
      try {
        ClipSession created = openAt(base);
        instance = created;
        return created;
      } catch (Exception e) {
        return null; // niente sessione: le clipboard restano senza GC
      }
    }
  }

  /**
   * Apre una sessione sulla base data senza installarla nello statico.
   * Headless-testabile; chiude il registro se l'avvio fallisce a meta'.
   */
  static ClipSession openAt(Path base) throws IOException {
    InstanceRegistry reg = InstanceRegistry.open(base.resolve("inst"));
    ClipSession created;
    try {
      created = new ClipSession(reg, base);
      created.store = new ClipStore(base.resolve("clip"), created);
      created.start();
    } catch (RuntimeException e) {
      reg.close();
      throw e;
    }
    Thread t = new Thread(created::close, "mvsedit-clip-session");
    created.hook = t;
    try {
      Runtime.getRuntime().addShutdownHook(t);
    } catch (IllegalStateException ignored) {
      // JVM gia' in chiusura: il lock verra' rilasciato dal sistema operativo
    }
    return created;
  }

  /** Pulizia all'avvio: elimina le clipboard rimaste da sessioni morte. */
  private void start() {
    try {
      ClipGc.collect(store, registry.aliveIds(), registry.host());
    } catch (RuntimeException ignored) {
      // best-effort: la pulizia non deve impedire l'uso dell'editor
    }
  }

  /**
   * Uscita: rilascia il proprio lock (non si e' piu' destinatari), poi elimina
   * le clipboard che nessuna istanza viva puo' piu' leggere. Idempotente; la
   * sessione chiusa lascia lo statico libero per una nuova.
   */
  public void close() {
    if (closed) return;
    closed = true;
    Thread t = hook;
    hook = null;
    if (t != null && t != Thread.currentThread()) {
      try {
        Runtime.getRuntime().removeShutdownHook(t);
      } catch (IllegalStateException | SecurityException ignored) {
        // spegnimento gia' in corso: l'hook sta girando o girera' comunque
      }
    }
    registry.close();
    try {
      ClipGc.collect(store, registry.aliveIds(), registry.host());
    } catch (RuntimeException ignored) {
      // best-effort: l'avvio successivo ripete la pulizia
    }
    synchronized (ClipSession.class) {
      if (instance == this) instance = null;
    }
  }

  public ClipStore store() { return store; }

  /** Base {@code ~/.mvsedit}: clipboard, istanze e registro dei file aperti. */
  public Path baseDir() { return baseDir; }

  /** Registro delle istanze vive (liveness con FileLock). */
  public InstanceRegistry registry() { return registry; }

  @Override public String host() { return registry.host(); }

  @Override public String instanceId() { return registry.id(); }

  @Override public List<String> liveInstanceIds() { return registry.aliveIds(); }

  @Override public String publicKeyB64(String instanceId) { return registry.publicKeyB64(instanceId); }

  @Override public java.security.PrivateKey privateKey() { return registry.privateKey(); }
}
