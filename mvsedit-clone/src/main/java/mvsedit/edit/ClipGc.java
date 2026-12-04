package mvsedit.edit;

import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Garbage collector delle clipboard di sessione.
 *
 * <p>Una clipboard vive finche' esiste almeno un'istanza viva fra i destinatari
 * registrati nel suo header. Quando nessuno dei destinatari e' piu' vivo la
 * chiave di contenuto non e' piu' ricostruibile (nessuna privata disponibile) e
 * la clipboard e' indecifrabile, quindi viene rimossa. Le clipboard legacy
 * (formato v1/v2/v3) vengono rimosse: sono testo in chiaro o corpo di una
 * versione precedente (il v3 perdeva i byte 0x0A/0x0D nelle clipboard). Le
 * clipboard create su un altro host non vengono
 * toccate, perche' la liveness dei loro destinatari non e' verificabile da qui.
 *
 * <p>Logica pura rispetto al filesystem (usa solo {@link ClipStore}), quindi
 * headless-testabile con directory temporanee.
 */
public final class ClipGc {
  private ClipGc() {}

  /**
   * Esegue la pulizia.
   *
   * @param store    archivio delle clipboard
   * @param aliveIds id delle istanze vive (questa compresa)
   * @param host     host corrente; le clipboard di altri host restano
   * @return il numero di clipboard rimosse
   */
  public static int collect(ClipStore store, List<String> aliveIds, String host) {
    if (store == null) return 0;
    Set<String> alive = aliveIds == null
        ? Collections.emptySet() : new HashSet<>(aliveIds);
    String me = host == null ? "" : host;
    int removed = 0;
    for (String name : store.names()) {
      ClipStore.Header h = store.header(name);
      if (h == null || h.legacy) {
        // file corrotto o formato precedente (v1/v2/v3)
        removed += delete(store, name);
        continue;
      }
      if (!h.host.isEmpty() && !h.host.equals(me)) continue; // altra macchina
      if (h.recipients.isEmpty() || Collections.disjoint(h.recipients, alive)) {
        removed += delete(store, name);
      }
    }
    return removed;
  }

  private static int delete(ClipStore store, String name) {
    try {
      store.delete(name);
      return 1;
    } catch (IOException ignored) {
      return 0;
    }
  }
}
