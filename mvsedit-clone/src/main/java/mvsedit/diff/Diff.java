package mvsedit.diff;

import java.util.ArrayList;
import java.util.List;

/**
 * Diff di righe fra la copia in editor e il file su disco: puro, senza Swing e
 * senza I/O, cosi' e' headless-testabile.
 *
 * <p>L'allineamento e' una LCS esatta (Hirschberg: O(n*m) tempo, O(min(n,m))
 * spazio) finche' il prodotto delle righe resta entro {@link #MAX_CELLS}; oltre
 * quella soglia si ripiega su un confronto posizionale dopo aver tolto il
 * prefisso e il suffisso comuni, che e' comunque utile e non consuma memoria.
 * Un file oltre {@link #MAX_LINES} righe non viene confrontato ({@link #rows}
 * restituisce null): il chiamante lo dice all'utente.
 *
 * <p>Il testo restituito da {@link #render} e' in stile unified diff con i
 * numeri di riga delle due versioni; i tratti uguali lontani dalle modifiche
 * sono riassunti nelle intestazioni {@code @@}.
 */
public final class Diff {
  /** Oltre questo numero di righe per lato il diff viene rifiutato. */
  public static final int MAX_LINES = 200_000;
  /** Limite di celle (n*m) per la LCS esatta; oltre si usa il ripiego. */
  public static final long MAX_CELLS = 40_000_000L;

  /** Tipo di una riga del diff. */
  public enum Kind { SAME, DELETE, INSERT }

  /** Una riga allineata: testo e numero di riga (1-based, 0 = assente). */
  public static final class Row {
    public final Kind kind;
    public final String text;
    public final int oldLine;
    public final int newLine;

    Row(Kind kind, String text, int oldLine, int newLine) {
      this.kind = kind;
      this.text = text;
      this.oldLine = oldLine;
      this.newLine = newLine;
    }
  }

  private Diff() {}

  /**
   * Allinea le due versioni.
   *
   * @return le righe (uguali, cancellate, inserite) oppure null quando un lato
   *         supera {@link #MAX_LINES} righe
   */
  public static List<Row> rows(List<String> oldLines, List<String> newLines) {
    List<String> a = oldLines == null ? List.of() : oldLines;
    List<String> b = newLines == null ? List.of() : newLines;
    if (a.size() > MAX_LINES || b.size() > MAX_LINES) return null;
    List<int[]> matches = new ArrayList<>();
    long cells = (long) a.size() * (long) b.size();
    if (cells <= MAX_CELLS) {
      lcs(a, 0, a.size(), b, 0, b.size(), matches);
    } else {
      fallbackMatches(a, b, matches);
    }
    return buildRows(a, b, matches);
  }

  /** Righe aggiunte e rimosse: {@code [added, removed]}. */
  public static int[] summary(List<Row> rows) {
    int added = 0, removed = 0;
    if (rows != null) {
      for (Row r : rows) {
        if (r.kind == Kind.INSERT) added++;
        else if (r.kind == Kind.DELETE) removed++;
      }
    }
    return new int[] { added, removed };
  }

  /** True quando le due versioni coincidono (nessuna riga aggiunta o tolta). */
  public static boolean identical(List<Row> rows) {
    int[] s = summary(rows);
    return s[0] == 0 && s[1] == 0;
  }

  /**
   * Testo del diff in stile unified, con {@code context} righe di contesto
   * attorno a ogni modifica.
   *
   * @param oldLabel intestazione della versione in editor (gia' localizzata)
   * @param newLabel intestazione della versione su disco (gia' localizzata)
   */
  public static List<String> render(List<Row> rows, String oldLabel, String newLabel,
                                    int context) {
    List<String> out = new ArrayList<>();
    out.add("--- " + (oldLabel == null ? "" : oldLabel));
    out.add("+++ " + (newLabel == null ? "" : newLabel));
    if (rows == null || rows.isEmpty()) return out;
    int ctx = Math.max(0, context);
    int n = rows.size();
    boolean[] changed = new boolean[n];
    for (int i = 0; i < n; i++) changed[i] = rows.get(i).kind != Kind.SAME;

    int idx = 0;
    while (idx < n) {
      while (idx < n && !changed[idx]) idx++;
      if (idx >= n) break;
      int end = idx;
      // una modifica piu' vicina di 2*context righe uguali appartiene allo stesso blocco
      for (int j = idx; j < n; j++) {
        if (changed[j]) end = j;
        else if (j - end > 2 * ctx) break;
      }
      int hunkEnd = Math.min(n, end + ctx + 1);
      int hunkStart = Math.max(0, idx - ctx);
      int oldCount = 0, newCount = 0, oldStart = 0, newStart = 0;
      for (int i = hunkStart; i < hunkEnd; i++) {
        Row r = rows.get(i);
        if (r.kind != Kind.INSERT) {
          if (oldCount == 0) oldStart = r.oldLine;
          oldCount++;
        }
        if (r.kind != Kind.DELETE) {
          if (newCount == 0) newStart = r.newLine;
          newCount++;
        }
      }
      out.add("@@ -" + oldStart + "," + oldCount + " +" + newStart + "," + newCount + " @@");
      for (int i = hunkStart; i < hunkEnd; i++) {
        Row r = rows.get(i);
        out.add(line(r));
      }
      idx = hunkEnd;
    }
    return out;
  }

