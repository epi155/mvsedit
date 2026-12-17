package mvsedit.edit;

import mvsedit.model.Buffer;
import mvsedit.prefix.ClipPaste;
import mvsedit.prefix.PrefixEngine;
import mvsedit.primary.Positions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.PrimitiveIterator;
import java.util.stream.IntStream;

/**
 * Logica dei comandi primari CUT e PASTE, indipendente dalla UI.
 *
 * <p>CUT copia (o sposta, con le marche M/MM) le righe selezionate dalle marche
 * C/CC/M/MM oppure dal range di posizioni; senza marche e senza range copia
 * l'intero file. X/NX filtrano la selezione sulle righe escluse. PASTE incolla
 * con le marche A/B/O/OO oppure in una posizione esplicita (AFTER/BEFORE label);
 * su un file vuoto incolla senza label. Il metodo e' puro rispetto alla UI:
 * riceve buffer, specifica, marche e archivio, quindi e' headless-testabile.
 */
public final class ClipService {
  private ClipService() {}

  /** Esito di CUT/PASTE, con la riga su cui portare il cursore. */
  public static final class Result {
    public boolean ok = true;
    public String message = "";
    /** Riga 0-based su cui portare il cursore, -1 = lasciarlo dov'e'. */
    public int cursorRow = -1;
  }

  // ---- CUT ----

  public static Result cut(Buffer b, CutSpec spec, Map<Integer, String> marks, ClipStore store) {
    Result r = new Result();
    if (spec == null) spec = new CutSpec();
    if (spec.display) {
      r.ok = false;
      r.message = "CUT DISPLAY is not supported in the clone";
      return r;
    }
    if (spec.error != null) {
      r.ok = false;
      r.message = spec.error;
      return r;
    }
    if (b == null) {
      r.ok = false;
      r.message = "No buffer";
      return r;
    }
    String name = ClipStore.normalize(spec.name);
    if (!ClipStore.valid(name)) {
      r.ok = false;
      r.message = "Invalid buffer name '" + (spec.name == null ? "" : spec.name) + "'";
      return r;
    }

    List<Integer> kept = new ArrayList<>(); // solo per un M/MM (marche)
    IntStream stream;
    boolean move = false;
    if (spec.posa != null) {
      int from = Positions.row(b, spec.posa);
      if (from < 0) { r.ok = false; r.message = "CUT: " + Positions.error(spec.posa); return r; }
      int to = Positions.row(b, spec.posb);
      if (to < 0) { r.ok = false; r.message = "CUT: " + Positions.error(spec.posb); return r; }
      if (from >= b.size()) { r.ok = false; r.message = "CUT: " + Positions.error(spec.posa); return r; }
      if (to >= b.size()) { r.ok = false; r.message = "CUT: " + Positions.error(spec.posb); return r; }
      if (from > to) {
        r.ok = false;
        r.message = "CUT: the first position is after the second";
        return r;
      }
      stream = IntStream.rangeClosed(from, to);
    } else if (anyMark(marks)) {
      PrefixEngine.CutSource src = PrefixEngine.cutSource(marks);
      if (!src.ok) { r.ok = false; r.message = src.message; return r; }
      move = src.move;
      stream = src.rows.stream().mapToInt(Integer::intValue);
    } else {
      // Nessuna marca, nessun range: l'intero file (righe escluse comprese).
      stream = IntStream.range(0, b.size());
    }

    if (spec.xOnly) stream = stream.filter(b::isExcluded);
    else if (spec.nxOnly) stream = stream.filter(row -> !b.isExcluded(row));

    // Il limite di 8 MiB si controlla riga per riga, prima di accumulare il
    // testo: un CUT dell'intero file su milioni di righe si ferma subito,
    // senza materializzare tutto (OOM) per poi rifiutarlo.
    List<String> texts = new ArrayList<>();
    PrimitiveIterator.OfInt it = stream.iterator();
    long bytes = 0;
    while (it.hasNext()) {
      int row = it.nextInt();
      if (row < 0 || row >= b.size()) continue;
      String s = b.text(row);
      long add = ClipStore.bodyBytesOf(s);
      if (bytes + add > ClipStore.MAX_BYTES) {
        r.ok = false;
        r.message = new ClipStore.TooLargeException().getMessage();
        return r;
      }
      bytes += add;
      texts.add(s);
      if (move) kept.add(row);
    }

    if (texts.isEmpty()) {
      r.message = "No lines to cut";
      return r;
    }

    String replaceNote = "";
    if (!spec.append && store.exists(name) && !store.readableBySession(name))
      replaceNote = " (previous content was not readable by this session)";

    try {
      if (spec.append && store.exists(name)) {
        ClipStore.Header old = store.header(name);
        if (old == null || old.legacy || !store.readableBySession(name)) {
          r.ok = false;
          r.message = "Clipboard " + name + " is not readable by this session; specify REPLACE";
          return r;
        }
        store.append(name, texts);
      } else {
        store.saveNew(name, texts); // crea anche le clipboard nuove (controlla il limite)
      }
    } catch (ClipStore.TooLargeException e) {
      r.ok = false;
      r.message = e.getMessage();
      return r;
    } catch (ClipStore.LimitException e) {
      r.ok = false;
      r.message = e.getMessage()
          + "; replace an existing clipboard or close the windows that created one";
      return r;
    } catch (IOException e) {
      r.ok = false;
      r.message = "Clipboard error: " + e.getMessage();
      return r;
    }

    // Sposta solo le righe effettivamente copiate (dopo il filtro X/NX) e solo
    // in EDIT modificabile: in VIEW o bloccato le righe non si possono togliere.
    boolean doMove = move && b.isEditable();
    if (doMove) {
      b.snapshot();
      // righe in ordine decrescente, unite in intervalli contigui: un M di un
      // blocco enorme e' una sola cancellazione in blocco
      List<Integer> sorted = new ArrayList<>(kept);
      sorted.sort((x, y) -> Integer.compare(y, x));
      int end = -1, start = -1;
      for (int row : sorted) {
        if (row < 0 || row >= b.size()) continue;
        if (end < 0) { end = row; start = row; }
        else if (row == start - 1) start = row;
        else { b.removeRows(start, end - start + 1); end = row; start = row; }
      }
      if (end >= 0) b.removeRows(start, end - start + 1);
      b.touch();
      b.clamp();
    }

    int n = texts.size();
    r.message = n + (n == 1 ? " line " : " lines ")
        + (spec.append ? "appended to buffer " : (doMove ? "moved to buffer " : "copied to buffer "))
        + name + replaceNote;
    return r;
  }

