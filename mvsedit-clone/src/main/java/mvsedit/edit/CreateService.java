package mvsedit.edit;

import mvsedit.io.AtomicFile;
import mvsedit.io.FixedRecordAdapter;
import mvsedit.model.Buffer;
import mvsedit.prefix.PrefixEngine;
import mvsedit.primary.Positions;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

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
    public final List<Integer> rows = new ArrayList<>();
    /** True con le marche M/MM: le righe vanno tolte dal buffer. */
    public boolean move;
    /** True quando non c'erano ne' range ne' marche: tutto il buffer. */
    public boolean wholeFile;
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
      for (int i = from; i <= to; i++) s.rows.add(i);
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
    for (int i = 0; i < b.size(); i++) s.rows.add(i);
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
    if (target == null) throw new IOException("no target file");
    if (!replace && Files.exists(target))
      throw new FileAlreadyExistsException(target.toString());
    if (lrecl > 0) {
      Charset cs = fixedCharset == null ? StandardCharsets.ISO_8859_1 : fixedCharset;
      FixedRecordAdapter adapter = new FixedRecordAdapter(cs, lrecl);
      try {
        AtomicFile.writeRecords(target, lrecl, lines.size(),
            () -> new RecordCursor(lines, adapter));
      } catch (RecordError e) {
        throw e.io;
      }
    } else {
      Charset cs = textCharset == null ? StandardCharsets.UTF_8 : textCharset;
      AtomicFile.writeText(target, cs, lines);
    }
  }

  /** Iteratore di record che traduce l'IOException di {@code record}. */
  private static final class RecordCursor implements Iterator<byte[]> {
    private final List<String> lines;
    private final FixedRecordAdapter adapter;
    private int i;

    RecordCursor(List<String> lines, FixedRecordAdapter adapter) {
      this.lines = lines;
      this.adapter = adapter;
    }

    @Override public boolean hasNext() { return i < lines.size(); }

    @Override public byte[] next() {
      String s = lines.get(i++);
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
