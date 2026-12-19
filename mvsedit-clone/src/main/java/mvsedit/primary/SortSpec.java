package mvsedit.primary;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parsed SORT operands, following the IBM ISPF syntax and the clone filter
 * extension:
 *
 * <pre>
 * SORT [.ZFIRST | .ZLAST] [labela labelb] [X | NX] [sort_field ...]
 * SORT [UNIQUE [FIRST|LAST]] [.ZFIRST | .ZLAST] [labela labelb] [sort_field ...]
 * SORT [FIRSTDUP | LASTDUP | ALLDUPS | NODUPS] [.ZFIRST | .ZLAST]
 *      [labela labelb] [sort_field ...]
 * sort_field := [A|D] start_col [end_col]
 * </pre>
 *
 * <p>The columns are 1-based data columns and must lie inside the current
 * boundaries. Up to five sort fields are allowed: a field without an ending
 * column ends at the right boundary and can only be used alone. The A/D
 * operand is written before the columns of its field and is optional (a field
 * without it is ascending), so a missing order never makes the fields
 * ambiguous; a direction with no columns after it is an error. A range can
 * also be written with a hyphen ({@code .A-.B}, {@code 5-15}), the manual
 * draws it that way.
 *
 * <p>{@code UNIQUE} keeps one record per distinct key (the first by default,
 * the last with {@code LAST}). The duplicate options use the DFSORT names:
 * {@code FIRSTDUP} keeps the first record of every group of equal keys,
 * {@code LASTDUP} the last one, {@code ALLDUPS} the whole group and
 * {@code NODUPS} none of them, so only the keys that occur once survive. The
 * filter tokens are accepted anywhere among the operands; {@code FIRST}/{@code
 * LAST} are only valid with {@code UNIQUE}. The filter needs the whole record
 * inside the bounds and cannot be combined with {@code X}/{@code NX}.
 *
 * <p>Pure data + validation, no Swing (headless-testable). The label range is
 * kept as names and resolved by the engine against the buffer.
 */
public final class SortSpec {

  /** Post-sort filter. */
  public enum Filter {
    /** Plain SORT: every row of the range stays. */
    NONE,
    /** Keep one record per distinct key. */
    UNIQUE,
    /** Keep only the records whose key is duplicated. */
    DUPS
  }

  /**
   * Which record of a group of equal keys survives the filter.
   * {@code DROP} drops the whole duplicated group, so only the keys that occur
   * once survive.
   */
  public enum Policy { FIRST, LAST, ALL, DROP }

  /**
   * The filter token to show in messages, following the DFSORT names:
   * {@code UNIQUE}, {@code FIRSTDUP}, {@code LASTDUP}, {@code ALLDUPS} or
   * {@code NODUPS}.
   */
  public String token() {
    return token(filter, policy);
  }

  /** The message name of a filter/policy pair ({@code SORT} for no filter). */
  public static String token(Filter filter, Policy policy) {
    if (filter == null || filter == Filter.NONE) return "SORT";
    if (filter == Filter.UNIQUE) return "UNIQUE";
    if (policy == null) return "FIRSTDUP";
    switch (policy) {
      case LAST: return "LASTDUP";
      case ALL: return "ALLDUPS";
      case DROP: return "NODUPS";
      default: return "FIRSTDUP";
    }
  }

  /** Message for a filter combined with X or NX. */
  public static String xnxRefusal(String token) {
    return "SORT " + token + " cannot be combined with X or NX";
  }

  /** Message for a filter whose BOUNDS do not cover the whole record. */
  public static String boundsRefusal(String token) {
    return "SORT " + token + " needs the whole record in the bounds (BOUNDS *)";
  }

  /** Refusal of a filter that would keep no record at all. */
  public static String noDuplicates(String token) {
    return "SORT " + token + ": no duplicate keys - nothing removed";
  }

