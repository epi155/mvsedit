package mvsedit.cobol;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders a {@link CobolLayout} as the monospaced table of the STRUCT /
 * STRUCTURE command.
 *
 * <p>Columns: {@code LVL NAME PICTURE/CLAUSES TYPE START END LEN}; positions
 * are 1-based bytes, {@code LEN} is one occurrence and {@code END} is the last
 * byte of all the occurrences. A level-01 (or 77) name prints the whole record;
 * any other name prints its subtree with the owning record and the absolute
 * offset in the title. Pure, so the table can be checked headless.
 */
public final class LayoutText {
  private LayoutText() {}

  /** One rendered row: the field and its nesting depth. */
  private static final class Row {
    final CobolLayout.Field field;
    final int depth;
    Row(CobolLayout.Field field, int depth) { this.field = field; this.depth = depth; }
  }

  /** The whole table for the selected field, ending with a newline. */
  public static String render(CobolLayout layout, CobolLayout.Field selected) {
    if (layout == null || selected == null) return "";
    CobolLayout.Field record = layout.recordOf(selected);
    boolean item = selected.parent != null;
    StringBuilder sb = new StringBuilder();
    if (layout.syncIgnored) sb.append("* SYNC ignored: offsets are unaligned\n");
    if (item) {
      sb.append("ITEM ").append(selected.name)
        .append("   RECORD ").append(record == null ? selected.name : record.name)
        .append("   OFFSET ").append(selected.start)
        .append("   LENGTH ").append(selected.totalLength)
        .append("   FIELDS ").append(layout.fieldCount(selected))
        .append('\n');
    } else {
      sb.append("RECORD ").append(selected.name)
        .append("   LENGTH ").append(selected.totalLength)
        .append("   FIELDS ").append(layout.fieldCount(selected))
        .append('\n');
    }
    sb.append('\n');

    List<Row> rows = new ArrayList<>();
    collect(selected, 0, rows);

    int wLvl = 3, wName = 4, wClause = 17, wType = 4, wStart = 5, wEnd = 3, wLen = 3;
    for (Row r : rows) {
      wLvl = Math.max(wLvl, String.valueOf(r.field.level).length());
      wName = Math.max(wName, name(r).length());
      wClause = Math.max(wClause, r.field.clausesText().length());
      wType = Math.max(wType, r.field.type().length());
      wStart = Math.max(wStart, String.valueOf(r.field.start).length());
      wEnd = Math.max(wEnd, String.valueOf(r.field.end).length());
      wLen = Math.max(wLen, String.valueOf(r.field.length).length());
    }
    sb.append(left("LVL", wLvl)).append("  ")
      .append(left("NAME", wName)).append("  ")
      .append(left("PICTURE / CLAUSES", wClause)).append("  ")
      .append(left("TYPE", wType)).append("  ")
      .append(right("START", wStart)).append("  ")
      .append(right("END", wEnd)).append("  ")
      .append(right("LEN", wLen)).append('\n');
    for (Row r : rows) {
      CobolLayout.Field f = r.field;
      sb.append(left(level(f.level), wLvl)).append("  ")
        .append(left(name(r), wName)).append("  ")
        .append(left(f.clausesText(), wClause)).append("  ")
        .append(left(f.type(), wType)).append("  ")
        .append(right(String.valueOf(f.start), wStart)).append("  ")
        .append(right(String.valueOf(f.end), wEnd)).append("  ")
        .append(right(String.valueOf(f.length), wLen)).append('\n');
    }
    return sb.toString();
  }

  private static void collect(CobolLayout.Field f, int depth, List<Row> out) {
    out.add(new Row(f, depth));
    for (CobolLayout.Field c : f.children) collect(c, depth + 1, out);
  }

  /** Name column: two spaces per nesting level, FILLER kept as a label. */
  private static String name(Row r) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < r.depth; i++) sb.append("  ");
    sb.append(r.field.filler ? "FILLER" : r.field.name);
    return sb.toString();
  }

  /** COBOL levels are written with two digits (01, 05, 10, 77). */
  private static String level(int level) {
    return level < 10 ? "0" + level : String.valueOf(level);
  }

  private static String left(String s, int w) {
    String t = s == null ? "" : s;
    if (t.length() >= w) return t;
    StringBuilder sb = new StringBuilder(t);
    while (sb.length() < w) sb.append(' ');
    return sb.toString();
  }

  private static String right(String s, int w) {
    String t = s == null ? "" : s;
    if (t.length() >= w) return t;
    StringBuilder sb = new StringBuilder();
    while (sb.length() < w - t.length()) sb.append(' ');
    return sb.append(t).toString();
  }
}
