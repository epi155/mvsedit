package mvsedit.prefix;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Line commands typed on the "n Line(s) not Displayed" message row (the
 * placeholder of a collapsed excluded run). The message stands for the whole
 * hidden block, so a single-line command expands into the row-level forms
 * PrefixEngine already executes:
 *
 * <ul>
 *   <li>D deletes the whole block, one row at a time; S shows it whole (a
 *       deliberate simplification: the manual picks the n lines with the
 *       fewest leading blanks);</li>
 *   <li>F[n] / L[n] show the first / last n rows of the block (n = 1 when no
 *       count is typed, a count past the block size shows the whole block),
 *       the way the ISPF reference describes F and L on the excluded-lines
 *       message;</li>
 *   <li>C and M become C[n] / M[n] on the first row (n = block size), so one
 *       A/B/O target copies or moves the whole block;</li>
 *   <li>R becomes an RR pair carrying the same count: the block is repeated
 *       whole n times, never line by line;</li>
 *   <li>UC / LC and their block spellings UCC/UCUC and LCC/LCLC repeat per row
 *       (a block case command on the message row converts the whole hidden
 *       block); the four shifts repeat per row (a block shift is a shift of
 *       each line; &lt;&lt;/&gt;&gt;/((/)) move 2 columns, so they expand as
 *       &lt;2/&gt;2/(2/)2);</li>
 *   <li>A / B / O target the row after / before / at the block, OO its whole
 *       block (first and last hidden row);</li>
 *   <li>X is a no-op: those rows are excluded already;</li>
 *   <li>everything else (I, TE/TF/TS, COLS/MASK/TABS/BOUNDS, .labels, ...) is
 *       rejected with a red message and the mark stays on the message row.</li>
 * </ul>
 *
 * Pure and headless-testable (no Buffer, no Swing).
 */
public final class GapCommands {
  private GapCommands() {}

  /** Result of expanding one message-row command. */
  public static final class Expansion {
    public final boolean ok;
    public final String message;           // error text when !ok
    public final Map<Integer, String> ops; // row -> prefix form (empty = nothing to do)
    private Expansion(boolean ok, String message, Map<Integer, String> ops) {
      this.ok = ok;
      this.message = message;
      this.ops = ops;
    }
    private static Expansion good(Map<Integer, String> ops) {
      return new Expansion(true, "", ops);
    }
    private static Expansion bad(String message) {
      return new Expansion(false, message, new LinkedHashMap<>());
    }
  }

  /**
   * @param first first hidden row of the block (inclusive)
   * @param last  last hidden row of the block (inclusive)
   * @param raw   the 6-cell content of the message row
   * @return the row-level ops to merge into the prefix map; {@code ok=false}
   *         for an invalid or unsupported command (nothing must run then and
   *         the message row keeps its mark, like a bad prefix cell does).
   *         A stale mark (the block is gone) expands to nothing.
   */
  public static Expansion expand(int first, int last, String raw) {
    String text = raw == null ? "" : raw.trim();
    if (text.isEmpty()) return Expansion.good(new LinkedHashMap<>()); // no command typed
    PrefixParser.Parsed p = PrefixParser.parse(text);
    if (!p.valid) return Expansion.bad("Invalid prefix '" + text + "'");
    if (first < 0 || last < first) return Expansion.good(new LinkedHashMap<>()); // block gone

    int n = last - first + 1;
    Map<Integer, String> ops = new LinkedHashMap<>();
    String op = p.op;
    switch (op) {
      case "D": case "DD": // delete the whole block, one line at a time
      case "S": case "SS": // show the whole block
        for (int i = first; i <= last; i++) ops.put(i, op.startsWith("D") ? "D" : "S");
        return Expansion.good(ops);
      case "F": return Expansion.good(showFirst(first, last, p));
      case "L": return Expansion.good(showLast(first, last, p));
      case "X": case "XX":
        return Expansion.good(ops); // already excluded: nothing to do
      case "C": case "CC": return Expansion.good(blockSource(first, last, "C", n));
      case "M": case "MM": return Expansion.good(blockSource(first, last, "M", n));
      case "R": case "RR": { // RR pair: the block repeats whole, right after itself
        if (first == last) ops.put(first, withCount("R", p)); // one line: repeat in place
        else { ops.put(first, withCount("RR", p)); ops.put(last, withCount("RR", p)); }
        return Expansion.good(ops);
      }
      case "UC": case "LC": case "UCC": case "LCC": {
        String rowOp = op.startsWith("U") ? "UC" : "LC";
        for (int i = first; i <= last; i++) ops.put(i, rowOp);
        return Expansion.good(ops);
      }
      case "<": case "<<": return Expansion.good(shiftRows(first, last, "<", p, op.equals("<<")));
      case ">": case ">>": return Expansion.good(shiftRows(first, last, ">", p, op.equals(">>")));
      case "(": case "((": return Expansion.good(shiftRows(first, last, "(", p, op.equals("((")));
      case ")": case "))": return Expansion.good(shiftRows(first, last, ")", p, op.equals("))")));
      case "A": ops.put(last, withCount("A", p)); return Expansion.good(ops);   // after the block
      case "B": ops.put(first, withCount("B", p)); return Expansion.good(ops);  // before the block
      case "O": ops.put(first, withCount("O", p)); return Expansion.good(ops);  // overlay at the block
      case "OO": // overlay the whole hidden block: first and last receiving row
        ops.put(first, "OO");
        if (last != first) ops.put(last, "OO");
        return Expansion.good(ops);
      default:
        return Expansion.bad("Line command '" + text.toUpperCase()
            + "' not valid on excluded block");
    }
  }

  /** F[n]: the first n rows of the hidden block come back (n = 1 when no count
   *  is typed); a count past the block size shows the whole block. */
  private static Map<Integer, String> showFirst(int first, int last, PrefixParser.Parsed p) {
    int n = Math.max(1, p.count);
    Map<Integer, String> ops = new LinkedHashMap<>();
    for (int i = first; i <= last && i - first < n; i++) ops.put(i, "S");
    return ops;
  }

  /** L[n]: the last n rows of the hidden block come back (n = 1 when no count
   *  is typed); a count past the block size shows the whole block. */
  private static Map<Integer, String> showLast(int first, int last, PrefixParser.Parsed p) {
    int n = Math.max(1, p.count);
    Map<Integer, String> ops = new LinkedHashMap<>();
    for (int i = Math.max(first, last - n + 1); i <= last; i++) ops.put(i, "S");
    return ops;
  }

  /** C[n]/M[n] on the first row copies or moves rows first..last (n = block size).
   *  Blocks too big for the 6-cell field fall back to a CC/MM pair. */
  private static Map<Integer, String> blockSource(int first, int last, String verb, int n) {
    Map<Integer, String> ops = new LinkedHashMap<>();
    String single = verb + n;
    if (single.length() <= 6) ops.put(first, single);
    else { ops.put(first, verb + verb); ops.put(last, verb + verb); }
    return ops;
  }

  /** One row operation per hidden line; a block command without a count keeps
   *  its traditional explicit default of 2 (e.g. &lt;&lt; becomes &lt;2). */
  private static Map<Integer, String> shiftRows(int first, int last, String verb,
      PrefixParser.Parsed p, boolean block) {
    String s = p.count > 0 ? verb + p.count : block ? verb + "2" : verb;
    Map<Integer, String> ops = new LinkedHashMap<>();
    for (int i = first; i <= last; i++) ops.put(i, s);
    return ops;
  }

  private static String withCount(String verb, PrefixParser.Parsed p) {
    return p.count <= 0 ? verb : verb + p.count;
  }
}