  /** Refusal of a {@code NODUPS} that would remove every record. */
  public static String allDuplicates(String token) {
    return "SORT " + token + ": all records have duplicate keys - nothing removed";
  }

  /** One comparison field: the columns to compare and their order. */
  public static final class Field {
    /** First column of the field (1-based data column); -1 = the left bound. */
    public final int start;
    /** Last column of the field (1-based, inclusive); -1 = the right bound. */
    public final int end;
    /** True when the field is sorted in ascending order (A or the default). */
    public final boolean asc;
    /** True when the order was written down (A or D). */
    public final boolean orderGiven;

    public Field(int start, int end, int dir) {
      this.start = start;
      this.end = end;
      this.asc = dir >= 0;
      this.orderGiven = dir != 0;
    }
  }

  /** Range labels (without the dot); null = the whole file. */
  public String labela, labelb;
  /** X: only the excluded lines are sorted. */
  public boolean xOnly;
  /** NX: only the lines that are not excluded are sorted. */
  public boolean nxOnly;
  /** Post-sort filter (UNIQUE/FIRSTDUP/LASTDUP/ALLDUPS/NODUPS); NONE = plain SORT. */
  public Filter filter = Filter.NONE;
  /** Internal switch of the duplicate filter; {@code FIRST} when not written. */
  public Policy policy = Policy.FIRST;
  /** Optional reduced DFSORT {@code INREC(...)} transform, before sorting. */
  public RecordTransform inrec;
  /** Optional reduced DFSORT {@code OUTREC(...)} transform, after sort/filter. */
  public RecordTransform outrec;
  /** Optional pre-sort {@code INCLUDE(...)} / {@code OMIT(...)} row filter. */
  public RecordCondition condition;
  /** The comparison fields (empty = the whole bounded area, ascending). */
  public final List<Field> fields = new ArrayList<>();
  /** Validation error, or null when the operands are well formed. */
  public String error;

