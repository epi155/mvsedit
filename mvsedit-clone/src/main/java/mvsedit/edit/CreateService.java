package mvsedit.edit;

import mvsedit.io.AtomicFile;
import mvsedit.io.FixedRecordAdapter;
import mvsedit.model.Buffer;
import mvsedit.prefix.PrefixEngine;
import mvsedit.primary.Positions;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;

/**
 * Selezione e scrittura dei comandi {@code CREATE}/{@code REPLACE}.
 *
 * <p>{@link #select} e' puro e headless-testabile: risolve il range di label o
 * le marche {@code C}/{@code M}, oppure l'intero buffer. {@link #write} scrive
 * il file di destinazione in modo atomico (testo o record fissi) e, con
 * {@code replace=false}, fallisce se il target esiste gia'.
 */
public final class CreateService {
  private CreateService() {}

  /** Righe selezionate, con l'eventuale richiesta di spostamento (M). */
  public static final class Selection {
    public boolean ok = true;
    public String error = "";
    /**
     * Righe selezionate. Per un range o per l'intero file e' una vista lazy
     * ({@link RangeRows}): nessuna lista di milioni di {@link Integer}. Le
     * marche C/M restano una lista vera (sono poche righe digitate).
     */
    public List<Integer> rows = new ArrayList<>();
    /** True con le marche M/MM: le righe vanno tolte dal buffer. */
    public boolean move;
    /** True quando non c'erano ne' range ne' marche: tutto il buffer. */
    public boolean wholeFile;

    /** Prima riga selezionata, {@link Integer#MAX_VALUE} quando non ce n'e'. */
    public int firstRow() {
      if (rows.isEmpty()) return Integer.MAX_VALUE;
      if (rows instanceof RangeRows) return ((RangeRows) rows).from;
      int min = Integer.MAX_VALUE;
      for (int row : rows) min = Math.min(min, row);
      return min;
    }

    /** Ultima riga selezionata, -1 quando non ce n'e'. */
    public int lastRow() {
      if (rows.isEmpty()) return -1;
      if (rows instanceof RangeRows) return ((RangeRows) rows).to;
      int max = -1;
      for (int row : rows) max = Math.max(max, row);
      return max;
    }
  }

  /**
   * True quando un CREATE/REPLACE riuscito deve legare il tab al file creato:
   * il buffer non ha ancora un file e la scrittura ha coperto l'intero buffer.
   * Con una selezione parziale il file non rispecchia il buffer, quindi un
   * SAVE successivo lo sovrascriverebbe con un contenuto diverso.
   */
  public static boolean bindsTab(Path currentFile, Selection sel) {
    return currentFile == null && sel != null && sel.wholeFile;
  }

  /** Nome del dataset del target: nome semplice, path intero alla radice. */
  public static String datasetName(Path target) {
    if (target == null) return null;
    return target.getFileName() == null ? target.toString()
        : target.getFileName().toString();
  }

  /** Vista lazy di un intervallo inclusivo di indici (nessuna allocazione). */
  private static final class RangeRows extends AbstractList<Integer> implements RandomAccess {
    final int from, to;

    RangeRows(int from, int to) {
      this.from = from;
      this.to = to;
    }

    @Override public Integer get(int index) {
      if (index < 0 || index >= size()) throw new IndexOutOfBoundsException("index " + index);
      return from + index;
    }

    @Override public int size() { return to < from ? 0 : to - from + 1; }
  }

