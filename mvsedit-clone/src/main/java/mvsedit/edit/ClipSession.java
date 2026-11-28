package mvsedit.edit;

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
  private ClipStore store;
  private volatile boolean closed;

  private ClipSession(InstanceRegistry registry) {
    this.registry = registry;
  }

  /**
   * Sessione condivisa, creata alla prima richiesta (idempotente).
   *
   * @return la sessione, oppure null se il registro non e' disponibile
   */
  public static ClipSession get() {
    ClipSession s = instance;
    if (s != null) return s;
    synchronized (ClipSession.class) {
      if (instance != null) return instance;
      try {
        String home = System.getProperty("user.home", ".");
        Path base = Path.of(home, ".mvsedit");
        InstanceRegistry reg = InstanceRegistry.open(base.resolve("inst"));
        ClipSession created = new ClipSession(reg);
        created.store = new ClipStore(base.resolve("clip"), created);
        created.start();
        Runtime.getRuntime().addShutdownHook(
            new Thread(created::close, "mvsedit-clip-session"));
        instance = created;
        return created;
      } catch (Exception e) {
        return null; // niente sessione: le clipboard restano senza GC
      }
    }
  }

  /** Pulizia all'avvio: elimina le clipboard rimaste da sessioni morte. */
  private void start() {
    ClipGc.collect(store, registry.aliveIds(), registry.host());
  }

  /**
   * Uscita: rilascia il proprio lock (non si e' piu' destinatari), poi elimina
   * le clipboard che nessuna istanza viva puo' piu' leggere. Idempotente.
   */
  public void close() {
    if (closed) return;
    closed = true;
    registry.close();
    try {
      ClipGc.collect(store, registry.aliveIds(), registry.host());
    } catch (RuntimeException ignored) {
      // best-effort: l'avvio successivo ripete la pulizia
    }
  }

  public ClipStore store() { return store; }

  @Override public String host() { return registry.host(); }

  @Override public String instanceId() { return registry.id(); }

  @Override public List<String> liveInstanceIds() { return registry.aliveIds(); }

  @Override public String publicKeyB64(String instanceId) { return registry.publicKeyB64(instanceId); }

  @Override public java.security.PrivateKey privateKey() { return registry.privateKey(); }
}
