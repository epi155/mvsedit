package mvsedit.primary;

import mvsedit.sort.Order;
import mvsedit.sort.SortFiles;
import mvsedit.sort.SortLock;
import mvsedit.sort.SortRun;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Merge sort esterno del comando SORT per un buffer in EDIT su disco.
 *
 * <p>Il percorso in memoria costruisce una chiave per ogni riga e tiene tutte
 * le pre-immagini undo: su un file da milioni di righe e' un OOM. Qui le righe
 * vengono lette a blocchi: ogni blocco e' ordinato e scritto in un run cifrato
 * ({@link SortRun}); i run vengono poi fusi a gruppi (k-way, stabile) fino a
 * produrre la sola permutazione finale ({@link Order}). Il testo non viene mai
 * riscritto: la permutazione viene applicata pigramente dalla piece table.
 *
 * <p>La stabilita' e' quella del SORT in memoria: a parita' di chiavi vince la
 * posizione originale piu' bassa ({@code pos} crescente come spareggio). Le
 * chiavi sono costruite una volta per riga con il <i>Charset Hex</i>; se lo
 * spazio su disco non basta, i run conservano i soli {@code pos} e le chiavi
 * vengono ricalcolate dal buffer durante il merge.
 *
 * <p>Headless: non tocca Swing e non conosce il buffer, solo
 * {@link Rows}/{@link Feedback}.
 */
public final class ExternalSort {
  /** Run fusi in un solo passo: oltre, si fanno passi intermedi. */
  public static final int MAX_FANIN = 32;
  /** Righe fra due controlli di interruzione. */
  public static final int PUMP_ROWS = 1000;
  /** Righe massime di un blocco (limita gli array del blocco). */
  static final int MAX_CHUNK = 2_000_000;

  /** Accesso alle righe del range: posizione locale, partecipazione e testo. */
  public interface Rows {
    int size();

    boolean participates(int local);

    /**
     * True quando la riga supera il filtro di condizione
     * ({@code INCLUDE}/{@code OMIT}). Le righe non incluse vengono eliminate
     * dal range e non entrano mai nei run; senza condizione sono tutte incluse.
     */
    default boolean included(int local) { return true; }

    String text(int local);
  }

  /** Avanzamento e interruzione (Esc). */
  public interface Feedback {
    void progress(long done, long total);

    boolean cancelled();

    Feedback NONE = new Feedback() {
      @Override public void progress(long done, long total) { }
      @Override public boolean cancelled() { return false; }
    };
  }

  /** Esito del merge: {@code order} oppure un errore/interruzione. */
  public static final class Result {
    public final Order order;
    public final String error;
    public final boolean cancelled;

    private Result(Order order, String error, boolean cancelled) {
      this.order = order;
      this.error = error;
      this.cancelled = cancelled;
    }

    static Result ok(Order o) { return new Result(o, null, false); }
    static Result error(String m) { return new Result(null, m, false); }
    static Result cancelled() { return new Result(null, null, true); }
  }

  private ExternalSort() {}

  /** Spazio libero nella cartella di swap (0 se non determinabile). */
  public static long freeBytes(Path dir) {
    try {
      FileStore fs = Files.getFileStore(dir);
      return fs.getUsableSpace();
    } catch (IOException | RuntimeException e) {
      return 0;
    }
  }

  /** Byte per riga di un blocco in memoria: chiavi, record e overhead. */
  static long chunkRowBytes(int keyWidth) {
    return 4L * Math.max(0, keyWidth) + 96L;
  }

