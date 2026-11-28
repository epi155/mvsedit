package mvsedit.primary;

import mvsedit.model.Buffer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Operandi del comando primario RESET, secondo la sintassi z/OS ISPF:
 *
 * <pre>
 * RESET [CHANGE] [COMMAND] [ERROR] [EXCLUDED] [FIND] [HIDE]
 *       [LABEL] [SOURCE] [SPECIAL] [ALL]
 *       [.ZFIRST .ZLAST | labela labelb | linenum1 linenum2]
 * </pre>
 *
 * <p>Gli operandi possono comparire in qualsiasi ordine. Senza operandi RESET
 * esegue tutti gli operandi tranne LABEL; con {@code ALL} esegue davvero tutto,
 * LABEL compreso. Il range e' inclusivo e vale per le operazioni sulle righe
 * (escluse, speciali, flag, comandi, label); FIND non lo rispetta, come sul
 * manuale.
 *
 * <p>Classe pura e testabile headless: la risoluzione delle label avviene in
 * {@link #resolve(Buffer)}.
 */
public final class ResetSpec {
  public boolean change, command, errorFlag, excluded, find, hide, label, special, all;
  /** Nessun operando esplicito: default "tutto tranne LABEL". */
  public boolean defaults;
  /** Operando SOURCE riconosciuto e ignorato (solo mainframe). */
  public boolean source;

  /** Estremi del range (0-based, inclusivi). */
  public int from = 0, to = -1;
  public String labela, labelb;
  /** Errore di sintassi o di risoluzione, null quando il comando e' valido. */
  public String error;

  public static ResetSpec parse(List<String> args) {
    ResetSpec s = new ResetSpec();
    List<String> range = new ArrayList<>();
    boolean keywords = false;
    if (args != null) {
      for (String tok : args) {
        if (tok == null || tok.isEmpty()) continue;
        String up = tok.toUpperCase(Locale.ROOT);
        if (tok.charAt(0) == '.' || tok.matches("\\d+")) {
          range.add(tok);
          continue;
        }
        keywords = true;
        switch (up) {
          case "CHANGE": s.change = true; break;
          case "COMMAND": s.command = true; break;
          case "ERROR": s.errorFlag = true; break;
          case "EXCLUDED": case "EXCLUDE": case "EXC": case "EX": case "X":
            s.excluded = true; break;
          case "FIND": s.find = true; break;
          case "HIDE": s.hide = true; break;
          case "LABEL": s.label = true; break;
          case "SPECIAL": s.special = true; break;
          case "SOURCE": s.source = true; break;
          case "ALL":
            // "Resetta tutto": anche HIDE, righe speciali e label.
            s.all = true;
            s.change = s.command = s.errorFlag = s.excluded = true;
            s.find = s.hide = s.label = s.special = true;
            break;
          default:
            s.error = "Invalid RESET operand '" + tok + "'";
            return s;
        }
      }
    }
    if (!keywords) {
      s.defaults = true;
      s.change = s.command = s.errorFlag = s.excluded = true;
      s.find = s.hide = s.special = true;
      s.label = false; // RESET senza operandi non tocca le label
    }
    if (!range.isEmpty()) {
      if (range.size() == 1) {
        s.error = "RESET needs two labels or two line numbers";
        return s;
      }
      if (range.size() > 2) {
        s.error = "Too many RESET range operands";
        return s;
      }
      s.labela = range.get(0);
      s.labelb = range.get(1);
    }
    return s;
  }

  /** True quando almeno un'azione e' stata selezionata. */
  public boolean any() {
    return change || command || errorFlag || excluded || find || hide || label || special;
  }

  /**
   * Risolve il range contro il buffer. Aggiorna {@link #from}/{@link #to}
   * (0-based, inclusivi) e {@link #error}. Un buffer vuoto da' un range vuoto
   * (from=0, to=-1) invece di un errore.
   */
  public ResetSpec resolve(Buffer b) {
    if (error != null) return this; // errore di sintassi: non lo si cancella
    int size = b == null ? 0 : b.size();
    from = 0;
    to = size - 1;
    if (labela == null) return this;
    boolean numA = labela.matches("\\d+"), numB = labelb.matches("\\d+");
    if (numA != numB) {
      error = "RESET range needs two labels or two line numbers";
      return this;
    }
    int a, z;
    if (numA) {
      try {
        a = Integer.parseInt(labela);
        z = Integer.parseInt(labelb);
      } catch (NumberFormatException e) {
        error = "Invalid RESET line number";
        return this;
      }
      if (a < 1 || z < 1) {
        error = "Invalid RESET line number";
        return this;
      }
      a--;
      z--;
    } else {
      a = find(b, labela);
      if (a < 0) { error = "Label " + labela + " not found"; return this; }
      z = find(b, labelb);
      if (z < 0) { error = "Label " + labelb + " not found"; return this; }
    }
    // il manuale: l'ordine delle due label non conta
    if (a > z) { int t = a; a = z; z = t; }
    from = Math.max(0, a);
    to = Math.min(size - 1, z);
    if (size == 0) { from = 0; to = -1; }
    return this;
  }

  /** Label / .ZFIRST / .ZLAST; -1 quando non esiste. */
  private static int find(Buffer b, String ref) {
    return PrimaryEngine.findLabel(b, ref);
  }
}
