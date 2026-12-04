package mvsedit.primary;

import java.util.ArrayList;
import java.util.List;

/**
 * Operandi del comando {@code TRIM} (estensione del clone, ISPF non ha un
 * equivalente):
 *
 * <pre>
 * TRIM [labela labelb] [X | NX]
 * </pre>
 *
 * <p>Senza operandi il comando agisce su tutto il file, come SORT/DELETE. Il
 * range e' inclusivo ed e' scritto come due label ({@code .NAME}, con
 * {@code .ZFIRST}/{@code .ZLAST} e gli alias {@code .ZF}/{@code .ZL}) o due
 * numeri di riga 1-based; con una sola posizione il range va da li' alla fine,
 * come SORT. E' accettata anche la forma con il trattino ({@code .A-.B},
 * {@code 5-15}). {@code X} limita il comando alle righe escluse, {@code NX}
 * alle altre.
 *
 * <p>Parser puro e headless-testabile: non tocca il buffer.
 */
public final class TrimSpec {
  /** Prima posizione del range come digitata; null = inizio del file. */
  public String posa;
  /** Seconda posizione del range come digitata; null = fine del file. */
  public String posb;
  /** X: solo le righe escluse. */
  public boolean xOnly;
  /** NX: solo le righe non escluse. */
  public boolean nxOnly;
  /** Errore di sintassi, null quando gli operandi sono ben formati. */
  public String error;

  /** Parses the operands of a TRIM command. */
  public static TrimSpec parse(List<String> args) {
    TrimSpec s = new TrimSpec();
    for (String tok : tokens(args)) {
      if (tok.equals("X")) {
        if (s.nxOnly) { s.error = "Specify either X or NX"; return s; }
        s.xOnly = true;
      } else if (tok.equals("NX")) {
        if (s.xOnly) { s.error = "Specify either X or NX"; return s; }
        s.nxOnly = true;
      } else if (tok.startsWith(".") || tok.matches("\\d+")) {
        if (s.posa == null) s.posa = tok;
        else if (s.posb == null) s.posb = tok;
        else { s.error = "Too many operands in TRIM"; return s; }
      } else {
        s.error = "Invalid TRIM operand '" + tok + "'";
        return s;
      }
    }
    return s;
  }

  /** Splits the operands, expanding the hyphenated forms (5-15, .A-.B). */
  private static List<String> tokens(List<String> args) {
    List<String> out = new ArrayList<>();
    if (args == null) return out;
    for (String a : args) out.addAll(Positions.splitRange(a));
    return out;
  }
}