  /**
   * Righe per blocco in base al budget di memoria.
   *
   * <p>Il budget vince sempre: una chiave molto larga (il SORT dell'intero
   * record fisso: fino a ~128 KB per riga) con un minimo fisso di righe
   * allocherebbe centinaia di MB ignorando il budget e potrebbe finire in
   * {@link OutOfMemoryError}. Con chiavi del genere si accettano piu' run
   * (il merge k-way li gestisce a gruppi di {@link #MAX_FANIN}); i canali di
   * lettura dei run vengono aperti solo al merge, quindi il loro numero non
   * consuma descrittori.
   */
  static int chunkRows(long memoryBudget, int keyWidth) {
    long perRow = chunkRowBytes(keyWidth);
    long n = perRow <= 0 ? MAX_CHUNK : Math.max(0L, memoryBudget) / perRow;
    if (n < 1) n = 1; // almeno una riga per blocco
    if (n > MAX_CHUNK) n = MAX_CHUNK;
    return (int) n;
  }

  /**
   * Esegue il merge esterno.
   *
   * @param dir          cartella dei file temporanei (swap)
   * @param rows         righe del range, in ordine originale
   * @param fields       campi di ordinamento
   * @param charset      <i>Charset Hex</i> per le chiavi
   * @param memoryBudget byte per il blocco in memoria e per l'ordine
   * @param freeBytes    spazio libero nella cartella di swap
   * @param fb           avanzamento e interruzione
   */
  public static Result sort(Path dir, Rows rows, List<SortSpec.Field> fields, Charset charset,
                            long memoryBudget, long freeBytes, Feedback fb) {
    return sort(dir, rows, fields, charset, memoryBudget, freeBytes,
        SortSpec.Filter.NONE, SortSpec.Policy.FIRST, orderBudget(memoryBudget), fb);
  }

  /**
   * Variante con il filtro dei duplicati del SORT: l'ordine
   * prodotto contiene solo le righe tenute (piu' corto del range).
   */
  public static Result sort(Path dir, Rows rows, List<SortSpec.Field> fields, Charset charset,
                            long memoryBudget, long freeBytes, SortSpec.Filter filter,
                            SortSpec.Policy policy, Feedback fb) {
    return sort(dir, rows, fields, charset, memoryBudget, freeBytes,
        filter, policy, orderBudget(memoryBudget), fb);
  }

  /**
   * Variante con il budget dell'ordine esplicito (test: forza l'ordine su
   * disco anche su range piccoli).
   */
  static Result sort(Path dir, Rows rows, List<SortSpec.Field> fields, Charset charset,
                     long memoryBudget, long freeBytes, long orderBudget, Feedback fb) {
    return sort(dir, rows, fields, charset, memoryBudget, freeBytes,
        SortSpec.Filter.NONE, SortSpec.Policy.FIRST, orderBudget, fb);
  }

