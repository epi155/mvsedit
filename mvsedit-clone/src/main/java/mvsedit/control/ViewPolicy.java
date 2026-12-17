package mvsedit.control;

import java.util.Set;

/**
 * Cosa e' permesso in VIEW (file aperto in sola lettura). Elenco bianco puro e
 * headless-testabile: la stessa regola vale per i comandi primari (riga
 * {@code Command ===>}) e per i comandi di prefisso.
 *
 * <p>In VIEW si puo' navigare, cercare, escludere e ispezionare (HEX, COLS,
 * BOUNDS, PROFILE, TABS, LABEL, LRECL, NULLS), aprire un altro file in un tab
 * (EDIT/VIEW), copiare (C/CC + CUT) e marcare; tutto cio' che
 * riscrive il file o la sua struttura (CHANGE, DELETE, SORT, UNDO, SAVE,
 * insert/delete/move, PASTE, MASK/CAPS) e' bloccato: il tentativo blocca
 * la tastiera come una cella protetta 3270 (Reset = Esc).
 */
public final class ViewPolicy {
  private ViewPolicy() {}

  /** Verbi primari permessi in VIEW (dopo l'espansione di "=" in RFIND). */
  private static final Set<String> PRIMARY = Set.of(
      // find / exclude / show
      "F", "FIND", "RFIND", "FINDNEXT",
      "EXCLUDE", "EXCLUDED", "EXC", "EX", "X",
      "HIDE",
      "FLIP", "S", "SHOW",
      // navigation
      "U", "UP", "D", "DOWN", "LEFT", "R", "RIGHT",
      "TOP", "UPMAX", "BOTTOM", "DOWNMAX",
      "L", "LOC", "LOCATE", "RESET", "RES",
      "RETRIEVE", "RETR",
      // file (sola uscita; SAVE/SAVE AS sono bloccati)
      "END", "CANCEL", "CAN",
      // apertura di un altro file in un tab (nessuna scrittura del buffer)
      "EDIT", "VIEW",
      // profile / display
      "NUM", "NUMBER", "NUMBERS", "SEQ", "SEQUENCE",
      "BOUNDS", "BNDS", "BOUND", "BND", "BOU",
      "COLS", "RENUM", "HEX", "TABS", "PROFILE", "LRECL", "NULLS",
      "LABEL", ".",
      // scrittura di un file esterno dalla selezione (C/range): non tocca il
      // buffer; le marche M sono rifiutate dal comando stesso in VIEW
      "CREATE", "REPLACE",
      // comandi che il clone non esegue (solo messaggio) o che non toccano il file
      "MOVE", "COMPARE", "SUBMIT", "PRINT",
      // lettura della copybook corrente, in una finestra separata
      "STRUCT", "STRUCTURE",
      "HELP", "?");

  /** Operazioni di prefisso permesse in VIEW. */
  private static final Set<String> PREFIX = Set.of(
      "X", "XX", "S", "SS",           // escludi / mostra
      "HX", "HXX",                     // HEX di riga
      "C", "CC",                       // copia (CUT copia soltanto)
      "COLS", "TABS", "BOUNDS",        // righelli
      "LABELDEF");                     // .name etichetta

  /** True se il verbo primario puo' girare in VIEW. */
  public static boolean allowsPrimary(String verb) {
    return verb != null && PRIMARY.contains(verb.trim().toUpperCase());
  }

  /** True se il comando di prefisso puo' girare in VIEW. */
  public static boolean allowsPrefix(String op) {
    return op != null && PREFIX.contains(op.trim().toUpperCase());
  }

  /** Messaggio (inglese, come i messaggi di stato) del rifiuto in VIEW. */
  public static String denied(String what) {
    String w = what == null ? "" : what.trim();
    return "Command not available in VIEW (read-only): " + (w.isEmpty() ? "operation" : w);
  }

  /** Messaggio (inglese) del rifiuto su un EDIT bloccato con {@code LOCK}. */
  public static String deniedLocked(String what) {
    String w = what == null ? "" : what.trim();
    return "Command not available while locked (read-only): " + (w.isEmpty() ? "operation" : w);
  }
}
