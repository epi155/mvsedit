package mvsedit.io;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stato del sensore delle modifiche esterne, senza thread e senza UI: tiene
 * l'ultima impronta vista per ogni file tracciato e, a ogni {@link #poll()},
 * restituisce un evento solo per i file il cui stato e' cambiato.
 *
 * <p>La chiave e' l'identita' canonica del file ({@link FileStamp#identity}),
 * cosi' due tab sullo stesso file condividono un solo {@code stat} per giro.
 * Il confronto e' {@link FileStamp#compare}: creazione, modifica, cancellazione
 * e file illeggibile sono tutti eventi; un errore non ferma gli altri file.
 *
 * <p>Headless-testabile: {@link #poll()} e' chiamabile direttamente.
 */
public final class FileWatch {
  /** Un cambiamento osservato: file (identita') e stato corrente. */
  public static final class Event {
    public final Path key;
    public final FileStamp stamp;
    public Event(Path key, FileStamp stamp) {
      this.key = key;
      this.stamp = stamp;
    }
  }

  private final Map<Path, FileStamp> seen = new LinkedHashMap<>();

  /**
   * Inizia a seguire un file. Se era gia' tracciato (un altro tab sullo stesso
   * file) l'impronta di riferimento resta quella piu' vecchia, cosi' nessun
   * cambiamento viene perso.
   */
  public synchronized void track(Path key, FileStamp initial) {
    if (key == null) return;
    FileStamp s = initial == null ? FileStamp.capture(key) : initial;
    seen.putIfAbsent(key, s);
  }

  /** Smette di seguire un file. */
  public synchronized void untrack(Path key) {
    if (key != null) seen.remove(key);
  }

  /** Numero di file tracciati (per i test e per il refcount del monitor). */
  public synchronized int size() {
    return seen.size();
  }

  /**
   * Legge lo stato di ogni file tracciato e restituisce gli eventi. Un file
   * gia' visto nello stesso stato non produce eventi; un errore di lettura non
   * interrompe gli altri (lo stato illeggibile e' un evento a sua volta).
   */
  public List<Event> poll() {
    List<Map.Entry<Path, FileStamp>> snapshot;
    synchronized (this) {
      snapshot = new ArrayList<>(seen.entrySet());
    }
    List<Event> out = new ArrayList<>();
    for (Map.Entry<Path, FileStamp> e : snapshot) {
      Path key = e.getKey();
      FileStamp current = FileStamp.capture(key);
      synchronized (this) {
        FileStamp prev = seen.get(key);
        if (prev == null) continue; // rimosso durante il giro
        if (FileStamp.compare(prev, current) == FileStamp.State.UNCHANGED) continue;
        seen.put(key, current);
      }
      out.add(new Event(key, current));
    }
    return out;
  }
}