  static Result sort(Path dir, Rows rows, List<SortSpec.Field> fields, Charset charset,
                     long memoryBudget, long freeBytes, SortSpec.Filter filter,
                     SortSpec.Policy policy, long orderBudget, Feedback fb) {
    Feedback f = fb == null ? Feedback.NONE : fb;
    if (filter == null) filter = SortSpec.Filter.NONE;
    if (policy == null) policy = SortSpec.Policy.FIRST;
    int n = rows.size();
    if (n <= 0) {
      try {
        return Result.ok(Order.writer(dir, 0, 0).finish());
      } catch (IOException | RuntimeException e) {
        return Result.error(SortSpace.writeError(freeBytes(dir)));
      }
    }
    int keyWidth = 0;
    for (SortSpec.Field field : fields) {
      keyWidth += Math.max(0, field.end - field.start + 1);
    }
    // included = righe che superano INCLUDE/OMIT (tutte senza condizione):
    // sono la capienza massima dell'ordine. total = righe incluse che
    // partecipano anche al sort (X/NX): senza condizione coincide con le
    // partecipanti di prima.
    long included = 0, total = 0;
    for (int i = 0; i < n; i++) {
      if (!rows.included(i)) continue;
      included++;
      if (rows.participates(i)) total++;
    }
    if (included == 0) {
      try {
        return Result.ok(Order.writer(dir, 0, 0).finish());
      } catch (IOException | RuntimeException e) {
        return Result.error(SortSpace.writeError(freeBytes(dir)));
      }
    }
    // Il filtro dei duplicati si applica a tutte le righe incluse (il comando
    // rifiuta X/NX): se una riga inclusa non partecipa, l'ordine compatto non
    // avrebbe piu' una corrispondenza riga per riga.
    if (filter != SortSpec.Filter.NONE && total != included) {
      return Result.error(SortSpec.xnxRefusal(SortSpec.token(filter, policy)));
    }
    long orderRows = Order.storedOnDisk((int) included, orderBudget) ? included : 0;
    SortSpace.Plan space = SortSpace.plan(freeBytes, total, orderRows, keyWidth);
    if (space.mode == SortSpace.Mode.REFUSE) {
      return Result.error(SortSpace.NO_SPACE);
    }
    // Un solo SORT esterno alla volta nella cartella di swap: due merge
    // concorrenti (anche di finestre diverse) pianificherebbero lo stesso
    // spazio libero e insieme lo esaurirebbero. Il lock e' tenuto per tutto il
    // merge; il suo file resta in place (vedi SortLock).
    SortLock lock;
    try {
      lock = SortLock.tryAcquire(dir);
    } catch (IOException | RuntimeException e) {
      return Result.error(SortSpace.writeError(freeBytes(dir)));
    }
    if (lock == null) return Result.error(SortSpace.BUSY);
    try (SortLock held = lock) {
      return sortLocked(dir, rows, fields, charset, memoryBudget, orderBudget, filter, policy, f,
          n, (int) included, keyWidth, total, space);
    }
  }

  /** Il merge vero e proprio, eseguito con il lock dello swap gia' preso. */
  private static Result sortLocked(Path dir, Rows rows, List<SortSpec.Field> fields,
                                   Charset charset, long memoryBudget, long orderBudget,
                                   SortSpec.Filter filter, SortSpec.Policy policy,
                                   Feedback f, int n, int included, int keyWidth, long total,
                                   SortSpace.Plan space) {
    boolean withKeys = space.mode == SortSpace.Mode.KEYS;
    if (total <= 1 && filter == SortSpec.Filter.NONE) {
      Order.Writer w = null;
      try {
        // Al massimo una riga partecipa: il suo posto fra le righe incluse non
        // cambia, quindi l'ordine e' l'identita' compattata (o completa).
        w = Order.writer(dir, included, orderBudget);
        int o = 0;
        for (int local = 0; local < n; local++) {
          if (rows.included(local)) w.set(o++, local);
        }
        return Result.ok(w.finish());
      } catch (IOException | RuntimeException e) {
        if (w != null) w.abort();
        return Result.error(SortSpace.writeError(freeBytes(dir)));
      }
    }

    int chunkRows = chunkRows(Math.max(1024, memoryBudget), keyWidth);
    List<SortRun> runs = new ArrayList<>();
    List<Entry> chunk = new ArrayList<>(Math.min(chunkRows, 65_536));
    long done = 0;
    try {
      for (int local = 0; local < n; local++) {
        if (!rows.included(local) || !rows.participates(local)) continue;
        String text = rows.text(local);
        int[][] keys = keys(text, fields, charset);
        chunk.add(new Entry(local, keys));
        done++;
        if (chunk.size() >= chunkRows) {
          runs.add(writeRun(dir, fields, withKeys, chunk));
          chunk = new ArrayList<>(Math.min(chunkRows, 65_536));
        }
        if (done % PUMP_ROWS == 0) {
          f.progress(done, total);
          if (f.cancelled()) return abort(runs, null);
        }
      }
      if (!chunk.isEmpty()) runs.add(writeRun(dir, fields, withKeys, chunk));
      chunk = null;

      while (runs.size() > MAX_FANIN) {
        List<SortRun> next = new ArrayList<>();
        try {
          for (int i = 0; i < runs.size(); i += MAX_FANIN) {
            List<SortRun> group = new ArrayList<>(
                runs.subList(i, Math.min(runs.size(), i + MAX_FANIN)));
            next.add(mergeToRun(dir, group, fields, charset, withKeys, rows, f));
          }
        } catch (IOException | RuntimeException e) {
          for (SortRun r : next) r.close();
          throw e;
        }
        for (SortRun r : runs) r.close();
        runs = next;
        if (f.cancelled()) return abort(runs, null);
      }

      Order order = finalMerge(dir, runs, n, included, fields, charset, withKeys, rows, filter,
          policy, f, orderBudget);
      for (SortRun r : runs) r.close();
      return Result.ok(order);
    } catch (Cancelled ignored) {
      return abort(runs, null);
    } catch (IOException | RuntimeException e) {
      // Sonda lo spazio prima di abort(): chiudere i run libererebbe spazio e
      // nasconderebbe un disco pieno dietro un errore generico.
      return abort(runs, Result.error(SortSpace.writeError(freeBytes(dir))));
    }
  }

