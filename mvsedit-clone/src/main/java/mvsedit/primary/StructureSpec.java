package mvsedit.primary;

import java.util.ArrayList;
import java.util.List;

/**
 * Operandi del comando {@code STRUCT}/{@code STRUCTURE} (estensione del clone):
 *
 * <pre>
 * STRUCTURE|STRUCT [group-01] [labela labelb]
 * </pre>
 *
 * <p>Il nome del record e' opzionale: senza nome il comando accetta solo un
 * file con un unico livello 01. Le due posizioni facoltative limitano la
 * ricerca e accettano una label ({@code .NAME}, {@code .ZFIRST}/{@code .ZLAST}
 * e gli alias {@code .ZF}/{@code .ZL}) o un numero di riga 1-based, anche nella
 * forma con il trattino ({@code .A-.B}, {@code 5-15}). Con una sola posizione
 * la ricerca va da li' alla fine del file.
 *
 * <p>Parser puro e headless-testabile: non tocca il buffer.
 */
public final class StructureSpec {
  /** Nome del livello 01 da cercare, null quando non e' stato digitato. */
  public String name;
  /** Prima posizione del range come digitata; null = inizio del file. */
  public String posa;
  /** Seconda posizione del range come digitata; null = fine del file. */
  public String posb;
  /** Errore di sintassi, null quando gli operandi sono ben formati. */
  public String error;

  /** Parses the operands of a STRUCT/STRUCTURE command. */
  public static StructureSpec parse(List<String> args) {
    StructureSpec s = new StructureSpec();
    List<String> toks = new ArrayList<>();
    if (args != null) {
      for (String a : args) toks.addAll(Positions.splitRange(a));
    }
    for (String tok : toks) {
      if (tok == null) continue;
      String t = tok.trim();
      if (t.isEmpty()) continue;
      if (t.startsWith(".") || t.matches("\\d+")) {
        if (s.posa == null) s.posa = t;
        else if (s.posb == null) s.posb = t;
        else { s.error = "Too many operands in STRUCT"; return s; }
      } else if (s.name == null) {
        s.name = unquote(t);
      } else {
        s.error = "Too many operands in STRUCT";
        return s;
      }
    }
    return s;
  }

  /** Removes the quotes around a name ({@code 'REC A'} -> {@code REC A}). */
  private static String unquote(String s) {
    if (s.length() >= 2
        && ((s.startsWith("'") && s.endsWith("'"))
            || (s.startsWith("\"") && s.endsWith("\"")))) {
      return s.substring(1, s.length() - 1);
    }
    return s;
  }
}