  // ---- PASTE ----

  public static Result paste(Buffer b, PasteSpec spec, Map<Integer, String> marks, ClipStore store) {
    Result r = new Result();
    if (spec == null) spec = new PasteSpec();
    if (spec.error != null) {
      r.ok = false;
      r.message = spec.error;
      return r;
    }
    if (b == null) {
      r.ok = false;
      r.message = "No buffer";
      return r;
    }
    if (!b.isEditable()) {
      r.ok = false;
      r.message = b.isLocked()
          ? mvsedit.control.ViewPolicy.deniedLocked("PASTE")
          : mvsedit.control.ViewPolicy.denied("PASTE");
      return r;
    }
    String name = ClipStore.normalize(spec.name);
    if (!ClipStore.valid(name)) {
      r.ok = false;
      r.message = "Invalid buffer name '" + (spec.name == null ? "" : spec.name) + "'";
      return r;
    }
    if (!store.exists(name)) {
      r.ok = false;
      r.message = "Clipboard " + name + " does not exist";
      return r;
    }
    ClipStore.Header header = store.header(name);
    if (header == null) {
      r.ok = false;
      r.message = "Clipboard " + name + " is not readable";
      return r;
    }
    if (!store.readableBySession(name)) {
      r.ok = false;
      r.message = "Clipboard " + name + " belongs to another session and is not readable here";
      return r;
    }

    List<String> clip;
    try {
      clip = store.load(name);
    } catch (ClipStore.TooLargeException e) {
      r.ok = false;
      r.message = e.getMessage();
      return r;
    } catch (IOException e) {
      r.ok = false;
      r.message = "Clipboard error: " + e.getMessage();
      return r;
    }
    if (clip.isEmpty()) {
      r.ok = false;
      r.message = "clipboard buffer is empty";
      return r;
    }

    boolean hasMarks = anyMark(marks);
    ClipPaste.Result pr;
    if (spec.hasTarget) {
      if (hasMarks) {
        r.ok = false;
        r.message = "PASTE: specify AFTER/BEFORE or A/B/O/OO marks, not both";
        return r;
      }
      int row = Positions.findLabel(b, spec.label);
      if (row < 0) {
        r.ok = false;
        r.message = "Label " + spec.label + " not found";
        return r;
      }
      pr = ClipPaste.insertAt(b, clip, spec.before ? row : row + 1);
    } else if (hasMarks) {
      pr = ClipPaste.apply(b, clip, marks);
    } else if (b.size() == 0) {
      // file appena creato: nessuna label necessaria
      pr = ClipPaste.insertAt(b, clip, 0);
    } else {
      r.ok = false;
      r.message = "PASTE: mark A/B/O/OO lines or specify AFTER/BEFORE label";
      return r;
    }
    if (!pr.ok) {
      r.ok = false;
      r.message = pr.message;
      return r;
    }

    r.cursorRow = pr.firstRow;
    r.message = pr.message + " from buffer " + name;
    if (spec.delete) {
      try {
        store.delete(name);
        r.message += "; clipboard " + name + " deleted";
      } catch (IOException e) {
        r.message += "; could not delete clipboard " + name + ": " + e.getMessage();
      }
    }
    return r;
  }

  private static boolean anyMark(Map<Integer, String> marks) {
    if (marks == null) return false;
    for (String v : marks.values()) if (v != null && !v.trim().isEmpty()) return true;
    return false;
  }
}
