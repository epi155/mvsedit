package mvsedit.control;

import mvsedit.io.FileStamp;
import mvsedit.io.FileWatch;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Sensore delle modifiche esterne: un thread demone fa un {@code stat} dei file
 * aperti ogni {@link #DEFAULT_INTERVAL_MS} e consegna gli eventi sull'EDT.
 *
 * <p>Il polling e' preferito a {@code WatchService}: funziona anche su NFS/SMB,
 * non ha il problema dell'inode sostituito dal salvataggio atomico (il watch
 * andrebbe messo sulla directory) ed e' banale da spiegare. Il costo e' un
 * {@code stat} per file unico ogni intervallo; i tab che mostrano lo stesso file
 * condividono la voce (refcount) e quindi un solo {@code stat}.
 *
 * <p>Il monitor e' <b>inattivo</b> quando non c'e' alcun file da seguire: il
 * task periodico viene annullato con l'ultimo {@code untrack} e ricreato al
 * primo {@code track}. Un'istanza senza tab non sveglia quindi il thread ogni
 * due secondi per una lista vuota.
 *
 * <p>La decisione "e' cambiato?" vive in {@link FileWatch}/{@link FileStamp}
 * (puri e testabili); questa classe si occupa solo di thread e di consegna.
 */
public final class FileMonitor implements AutoCloseable {
  /** Intervallo di polling in millisecondi. */
  public static final long DEFAULT_INTERVAL_MS = 2000;

  /** Riceve un cambiamento, gia' sul thread dell'EDT. */
  public interface Listener {
    void diskChanged(Path key, FileStamp stamp);
  }

  private final FileWatch watch = new FileWatch();
  private final Map<Path, Integer> refs = new HashMap<>();
  private final ScheduledExecutorService exec;
  private final Listener listener;
  private final long period;
  private ScheduledFuture<?> task;
  private volatile boolean closed;

  public FileMonitor(Listener listener) {
    this(DEFAULT_INTERVAL_MS, listener);
  }

  public FileMonitor(long intervalMs, Listener listener) {
    this.listener = listener;
    this.period = Math.max(200, intervalMs);
    this.exec = Executors.newSingleThreadScheduledExecutor(r -> {
      Thread t = new Thread(r, "mvsedit-file-monitor");
      t.setDaemon(true);
      return t;
    });
  }

  /**
   * Inizia a seguire un file per un tab (piu' tab sullo stesso file = una voce).
   * Con il primo file parte il polling periodico (prima il monitor e' inattivo).
   */
  public synchronized void track(Path key, FileStamp initial) {
    if (key == null || closed) return;
    int n = refs.getOrDefault(key, 0);
    refs.put(key, n + 1);
    if (n == 0) {
      watch.track(key, initial);
      ensureRunning();
    }
  }

  /** Smette di seguire un file per un tab; la voce sparisce con l'ultimo tab. */
  public synchronized void untrack(Path key) {
    if (key == null) return;
    Integer n = refs.get(key);
    if (n == null) return;
    if (n <= 1) {
      refs.remove(key);
      watch.untrack(key);
      stopWhenIdle();
    } else {
      refs.put(key, n - 1);
    }
  }

  /** True quando il task periodico e' attivo (per i test). */
  synchronized boolean isPolling() {
    return task != null;
  }

  private void ensureRunning() {
    if (task != null || closed) return;
    task = exec.scheduleWithFixedDelay(this::pollSafely, period, period, TimeUnit.MILLISECONDS);
  }

  private void stopWhenIdle() {
    if (!refs.isEmpty() || task == null) return;
    task.cancel(false);
    task = null;
  }

  /** Numero di file seguiti (per i test). */
  public synchronized int size() {
    return watch.size();
  }

  /** Un giro di polling, sincrono: gli eventi arrivano subito sul chiamante. */
  public void pollNow() {
    dispatch(watch.poll());
  }

  private void pollSafely() {
    if (closed) return;
    List<FileWatch.Event> events;
    try {
      events = watch.poll();
    } catch (RuntimeException e) {
      return; // un errore del sensore non deve fermare il thread
    }
    if (events.isEmpty() || closed) return;
    SwingUtilities.invokeLater(() -> dispatch(events));
  }

  private void dispatch(List<FileWatch.Event> events) {
    if (closed || listener == null) return;
    for (FileWatch.Event e : events) {
      if (closed) return;
      try {
        listener.diskChanged(e.key, e.stamp);
      } catch (Throwable ex) {
        // un tab che fallisce non deve nascondere il cambiamento degli altri:
        // ogni evento e' indipendente e il monitor resta vivo.
      }
    }
  }

  @Override public void close() {
    closed = true;
    synchronized (this) {
      if (task != null) { task.cancel(false); task = null; }
    }
    exec.shutdownNow();
  }
}
