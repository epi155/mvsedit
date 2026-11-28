package mvsedit.edit;

import java.util.List;

/**
 * Operandi del comando primario CUT secondo il manuale z/OS ISPF:
 *
 * <pre>
 * CUT [DISPLAY]
 * CUT [.ZFIRST .ZLAST | labela labelb | linenum1 linenum2]
 *     [DEFAULT | nome] [X | NX] [APPEND | REPLACE]
 * </pre>
 *
 * <p>Scelte del clone: {@code ASCII/EBCDIC/UTF8} sono accettati e ignorati;
 * il default di APPEND/REPLACE e' REPLACE (EDITSET non esiste); {@code DISPLAY}
 * e' riconosciuto ma non supportato; {@code .ZCSR} non e' una system label.
 * Gli operandi sono riconosciuti in qualsiasi ordine.
 *
 * <p>Parser puro e headless-testabile: non tocca il buffer ne' il disco.
 */
public final class CutSpec {
  /** Primo operando di range come digitato (label o numero), null = nessuno. */
  public String posa;
  /** Secondo operando di range come digitato, null = nessuno. */
  public String posb;
  /** Nome della clipboard come digitato, null = DEFAULT. */
  public String name;
  /** X: solo le righe escluse. */
  public boolean xOnly;
  /** NX: solo le righe non escluse. */
  public boolean nxOnly;
  /** APPEND: aggiunge alla clipboard esistente. */
  public boolean append;
  /** REPLACE esplicito (il default, ma serve per il conflitto con APPEND). */
  public boolean replace;
  /** DISPLAY: elenco delle clipboard (non supportato dal clone). */
  public boolean display;
  /** Errore di sintassi, null quando gli operandi sono ben formati. */
  public String error;

  /** Analizza gli argomenti gia' tokenizzati da {@code PrimaryParser}. */
  public static CutSpec parse(List<String> args) {
    CutSpec s = new CutSpec();
    if (args == null) return s;
    for (String raw : args) {
      String t = raw == null ? "" : raw.trim();
      if (t.isEmpty()) continue;
      switch (t.toUpperCase(java.util.Locale.ROOT)) {
        case "DISPLAY":
          if (s.display) { s.error = "Invalid CUT operand 'DISPLAY'"; return s; }
          s.display = true;
          break;
        case "X":
          if (s.nxOnly) { s.error = "Specify either X or NX"; return s; }
          s.xOnly = true;
          break;
        case "NX":
          if (s.xOnly) { s.error = "Specify either X or NX"; return s; }
          s.nxOnly = true;
          break;
        case "APPEND":
          if (s.replace) { s.error = "Specify either APPEND or REPLACE"; return s; }
          s.append = true;
          break;
        case "REPLACE":
          if (s.append) { s.error = "Specify either APPEND or REPLACE"; return s; }
          s.replace = true;
          break;
        case "ASCII": case "EBCDIC": case "UTF8": case "EDITSET":
          break; // accettati e ignorati: il clone salva gia' testo Unicode
        case "DEFAULT":
          if (s.name != null) { s.error = "CUT accepts one clipboard name"; return s; }
          s.name = ClipStore.DEFAULT_NAME;
          break;
        default:
          if (isPosition(t)) {
            if (s.posa == null) s.posa = t;
            else if (s.posb == null) s.posb = t;
            else { s.error = "CUT accepts at most two position operands"; return s; }
          } else {
            if (s.name != null) { s.error = "CUT accepts one clipboard name"; return s; }
            s.name = t;
          }
      }
    }
    if (s.display && (s.posa != null || s.name != null || s.xOnly || s.nxOnly
        || s.append || s.replace)) {
      s.error = "CUT DISPLAY takes no other operand";
      return s;
    }
    if (s.posa != null && s.posb == null) {
      s.error = "CUT needs two position operands (labela labelb or linenum1 linenum2)";
      return s;
    }
    return s;
  }

  /** Un operando e' una posizione se e' una label (punto) o un numero di riga. */
  static boolean isPosition(String t) {
    return t.startsWith(".") || t.matches("\\d+");
  }
}