  private static long orderBudget(long memoryBudget) {
    return Math.min(64L * 1024 * 1024, Math.max(4L * 1024 * 1024, memoryBudget / 4));
  }

  private static Result abort(List<SortRun> runs, Result result) {
    for (SortRun r : runs) r.close();
    return result == null ? Result.cancelled() : result;
  }

  private static int[][] keys(String text, List<SortSpec.Field> fields, Charset charset) {
    int[][] keys = new int[fields.size()][];
    for (int k = 0; k < fields.size(); k++) {
      SortSpec.Field field = fields.get(k);
      keys[k] = SortKey.of(text, field.start, field.end, charset);
    }
    return keys;
  }

  private static int compare(int[][] a, int posA, int[][] b, int posB,
                             List<SortSpec.Field> fields) {
    for (int k = 0; k < fields.size(); k++) {
      int c = SortKey.compare(a[k], b[k]);
      if (c != 0) return fields.get(k).asc ? c : -c;
    }
    return Integer.compare(posA, posB); // stabile: la posizione originale vince
  }

  private static SortRun writeRun(Path dir, List<SortSpec.Field> fields, boolean withKeys,
                                  List<Entry> chunk) throws IOException {
    chunk.sort((x, y) -> compare(x.keys, x.pos, y.keys, y.pos, fields));
    SortRun run = SortRun.create(dir, fields.size(), withKeys);
    try {
      for (Entry e : chunk) run.write(e.pos, e.keys);
      run.finishWriting();
      return run;
    } catch (IOException | RuntimeException e) {
      run.close();
      throw e;
    }
  }

  /** Una riga del blocco in memoria. */
  private static final class Entry {
    final int pos;
    final int[][] keys;

    Entry(int pos, int[][] keys) {
      this.pos = pos;
      this.keys = keys;
    }
  }

  /** Stato di un cursore nel merge: record corrente e chiavi (anche ricalcolate). */
  private static final class Node {
    final SortRun.Cursor cursor;
    final SortRun.Record record;
    final int[][] keys;

    Node(SortRun.Cursor cursor, SortRun.Record record, int[][] keys) {
      this.cursor = cursor;
      this.record = record;
      this.keys = keys;
    }
  }

  private static SortRun mergeToRun(Path dir, List<SortRun> group,
                                    List<SortSpec.Field> fields, Charset charset,
                                    boolean withKeys, Rows rows, Feedback fb)
      throws IOException {
    SortRun out = SortRun.create(dir, fields.size(), withKeys);
    try {
      PriorityQueue<Node> pq = openCursors(group, fields, charset, withKeys, rows);
      long done = 0;
      Node first;
      while ((first = pq.poll()) != null) {
        out.write(first.record.pos, first.keys);
        done++;
        if (done % PUMP_ROWS == 0) {
          if (fb.cancelled()) throw new Cancelled();
        }
        advance(pq, first, fields, charset, withKeys, rows);
      }
      out.finishWriting();
      return out;
    } catch (IOException | RuntimeException e) {
      out.close();
      throw e;
    }
  }

