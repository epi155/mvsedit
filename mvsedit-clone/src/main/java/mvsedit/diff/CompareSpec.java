package mvsedit.diff;

import java.util.List;

/**
 * Operando del comando primario {@code COMPARE}:
 *
 * <pre>
 * COMPARE [path]
 * </pre>
 *
 * <p>Il confronto e' sempre fra il contenuto del tab attivo e un file: il
 * formato (testo o record fissi), l'LRECL e il charset di lettura sono quelli
 * del tab, quindi non esistono operandi {@code TEXT}/{@code FIXED}. Senza path
 * il controller apre il file chooser; il path puo' essere tra apici (spazi
 * inclusi) e viene risolto dal controller con
 * {@link mvsedit.edit.PathRef}.
 *
 * <p>Parser puro e headless-testabile.
 */
public final class CompareSpec {
  /** Path come digitato (apici compresi), null quando manca. */
  public String path;
  /** Messaggio d'errore (inglese), null quando gli operandi sono validi. */
  public String error;

  public static CompareSpec parse(List<String> args) {
    CompareSpec s = new CompareSpec();
    if (args == null) return s;
    for (String a : args) {
      if (a == null || a.trim().isEmpty()) continue;
      if (s.path != null) {
        s.error = "COMPARE takes one file name";
        return s;
      }
      s.path = a;
    }
    return s;
  }

  /** True quando non ci sono errori. */
  public boolean ok() { return error == null; }
}