  /** Parses the operands of a SORT command. */
  public static SortSpec parse(List<String> args) {
    SortSpec s = new SortSpec();
    if (args == null) return s;
    List<String> toks = tokens(args);
    int curStart = -1, curEnd = -1, curDir = 0; // the field being built
    int pendingDir = 0;                          // A/D written before the columns
    int labels = 0;
    String policyTok = null;                     // FIRST/LAST, checked at the end
    for (String tok : toks) {
      if (isConditionToken(tok)) {
        if (s.condition != null) {
          s.error = "Specify only one INCLUDE or OMIT";
          return s;
        }
        RecordCondition c = RecordCondition.parseOperand(tok);
        if (c.error != null) { s.error = c.error; return s; }
        s.condition = c;
        continue;
      }
      if (tok.startsWith("INREC(")) {
        if (s.inrec != null) { s.error = "SORT INREC can only be used once"; return s; }
        RecordTransform tr = RecordTransform.parseOperand(tok, "INREC");
        if (tr.error != null) { s.error = tr.error; return s; }
        s.inrec = tr;
        continue;
      }
      if (tok.startsWith("OUTREC(")) {
        if (s.outrec != null) { s.error = "SORT OUTREC can only be used once"; return s; }
        RecordTransform tr = RecordTransform.parseOperand(tok, "OUTREC");
        if (tr.error != null) { s.error = tr.error; return s; }
        s.outrec = tr;
        continue;
      }
      if (tok.equals("X")) {
        if (s.nxOnly) { s.error = "Specify either X or NX"; return s; }
        s.xOnly = true;
        continue;
      }
      if (tok.equals("NX")) {
        if (s.xOnly) { s.error = "Specify either X or NX"; return s; }
        s.nxOnly = true;
        continue;
      }
      if (tok.equals("UNIQUE")) {
        if (s.filter != Filter.NONE) { s.error = s.repeatedFilter(tok); return s; }
        s.filter = Filter.UNIQUE;
        continue;
      }
      Policy dup = duplicatePolicy(tok);          // FIRSTDUP/LASTDUP/ALLDUPS/NODUPS
      if (dup != null) {
        if (s.filter != Filter.NONE) { s.error = s.repeatedFilter(tok); return s; }
        s.filter = Filter.DUPS;
        s.policy = dup;
        continue;
      }
      if (tok.equals("FIRST") || tok.equals("LAST")) {
        if (policyTok != null) { s.error = "Invalid SORT operand '" + tok + "'"; return s; }
        policyTok = tok;
        continue;
      }
      if (tok.equals("A") || tok.equals("D")) {
        int d = tok.equals("A") ? 1 : -1;
        if (curStart >= 0) {                    // the columns are complete: A/D opens the next field
          s.fields.add(new Field(curStart, curEnd, curDir));
          curStart = -1; curEnd = -1; curDir = 0;
        }
        if (pendingDir != 0) { s.error = "Invalid SORT operand '" + tok + "'"; return s; }
        pendingDir = d;
        continue;
      }
      if (tok.startsWith(".")) {                // a range label
        if (labels == 0) s.labela = tok.substring(1);
        else if (labels == 1) s.labelb = tok.substring(1);
        else { s.error = "Too many labels in SORT"; return s; }
        labels++;
        continue;
      }
      if (tok.matches("\\d+")) {               // a column
        int n = Integer.parseInt(tok);
        if (curStart < 0) {
          curStart = n; curDir = pendingDir; pendingDir = 0;
        } else if (curEnd < 0) {
          curEnd = n;
        } else {                               // the field is complete: start a new one
          s.fields.add(new Field(curStart, curEnd, curDir));
          curStart = n; curEnd = -1; curDir = pendingDir; pendingDir = 0;
        }
        continue;
      }
      s.error = "Invalid SORT operand '" + tok + "'";
      return s;
    }
    if (curStart >= 0) {
      s.fields.add(new Field(curStart, curEnd, curDir));
    } else if (pendingDir != 0) {
      if (!s.fields.isEmpty()) {
        // a direction that is not followed by columns is a trailing order
        s.error = "Invalid SORT operand '" + (pendingDir > 0 ? "A" : "D") + "'";
        return s;
      }
      // SORT D: the order alone applies to the whole bounded area
      s.fields.add(new Field(-1, -1, pendingDir));
    }
    if (policyTok != null) {
      if (s.filter == Filter.NONE) {
        s.error = "Specify UNIQUE with " + policyTok;
        return s;
      }
      if (s.filter != Filter.UNIQUE) {
        s.error = policyTok + " can only be used with UNIQUE";
        return s;
      }
      s.policy = Policy.valueOf(policyTok);
    }
    return s.validate();
  }

  /** The internal policy of a DFSORT duplicate token, or null. */
  private static Policy duplicatePolicy(String tok) {
    switch (tok) {
      case "FIRSTDUP": return Policy.FIRST;
      case "LASTDUP": return Policy.LAST;
      case "ALLDUPS": return Policy.ALL;
      case "NODUPS": return Policy.DROP;
      default: return null;
    }
  }

  /** The error of a second filter token: the same one is invalid, two are exclusive. */
  private String repeatedFilter(String tok) {
    if (tok.equals(token())) return "Invalid SORT operand '" + tok + "'";
    return "Specify only one of UNIQUE, FIRSTDUP, LASTDUP, ALLDUPS or NODUPS";
  }

