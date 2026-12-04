package mvsedit.primary;

import mvsedit.model.Buffer;

import java.util.ArrayList;
import java.util.List;

/**
 * Risoluzione degli operandi di posizione dei comandi primari: una label
 * ({@code .NAME}, con o senza punto) oppure un numero di riga 1-based.
 *
 * <p>Le due system label virtuali {@code .ZFIRST} e {@code .ZLAST} sono
 * posizioni, non bookmark: valgono sempre la prima e l'ultima riga dati e
 * nessuna riga le mostra. Gli alias ISPF {@code .ZF} e {@code .ZL} valgono lo
 * stesso. {@code .ZCSR} non e' supportata (scelta del clone): viene trattata
 * come una label utente e quindi non trovata.
 *
 * <p>Classe pura e headless-testabile, condivisa da CUT/PASTE e da
 * {@link PrimaryEngine} (DELETE, SORT, EXCLUDE, ...).
 */
public final class Positions {
  private Positions() {}

  /**
   * Risolve una label (con o senza il punto iniziale).
   *
   * @return la riga 0-based, oppure -1 se la label o il file non hanno quella riga
   */
  public static int findLabel(Buffer b, String ref) {
    if (b == null || ref == null) return -1;
    String lab = (ref.startsWith(".") ? ref.substring(1) : ref).trim().toUpperCase();
    if (lab.isEmpty()) return -1;
    if (lab.equals("ZFIRST") || lab.equals("ZF")) return b.size() == 0 ? -1 : 0;
    if (lab.equals("ZLAST") || lab.equals("ZL")) return b.size() == 0 ? -1 : b.size() - 1;
    for (int i = 0; i < b.size(); i++) {
      String l = b.label(i);
      if (l != null && lab.equalsIgnoreCase(l)) return i;
    }
    return -1;
  }

  /**
   * Risolve un operando di posizione: {@code .label} / {@code .ZFIRST} /
   * {@code .ZLAST} oppure un numero di riga 1-based.
   *
   * @return la riga 0-based, oppure -1 se non esiste o l'operando non e' valido
   */
  public static int row(Buffer b, String token) {
    if (b == null || token == null) return -1;
    String t = token.trim();
    if (t.isEmpty()) return -1;
    if (t.startsWith(".")) return findLabel(b, t);
    try {
      return Integer.parseInt(t) - 1;
    } catch (NumberFormatException e) {
      return -1;
    }
  }

  /**
   * Espande la forma con il trattino di una posizione ({@code 5-15},
   * {@code .A-.B}) nei due operandi; un token normale resta com'e'.
   */
  public static List<String> splitRange(String token) {
    List<String> out = new ArrayList<>(2);
    if (token == null) return out;
    String t = token.trim().toUpperCase(java.util.Locale.ROOT);
    if (t.isEmpty()) return out;
    if (t.matches("\\d+-\\d+")
        || (t.startsWith(".") && t.matches("\\.[A-Z0-9_]+-\\.[A-Z0-9_]+"))) {
      int dash = t.indexOf('-');
      out.add(t.substring(0, dash));
      out.add(t.substring(dash + 1));
      return out;
    }
    out.add(t);
    return out;
  }

  /** Messaggio d'errore (inglese, come i messaggi di stato) per un operando. */
  public static String error(String token) {
    String t = token == null ? "" : token.trim();
    if (t.startsWith(".")) return "Label " + t + " not found";
    if (t.matches("\\d+")) return "Line " + t + " out of range";
    return "Invalid position '" + t + "'";
  }
}
