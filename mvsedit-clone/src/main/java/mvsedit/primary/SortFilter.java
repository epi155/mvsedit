package mvsedit.primary;

/**
 * Filtro applicato dopo l'ordinamento del comando SORT
 * ({@code UNIQUE}/{@code FIRSTDUP}/{@code LASTDUP}/{@code ALLDUPS}/{@code NODUPS}).
 *
 * <p>Lo stream riceve le righe nell'ordine di chiave prodotto dal sort e lascia
 * passare solo quelle scelte dal filtro, con un lookahead di una sola riga:
 * l'ordine e la stabilita' del sort restano quelli, e la memoria non dipende
 * dalla dimensione del gruppo di chiavi uguali.
 *
 * <p>Poiche' le righe arrivano gia' ordinate, "prima" e "ultima" sono la prima
 * e l'ultima in ordine originale (anche con {@code D}). Un gruppo e' un
 * intervallo di righe consecutive con la chiave uguale; la chiave e' la
 * concatenazione dei campi, quindi due righe sono nello stesso gruppo quando
 * ogni campo da' lo stesso confronto byte.
 *
 * <p>Puro e headless-testabile: non conosce il buffer, il merge esterno ne'
 * Swing. Il {@link Sink} decide dove finiscono le posizioni tenute (in memoria
 * o in un {@code Order} su disco).
 */
public final class SortFilter {

  /** Riceve le posizioni delle righe da tenere, nell'ordine del sort. */
  public interface Sink {
    void emit(int pos);
  }

  private SortFilter() {}

  /** True quando due chiavi (una per campo) sono uguali. */
  public static boolean same(int[][] a, int[][] b) {
    if (a.length != b.length) return false;
    for (int k = 0; k < a.length; k++) {
      if (SortKey.compare(a[k], b[k]) != 0) return false;
    }
    return true;
  }

  /**
   * Filtro incrementale: {@link #accept} per ogni riga ordinata,
   * {@link #finish} alla fine del range.
   */
  public static final class Stream {
    private final SortSpec.Filter filter;
    private final SortSpec.Policy policy;
    private int[][] group;      // chiavi del gruppo corrente
    private int groupSize;
    private int pending = -1;   // posizione trattenuta in attesa della fine del gruppo
    private long kept;

    public Stream(SortSpec.Filter filter, SortSpec.Policy policy) {
      if (filter == null || filter == SortSpec.Filter.NONE) {
        throw new IllegalArgumentException("a filter is required");
      }
      this.filter = filter;
      this.policy = policy == null ? SortSpec.Policy.FIRST : policy;
      if (filter == SortSpec.Filter.UNIQUE && this.policy != SortSpec.Policy.FIRST
          && this.policy != SortSpec.Policy.LAST) {
        throw new IllegalArgumentException("UNIQUE takes FIRST or LAST");
      }
    }

    /** True when the whole duplicated group disappears ({@code NODUPS}). */
    private boolean dropsDuplicates() {
      return filter == SortSpec.Filter.DUPS && policy == SortSpec.Policy.DROP;
    }

    /** Righe tenute finora. */
    public long kept() { return kept; }

    /** Accetta la riga alla posizione {@code pos} con le sue chiavi. */
    public void accept(int pos, int[][] keys, Sink sink) {
      if (group == null) {
        start(keys, pos);
        return;
      }
      if (same(group, keys)) {
        groupSize++;
        sameGroup(pos, sink);
      } else {
        endGroup(sink);
        start(keys, pos);
      }
    }

    /** Chiude il gruppo ancora aperto. */
    public void finish(Sink sink) {
      if (group != null) endGroup(sink);
    }

    private void start(int[][] keys, int pos) {
      group = keys;
      groupSize = 1;
      pending = pos;
    }

    /** Una riga in piu' nello stesso gruppo. */
    private void sameGroup(int pos, Sink sink) {
      if (dropsDuplicates()) return; // il gruppo duplicato sparisce intero
      if (groupSize > 2) {
        if (filter == SortSpec.Filter.DUPS && policy == SortSpec.Policy.ALL) emit(pos, sink);
        else if (policy == SortSpec.Policy.LAST) pending = pos;
        return;
      }
      // seconda riga del gruppo: ora si sa che la chiave e' duplicata
      switch (filter) {
        case UNIQUE:
          if (policy == SortSpec.Policy.FIRST) { emit(pending, sink); pending = -1; }
          else pending = pos; // LAST
          break;
        case DUPS:
          if (policy == SortSpec.Policy.ALL) {
            emit(pending, sink);
            pending = -1;
            emit(pos, sink);
          } else if (policy == SortSpec.Policy.FIRST) {
            emit(pending, sink);
            pending = -1;
          } else { // LAST
            pending = pos;
          }
          break;
        default:
          break;
      }
    }

    private void endGroup(Sink sink) {
      if (groupSize == 1) {
        // una chiave unica sopravvive a UNIQUE e a NODUPS, sparisce con FIRSTDUP/LASTDUP/ALLDUPS
        if (filter == SortSpec.Filter.UNIQUE || dropsDuplicates()) {
          emit(pending, sink);
        }
      } else if (policy == SortSpec.Policy.LAST) {
        emit(pending, sink);
      }
      group = null;
      groupSize = 0;
      pending = -1;
    }

    private void emit(int pos, Sink sink) {
      if (pos < 0) return;
      sink.emit(pos);
      kept++;
    }
  }
}