  /**
   * Risolve la selezione: range di due label, marche C/CC/M/MM, altrimenti
   * l'intero buffer. Range e marche insieme sono un errore; le righe oltre la
   * fine del buffer vengono ignorate (come per CUT).
   *
   * @param verb {@code CREATE} o {@code REPLACE}, per i messaggi
   */
  public static Selection select(Buffer b, CreateSpec spec, Map<Integer, String> marks,
                                 String verb) {
    Selection s = new Selection();
    String v = verb == null ? "CREATE" : verb;
    if (b == null) {
      s.ok = false;
      s.error = "No buffer";
      return s;
    }
    boolean hasMarks = marks != null && !marks.isEmpty();
    if (spec != null && spec.posa != null) {
      if (hasMarks) {
        s.ok = false;
        s.error = v + ": specify labels or C/M marks, not both";
        return s;
      }
      int from = Positions.row(b, spec.posa);
      if (from < 0 || from >= b.size()) {
        s.ok = false;
        s.error = v + ": " + Positions.error(spec.posa);
        return s;
      }
      int to = Positions.row(b, spec.posb);
      if (to < 0 || to >= b.size()) {
        s.ok = false;
        s.error = v + ": " + Positions.error(spec.posb);
        return s;
      }
      if (from > to) {
        s.ok = false;
        s.error = v + ": the first label is after the second";
        return s;
      }
      s.rows = new RangeRows(from, to);
      return s;
    }
    if (hasMarks) {
      PrefixEngine.CutSource src = PrefixEngine.cutSource(marks);
      if (!src.ok) {
        s.ok = false;
        s.error = src.message.replaceFirst("^CUT", v);
        return s;
      }
      s.move = src.move;
      for (int r : src.rows)
        if (r >= 0 && r < b.size()) s.rows.add(r);
      return s;
    }
    s.wholeFile = true;
    s.rows = new RangeRows(0, b.size() - 1);
    return s;
  }

  /**
   * Scrive le righe in {@code target} in modo atomico. Con {@code replace}
   * false un target esistente fa fallire la scrittura.
   *
   * @param lines        testi delle righe, gia' nell'ordine finale
   * @param textCharset  charset del file di testo (null = UTF-8)
   * @param fixedCharset charset dei record fissi (null = ISO-8859-1)
   * @param lrecl        &gt; 0 per i record fissi, 0 per il testo
   */
  public static void write(Path target, boolean replace, List<String> lines,
                           Charset textCharset, Charset fixedCharset, int lrecl)
      throws IOException {
    write(target, replace, lines, lines == null ? 0 : lines.size(),
        textCharset, fixedCharset, lrecl);
  }

  /**
   * Scrittura streaming: le righe arrivano da un {@link Iterable} e il conteggio
   * e' noto, quindi CREATE/REPLACE su un file enorme non costruisce mai la
   * lista completa dei testi. Con {@code replace} false il target viene creato
   * con un hard link atomico: se esiste gia' la scrittura fallisce senza
   * sovrascriverlo (niente controllo-poi-scrittura).
   *
   * @param lines        testi delle righe, gia' nell'ordine finale
   * @param count        numero di righe che {@code lines} produrra'
   */
  public static void write(Path target, boolean replace, Iterable<String> lines, long count,
                           Charset textCharset, Charset fixedCharset, int lrecl)
      throws IOException {
    if (target == null) throw new IOException("no target file");
    if (lrecl > 0) {
      Charset cs = fixedCharset == null ? StandardCharsets.ISO_8859_1 : fixedCharset;
      FixedRecordAdapter adapter = new FixedRecordAdapter(cs, lrecl);
      try {
        AtomicFile.writeRecords(target, lrecl, count,
            () -> new RecordCursor(lines, adapter), replace);
      } catch (RecordError e) {
        throw e.io;
      }
    } else {
      Charset cs = textCharset == null ? StandardCharsets.UTF_8 : textCharset;
      AtomicFile.writeText(target, cs, lines, replace);
    }
  }

  /** Iteratore di record che traduce l'IOException di {@code record}. */
  private static final class RecordCursor implements Iterator<byte[]> {
    private final Iterator<String> lines;
    private final FixedRecordAdapter adapter;

    RecordCursor(Iterable<String> lines, FixedRecordAdapter adapter) {
      this.lines = lines.iterator();
      this.adapter = adapter;
    }

    @Override public boolean hasNext() { return lines.hasNext(); }

    @Override public byte[] next() {
      String s = lines.next();
      try {
        return adapter.record(s);
      } catch (IOException e) {
        throw new RecordError(e);
      }
    }
  }

  private static final class RecordError extends RuntimeException {
    final IOException io;
    RecordError(IOException io) { super(io); this.io = io; }
  }
}
