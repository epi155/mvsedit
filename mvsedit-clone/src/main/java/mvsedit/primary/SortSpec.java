package mvsedit.primary;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parsed SORT operands, following the IBM ISPF syntax:
 *
 * <pre>
 * SORT [.ZFIRST | .ZLAST] [labela labelb] [X | NX] [sort_field ...]
 * sort_field := [A|D] start_col [end_col]
 * </pre>
 *
 * <p>The columns are 1-based data columns and must lie inside the current
 * boundaries. Up to five sort fields are allowed: a field without an ending
 * column ends at the right boundary and can only be used alone. The A/D
 * operand may precede or follow the columns, and if it is given for one field
 * it must be given for all of them. A range can also be written with a hyphen
 * ({@code .A-.B}, {@code 5-15}), the manual draws it that way.
 *
 * <p>Pure data + validation, no Swing (headless-testable). The label range is
 * kept as names and resolved by the engine against the buffer.
 */
public final class SortSpec {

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

    Field(int start, int end, int dir) {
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
    for (String tok : toks) {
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
      if (tok.equals("A") || tok.equals("D")) {
        int d = tok.equals("A") ? 1 : -1;
        if (curStart >= 0) {                    // the order follows the columns
          if (curDir != 0) { s.error = "Invalid SORT operand '" + tok + "'"; return s; }
          curDir = d;
        } else {                                // the order precedes the columns
          if (pendingDir != 0) { s.error = "Invalid SORT operand '" + tok + "'"; return s; }
          pendingDir = d;
        }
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
    if (curStart >= 0) s.fields.add(new Field(curStart, curEnd, curDir));
    else if (pendingDir != 0) {
      // SORT D: the order alone applies to the whole bounded area
      s.fields.add(new Field(-1, -1, pendingDir));
    }
    return s.validate();
  }

  /** Splits the operands, expanding the hyphenated forms (5-15, .A-.B). */
  private static List<String> tokens(List<String> args) {
    List<String> out = new ArrayList<>();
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

  /** The checks that do not need the boundaries. */
  private SortSpec validate() {
    if (fields.size() > 5) { error = "Too many sort fields (max 5)"; return this; }
    boolean anyOrder = false, allOrder = true;
    for (Field f : fields) {
      anyOrder |= f.orderGiven;
      allOrder &= f.orderGiven;
      if (f.start != -1 && f.start < 1) { error = "Invalid sort column " + f.start; return this; }
      if (f.end >= 0 && f.start >= 0 && f.end < f.start) { error = "Invalid sort field " + f.start + "-" + f.end; return this; }
    }
    if (anyOrder && !allOrder) { error = "Specify A or D for every sort field"; return this; }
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
