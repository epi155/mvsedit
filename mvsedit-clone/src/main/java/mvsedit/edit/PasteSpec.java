package mvsedit.edit;

import java.util.List;

/**
 * Operandi del comando primario PASTE secondo il manuale z/OS ISPF:
 *
 * <pre>
 * PASTE [DEFAULT | nome] [AFTER | BEFORE label] [KEEP | DELETE] [ASIS]
 * </pre>
 *
 * <p>Scelte del clone: {@code ASIS} e' accettato e ignorato (le clipboard sono
 * gia' testo e non c'e' conversione da sospendere); il default di KEEP/DELETE
 * e' KEEP (EDITSET non esiste); il token dopo AFTER/BEFORE e' sempre la label,
 * anche quando coincide con una keyword.
 *
 * <p>Parser puro e headless-testabile.
 */
public final class PasteSpec {
  /** Nome della clipboard come digitato, null = DEFAULT. */
  public String name;
  /** Label di AFTER/BEFORE come digitata; null = nessun target primario. */
  public String label;
  /** True per BEFORE, false per AFTER. */
  public boolean before;
  /** True quando AFTER/BEFORE e' stato scritto. */
  public boolean hasTarget;
  /** DELETE: la clipboard viene rimossa dopo un incollaggio riuscito. */
  public boolean delete;
  /** KEEP esplicito (il default, serve per il conflitto con DELETE). */
  public boolean keep;
  /** ASIS: accettato e ignorato. */
  public boolean asis;
  /** Errore di sintassi, null quando gli operandi sono ben formati. */
  public String error;

  /** Analizza gli argomenti gia' tokenizzati da {@code PrimaryParser}. */
  public static PasteSpec parse(List<String> args) {
    PasteSpec s = new PasteSpec();
    if (args == null) return s;
    for (int i = 0; i < args.size(); i++) {
      String t = args.get(i) == null ? "" : args.get(i).trim();
      if (t.isEmpty()) continue;
      switch (t.toUpperCase(java.util.Locale.ROOT)) {
        case "AFTER": case "BEFORE":
          if (s.hasTarget) { s.error = "PASTE accepts one AFTER/BEFORE operand"; return s; }
          if (i + 1 >= args.size() || args.get(i + 1) == null
              || args.get(i + 1).trim().isEmpty()) {
            s.error = "PASTE " + t.toUpperCase(java.util.Locale.ROOT) + " needs a label";
            return s;
          }
          s.hasTarget = true;
          s.before = t.equalsIgnoreCase("BEFORE");
          s.label = args.get(++i).trim();
          break;
        case "KEEP":
          if (s.delete) { s.error = "Specify either KEEP or DELETE"; return s; }
          s.keep = true;
          break;
        case "DELETE":
          if (s.keep) { s.error = "Specify either KEEP or DELETE"; return s; }
          s.delete = true;
          break;
        case "ASIS":
          s.asis = true;
          break;
        case "EDITSET":
          break; // accettato e ignorato (nel clone non c'e' un edit set)
        case "DEFAULT":
          if (s.name != null) { s.error = "PASTE accepts one clipboard name"; return s; }
          s.name = ClipStore.DEFAULT_NAME;
          break;
        default:
          if (s.name != null) { s.error = "PASTE accepts one clipboard name"; return s; }
          s.name = t;
      }
    }
    return s;
  }
}
