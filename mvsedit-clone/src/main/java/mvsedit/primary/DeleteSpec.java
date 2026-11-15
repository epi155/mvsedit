package mvsedit.primary;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parsed DELETE operands, following the IBM ISPF syntax:
 *
 * <pre>
 * DELETE | DEL [ALL] [labela labelb] [X | NX]
 * </pre>
 *
 * <p>{@code ALL} only says "all the selected lines" and rules out
 * NEXT/FIRST/PREV/LAST, which the manual explicitly refuses for DELETE (unlike
 * FIND, CHANGE and EXCLUDE): writing one of them is an error, never silently
 * ignored. Without a label range the range is the whole file (.ZFIRST .ZLAST),
 * so {@code DELETE ALL} deletes everything; a bare {@code DELETE} is refused as
 * a precaution (the manual's own note). One label alone is refused too: to
 * delete a single line the manual says to write the same label twice.
 *
 * <p>{@code X} keeps only the excluded lines, {@code NX} only the ones that are
 * not excluded; without them every line of the range is deleted. A range can
 * also be written with a hyphen ({@code .A-.B}, {@code 5-15}), like SORT.
 *
 * <p>Pure data + validation, no Swing (headless-testable). The two range
 * operands are kept as typed and resolved by the engine against the buffer:
 * a label ({@code .NAME}, dot required, .ZFIRST/.ZLAST included) or a 1-based
 * line number (a clone extension, like LOCATE n).
 */
public final class DeleteSpec {

  /** First range operand as typed (.NAME or a 1-based line number); null = none. */
  public String posa;
  /** Second range operand as typed; null = none. */
  public String posb;
  /** ALL was written (the whole file is the range: it only means "not NEXT"). */
  public boolean all;
  /** X: only the excluded lines are deleted. */
  public boolean xOnly;
  /** NX: only the lines that are not excluded are deleted. */
  public boolean nxOnly;
  /** Validation error, or null when the operands are well formed. */
  public String error;

  /** Parses the operands of a DELETE command. */
  public static DeleteSpec parse(List<String> args) {
    DeleteSpec s = new DeleteSpec();
    for (String tok : tokens(args)) {
      if (tok.equals("ALL")) {
        if (s.all) { s.error = "Invalid DELETE operand 'ALL'"; return s; }
        s.all = true;
      } else if (tok.equals("X")) {
        if (s.nxOnly) { s.error = "Specify either X or NX"; return s; }
        s.xOnly = true;
      } else if (tok.equals("NX")) {
        if (s.xOnly) { s.error = "Specify either X or NX"; return s; }
        s.nxOnly = true;
      } else if (isFindOnly(tok)) {
        // the manual: unlike FIND, CHANGE and EXCLUDE, DELETE accepts no
        // NEXT/FIRST/PREV/LAST: an explicit error, not a silent ignore
        s.error = "DELETE does not accept " + tok;
        return s;
      } else if (tok.startsWith(".") || tok.matches("\\d+")) {
        if (s.posa == null) s.posa = tok;
        else if (s.posb == null) s.posb = tok;
        else { s.error = "Too many operands in DELETE"; return s; }
      } else {
        s.error = "Invalid DELETE operand '" + tok + "'";
        return s;
      }
    }
    return s.validate();
  }

  /** The FIND-only operands the DELETE syntax refuses. */
  private static boolean isFindOnly(String tok) {
    return tok.equals("NEXT") || tok.equals("FIRST")
        || tok.equals("PREV") || tok.equals("LAST");
  }

  /** Splits the operands, expanding the hyphenated forms (5-15, .A-.B). */
  private static List<String> tokens(List<String> args) {
    List<String> out = new ArrayList<>();
    if (args == null) return out;
    for (String a : args) {
      if (a == null) continue;
      String t = a.trim().toUpperCase(Locale.ROOT);
      if (t.isEmpty()) continue;
      if (t.matches("\\d+-\\d+") || (t.startsWith(".") && t.matches("\\.[A-Z0-9_]+-\\.[A-Z0-9_]+"))) {
        int dash = t.indexOf('-');
        out.add(t.substring(0, dash));
        out.add(t.substring(dash + 1));
        continue;
      }
      out.add(t);
    }
    return out;
  }

  /** The range rules of the syntax (they need no buffer). */
  private DeleteSpec validate() {
    if (posa != null && posb == null) {
      error = "DELETE needs labela labelb (enter the same label twice to delete one line)";
    } else if (posa == null && !all) {
      // documentato: senza etichette il range sarebbe tutto il file, quindi
      // ALL e' obbligatorio per dire "tutto" (un DELETE nudo e' un errore)
      error = "DELETE needs a range (e.g. DELETE .A .B) or ALL";
    }
    return this;
  }
}