  private static Order finalMerge(Path dir, List<SortRun> runs, int n, int included,
                                  List<SortSpec.Field> fields, Charset charset,
                                  boolean withKeys, Rows rows, SortSpec.Filter filter,
                                  SortSpec.Policy policy, Feedback fb,
                                  long orderBudget) throws IOException {
    Order.Writer writer = Order.writer(dir, included, orderBudget);
    try {
      PriorityQueue<Node> pq = openCursors(runs, fields, charset, withKeys, rows);
      if (filter == SortSpec.Filter.NONE) {
        // L'ordine e' compatto quando INCLUDE/OMIT ha eliminato righe: gli
        // slot sono le sole righe incluse, in ordine originale. Una riga
        // inclusa che non partecipa (X/NX) resta al suo posto; le altre sono
        // riempite dalla sequenza ordinata dei run.
        int o = 0;
        for (int local = 0; local < n; local++) {
          if (!rows.included(local)) continue;
          if (!rows.participates(local)) {
            writer.set(o++, local);
            continue;
          }
          Node node = pq.poll();
          if (node == null) throw new IOException("sort merge exhausted");
          writer.set(o++, node.record.pos);
          advance(pq, node, fields, charset, withKeys, rows);
          if (o % PUMP_ROWS == 0) {
            if (fb.cancelled()) {
              writer.abort();
              throw new Cancelled();
            }
          }
        }
        return writer.finish();
      }
      // Filtro: lo scrittore ha la capienza del range ma riceve solo le righe
      // tenute (finish(actualSize)); il lookahead del filtro e' di una riga.
      final int[] out = {0};
      SortFilter.Sink sink = pos -> {
        try {
          writer.set(out[0]++, pos);
        } catch (IOException e) {
          throw new UncheckedIOException(e);
        }
      };
      SortFilter.Stream stream = new SortFilter.Stream(filter, policy);
      long seen = 0;
      Node node;
      while ((node = pq.poll()) != null) {
        stream.accept(node.record.pos, node.keys, sink);
        advance(pq, node, fields, charset, withKeys, rows);
        if (++seen % PUMP_ROWS == 0 && fb.cancelled()) throw new Cancelled();
      }
      stream.finish(sink);
      return writer.finish(out[0]);
    } catch (IOException | RuntimeException e) {
      writer.abort();
      throw e;
    }
  }

  private static PriorityQueue<Node> openCursors(List<SortRun> runs,
                                                 List<SortSpec.Field> fields, Charset charset,
                                                 boolean withKeys, Rows rows)
      throws IOException {
    PriorityQueue<Node> pq = new PriorityQueue<>(Math.max(1, runs.size()),
        (x, y) -> compare(x.keys, x.record.pos, y.keys, y.record.pos, fields));
    for (SortRun run : runs) {
      SortRun.Cursor c = run.cursor();
      SortRun.Record r = c.next();
      if (r == null) continue;
      int[][] keys = r.keys != null ? r.keys : keys(rows.text(r.pos), fields, charset);
      pq.add(new Node(c, r, keys));
    }
    return pq;
  }

  private static void advance(PriorityQueue<Node> pq, Node node,
                              List<SortSpec.Field> fields, Charset charset,
                              boolean withKeys, Rows rows) throws IOException {
    SortRun.Record r = node.cursor.next();
    if (r == null) return;
    int[][] keys = r.keys != null ? r.keys : keys(rows.text(r.pos), fields, charset);
    pq.add(new Node(node.cursor, r, keys));
  }

  /** Interruzione richiesta dall'utente (Esc). */
  static final class Cancelled extends RuntimeException {
    Cancelled() { super("cancelled", null, false, false); }
  }
}