  /** Splits the operands, expanding the hyphenated forms (5-15, .A-.B). */
  private static List<String> tokens(List<String> args) {
    List<String> out = new ArrayList<>();
    for (int i = 0; i < args.size(); i++) {
      String a = args.get(i);
      if (a == null) continue;
      String raw = a.trim();
      if (raw.isEmpty()) continue;
      String up = raw.toUpperCase(Locale.ROOT);
      if (isConditionToken(raw)) {
        // INCLUDE/OMIT literals are case- and space-sensitive: collect the
        // operands without uppercasing or stripping their inner whitespace.
        StringBuilder sb = new StringBuilder(raw);
        boolean include = up.startsWith("INCLUDE");
        if (up.equals(include ? "INCLUDE" : "OMIT")
            && i + 1 < args.size() && args.get(i + 1) != null) {
          String next = args.get(i + 1).trim();
          if (next.startsWith("(")) {
            i++;
            sb.append(next);
          }
        }
        while (parenBalanceQuoted(sb) > 0 && i + 1 < args.size()) {
          i++;
          if (args.get(i) != null) sb.append(args.get(i).trim());
        }
        out.add(sb.toString());
        continue;
      }
      String verb = null;
      if (up.equals("INREC") || up.startsWith("INREC(")) verb = "INREC";
      else if (up.equals("OUTREC") || up.startsWith("OUTREC(")) verb = "OUTREC";
      if (verb != null) {
        StringBuilder sb = new StringBuilder(raw);
        if (up.equals(verb)) {
          if (i + 1 < args.size() && args.get(i + 1) != null
              && args.get(i + 1).trim().startsWith("(")) {
            i++;
            sb.append(args.get(i).trim());
          }
        }
        while (parenBalance(sb) > 0 && i + 1 < args.size()) {
          i++;
          if (args.get(i) != null) sb.append(args.get(i).trim());
        }
        out.add(sb.toString().replaceAll("\\s+", "").toUpperCase(Locale.ROOT));
        continue;
      }
      String t = up;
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

  private static int parenBalance(CharSequence s) {
    int bal = 0;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '(') bal++;
      else if (c == ')') bal--;
    }
    return bal;
  }

  /** Parenthesis balance ignoring literal text (single quotes, '' escaped). */
  private static int parenBalanceQuoted(CharSequence s) {
    int bal = 0;
    boolean quoted = false;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (quoted) {
        if (c == '\'') {
          if (i + 1 < s.length() && s.charAt(i + 1) == '\'') i++;
          else quoted = false;
        }
      } else if (c == '\'') {
        quoted = true;
      } else if (c == '(') {
        bal++;
      } else if (c == ')') {
        bal--;
      }
    }
    return bal;
  }

  private static boolean isConditionToken(String tok) {
    if (tok == null) return false;
    String up = tok.trim().toUpperCase(Locale.ROOT);
    return up.equals("INCLUDE") || up.startsWith("INCLUDE(")
        || up.equals("OMIT") || up.startsWith("OMIT(");
  }

  /** The checks that do not need the boundaries. */
  private SortSpec validate() {
    if (condition != null && (xOnly || nxOnly)) {
      error = xnxRefusal(condition.token());
      return this;
    }
    if (filter != Filter.NONE && (xOnly || nxOnly)) {
      error = xnxRefusal(token());
      return this;
    }
    if (fields.size() > 5) { error = "Too many sort fields (max 5)"; return this; }
    for (Field f : fields) {
      if (f.start != -1 && f.start < 1) { error = "Invalid sort column " + f.start; return this; }
      if (f.end >= 0 && f.start >= 0 && f.end < f.start) { error = "Invalid sort field " + f.start + "-" + f.end; return this; }
    }
    if (fields.size() > 1) {
      for (Field f : fields) {
        if (f.end < 0) { error = "Both start and end columns are required for each sort field"; return this; }
      }
    }
    // the fields cannot overlap
    List<Field> sorted = new ArrayList<>(fields);
    sorted.sort((x, y) -> x.start - y.start);
    for (int i = 1; i < sorted.size(); i++) {
      Field prev = sorted.get(i - 1), cur = sorted.get(i);
      int prevEnd = prev.end < 0 ? Integer.MAX_VALUE : prev.end;
      if (cur.start <= prevEnd) { error = "Sort fields cannot overlap"; return this; }
    }
    return this;
  }
}
