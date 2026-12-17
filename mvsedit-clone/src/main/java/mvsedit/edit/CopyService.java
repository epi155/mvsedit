package mvsedit.edit;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.prefix.PrefixParser;
import mvsedit.primary.Positions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Inserimento delle righe lette da {@code COPY} nel buffer corrente.
 *
 * <p>La destinazione e' una label ({@code AFTER}/{@code BEFORE}) oppure le
 * marche di prefisso {@code A}/{@code B}; un buffer senza righe non richiede
 * destinazione. Tutte le validazioni avvengono <b>prima</b> di toccare il
 * buffer: in un tab a record fissi una sola riga di origine piu' lunga del
 * LRECL rifiuta l'intero comando (mai un troncamento silenzioso). Puro e
 * headless-testabile: la lettura del file resta al controller.
 */
public final class CopyService {
  private CopyService() {}

  /** Esito di COPY, con la riga su cui portare il cursore. */
  public static final class Result {
    public boolean ok = true;
    public String message = "";
    /** Riga 0-based su cui portare il cursore, -1 = lasciarlo dov'e'. */
    public int cursorRow = -1;
  }

  /**
   * Copia {@code source} nel buffer alla destinazione richiesta.
   *
   * @param b           buffer di destinazione (EDIT)
   * @param source      righe del file di origine, gia' decodificate
   * @param spec        operandi di COPY (label e direzione)
   * @param marks       marche di prefisso correnti (solo A/B)
   * @param sourceLabel nome mostrato nei messaggi (di norma il nome del file)
   */
  public static Result copy(Buffer b, List<String> source, CopySpec spec,
                            Map<Integer, String> marks, String sourceLabel) {
    Result r = new Result();
    if (b == null) {
      r.ok = false;
      r.message = "No buffer";
      return r;
    }
    if (source == null || source.isEmpty()) {
      r.ok = false;
      r.message = "Source file is empty";
      return r;
    }
    if (!b.isEditable()) {
      r.ok = false;
      r.message = b.isLocked()
          ? "COPY is not available while locked (read-only)"
          : "COPY is not available in VIEW (read-only)";
      return r;
    }

    // ---- validazione della larghezza: nessun troncamento, rifiuto totale ----
    if (b.isFixedEdit()) {
      int max = b.getLrecl();
      for (String s : source) {
        if (!b.fitsRecord(s)) {
          r.ok = false;
          r.message = "COPY would exceed FIXED record of " + max + " bytes";
          return r;
        }
      }
    }

    // ---- destinazione ----
    List<Integer> positions = new ArrayList<>();
    boolean hasMarks = marks != null && !marks.isEmpty();
    if (spec.targetSet) {
      if (hasMarks) {
        r.ok = false;
        r.message = "COPY: specify AFTER/BEFORE or A/B marks, not both";
        return r;
      }
      int row = Positions.row(b, spec.label);
      if (row < 0 || row >= b.size()) {
        r.ok = false;
        r.message = "COPY: " + Positions.error(spec.label);
        return r;
      }
      positions.add(spec.before ? row : row + 1);
    } else if (hasMarks) {
      Map<Integer, Integer> after = new LinkedHashMap<>(), before = new LinkedHashMap<>();
      for (Map.Entry<Integer, String> e : marks.entrySet()) {
        if (e.getValue() == null || e.getValue().trim().isEmpty()) continue;
        PrefixParser.Parsed p = PrefixParser.parse(e.getValue());
        if (!p.valid) {
          r.ok = false;
          r.message = "Invalid prefix '" + e.getValue() + "'";
          return r;
        }
        int n = p.count <= 0 ? 1 : p.count;
        switch (p.op) {
          case "A": after.put(e.getKey(), n); break;
          case "B": before.put(e.getKey(), n); break;
          default:
            r.ok = false;
            r.message = "COPY accepts only A/B marks (found '" + e.getValue() + "')";
            return r;
        }
      }
      if (after.isEmpty() && before.isEmpty()) {
        r.ok = false;
        r.message = "COPY: mark A/B lines first";
        return r;
      }
      for (Map.Entry<Integer, Integer> e : after.entrySet())
        for (int t = 0; t < e.getValue(); t++) positions.add(e.getKey() + 1);
      for (Map.Entry<Integer, Integer> e : before.entrySet())
        for (int t = 0; t < e.getValue(); t++) positions.add(e.getKey());
    } else if (b.size() == 0) {
      positions.add(0);
    } else {
      r.ok = false;
      r.message = "COPY: specify AFTER/BEFORE label or A/B marks";
      return r;
    }

    // ---- applica: un solo passo di undo, inserimenti dal basso ----
    TreeMap<Integer, List<Line>> inserts = new TreeMap<>();
    for (int pos : positions) {
      int at = clampPos(pos, b.size());
      List<Line> rows = inserts.computeIfAbsent(at, k -> new ArrayList<>());
      for (String s : source) rows.add(new Line(s == null ? "" : s));
    }
    b.snapshot();
    for (Map.Entry<Integer, List<Line>> e : inserts.descendingMap().entrySet())
      b.getLines().addAll(clampPos(e.getKey(), b.size()), e.getValue());
    b.touch();
    b.clamp();

    int n = source.size();
    int k = positions.size();
    r.cursorRow = inserts.isEmpty() ? -1 : inserts.firstKey();
    r.message = n + (n == 1 ? " line" : " lines") + " copied from " + sourceLabel
        + (k > 1 ? " at " + k + " positions" : "");
    return r;
  }

  private static int clampPos(int p, int size) { return Math.max(0, Math.min(p, size)); }
}