  private static String line(Row r) {
    char marker = r.kind == Kind.SAME ? ' ' : r.kind == Kind.DELETE ? '-' : '+';
    String o = r.oldLine == 0 ? "      " : String.format("%6d", r.oldLine);
    String w = r.newLine == 0 ? "      " : String.format("%6d", r.newLine);
    return marker + o + " " + w + "  " + r.text;
  }

  // ---- allineamento ----

  private static List<Row> buildRows(List<String> a, List<String> b, List<int[]> matches) {
    List<Row> out = new ArrayList<>();
    int ai = 0, bi = 0;
    for (int[] m : matches) {
      while (ai < m[0]) { out.add(new Row(Kind.DELETE, a.get(ai), ai + 1, 0)); ai++; }
      while (bi < m[1]) { out.add(new Row(Kind.INSERT, b.get(bi), 0, bi + 1)); bi++; }
      out.add(new Row(Kind.SAME, a.get(m[0]), ai + 1, bi + 1));
      ai++;
      bi++;
    }
    while (ai < a.size()) { out.add(new Row(Kind.DELETE, a.get(ai), ai + 1, 0)); ai++; }
    while (bi < b.size()) { out.add(new Row(Kind.INSERT, b.get(bi), 0, bi + 1)); bi++; }
    return out;
  }

  /**
   * Ripiego per file enormi: prefisso e suffisso uguali restano allineati, il
   * resto viene confrontato riga per riga nella stessa posizione.
   */
  private static void fallbackMatches(List<String> a, List<String> b, List<int[]> matches) {
    int n = a.size(), m = b.size();
    int p = 0;
    while (p < n && p < m && a.get(p).equals(b.get(p))) p++;
    int s = 0;
    while (s < n - p && s < m - p && a.get(n - 1 - s).equals(b.get(m - 1 - s))) s++;
    for (int i = 0; i < p; i++) matches.add(new int[] { i, i });
    int mid = Math.min(n - s, m - s);
    for (int i = p; i < mid; i++) {
      if (a.get(i).equals(b.get(i))) matches.add(new int[] { i, i });
    }
    for (int k = 0; k < s; k++) matches.add(new int[] { n - s + k, m - s + k });
  }

  /**
   * Hirshberg LCS: riempie {@code matches} con le coppie (indice in a, indice
   * in b) della sottosequenza comune piu' lunga, in ordine crescente.
   */
  private static void lcs(List<String> a, int a0, int a1, List<String> b, int b0, int b1,
                          List<int[]> matches) {
    int n = a1 - a0, m = b1 - b0;
    if (n <= 0 || m <= 0) return;
    if (n == 1) {
      String s = a.get(a0);
      for (int j = b0; j < b1; j++) {
        if (s.equals(b.get(j))) {
          matches.add(new int[] { a0, j });
          return;
        }
      }
      return;
    }
    int mid = (a0 + a1) >>> 1;
    int[] fwd = lengths(a, a0, mid, b, b0, b1, true);
    int[] bwd = lengths(a, mid, a1, b, b0, b1, false);
    int best = -1, split = 0;
    for (int j = 0; j <= m; j++) {
      int v = fwd[j] + bwd[m - j]; // bwd e' indicizzato per lunghezza del suffisso
      if (v > best) { best = v; split = j; }
    }
    lcs(a, a0, mid, b, b0, b0 + split, matches);
    lcs(a, mid, a1, b, b0 + split, b1, matches);
  }

  /**
   * LCS fra {@code a[a0..a1)} e un prefisso (o suffisso) di {@code b}.
   * L'array ha lunghezza {@code m+1}: l'elemento j e' la LCS con le prime j
   * righe di b (forward) o con le ultime j righe di b (backward).
   */
  private static int[] lengths(List<String> a, int a0, int a1,
                               List<String> b, int b0, int b1, boolean forward) {
    int m = b1 - b0;
    int[] prev = new int[m + 1];
    int[] cur = new int[m + 1];
    if (forward) {
      for (int i = a0; i < a1; i++) {
        String s = a.get(i);
        for (int j = 1; j <= m; j++) {
          cur[j] = s.equals(b.get(b0 + j - 1))
              ? prev[j - 1] + 1
              : Math.max(prev[j], cur[j - 1]);
        }
        int[] t = prev; prev = cur; cur = t;
        java.util.Arrays.fill(cur, 0);
      }
    } else {
      for (int i = a1 - 1; i >= a0; i--) {
        String s = a.get(i);
        for (int j = 1; j <= m; j++) {
          cur[j] = s.equals(b.get(b1 - j))
              ? prev[j - 1] + 1
              : Math.max(prev[j], cur[j - 1]);
        }
        int[] t = prev; prev = cur; cur = t;
        java.util.Arrays.fill(cur, 0);
      }
    }
    return prev;
  }
}
