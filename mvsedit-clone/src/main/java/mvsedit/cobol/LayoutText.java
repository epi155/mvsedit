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
  /**
   * Tetto di caratteri della tabella: ogni riga e' larga quanto la clausola
   * piu' lunga e un copybook enorme non deve costruire una stringa senza
   * limite (la finestra STRUCT la terrebbe tutta in memoria).
   */
  public static final int MAX_CHARS = 4 * 1024 * 1024;

  /** Nota finale quando la tabella supera {@link #MAX_CHARS}. */
  static final String TRUNCATED = "... (table truncated)\n";
  /** Avviso quando il sorgente usa SYNC (gli offset restano non allineati). */
  private static final String SYNC_IGNORED = "* SYNC ignored: offsets are unaligned\n";

  private LayoutText() {}

  /** One rendered row: the field and its nesting depth. */
  private static final class Row {
    final CobolLayout.Field field;
    final int depth;
    Row(CobolLayout.Field field, int depth) { this.field = field; this.depth = depth; }
  }

  /** The whole table for the selected field, ending with a newline. */
  public static String render(CobolLayout layout, CobolLayout.Field selected) {
    return render(layout, selected, MAX_CHARS);
  }

  /**
   * The table for one memory area: the base level-01 record followed by its
   * level-01 {@code REDEFINES}, each with its own header, in source order. A
   * single record renders exactly like
   * {@link #render(CobolLayout, CobolLayout.Field)}.
   */
  public static String renderAll(CobolLayout layout, List<CobolLayout.Field> records) {
    return renderAll(layout, records, MAX_CHARS);
  }

  /** Come {@link #render(CobolLayout, CobolLayout.Field)} con un tetto esplicito (test). */
  static String render(CobolLayout layout, CobolLayout.Field selected, int maxChars) {
    if (layout == null || selected == null) return "";
    StringBuilder sb = new StringBuilder();
    appendBlock(sb, layout, selected, Math.max(1, maxChars), true);
    return sb.toString();
  }

  /** Come {@link #renderAll(CobolLayout, List)} con un tetto esplicito (test). */
  static String renderAll(CobolLayout layout, List<CobolLayout.Field> records, int maxChars) {
    if (layout == null || records == null || records.isEmpty()) return "";
    if (records.size() == 1) return render(layout, records.get(0), maxChars);
    int limit = Math.max(1, maxChars);
    StringBuilder sb = new StringBuilder();
    if (layout.syncIgnored) sb.append(SYNC_IGNORED);
    for (int i = 0; i < records.size(); i++) {
      if (i > 0) {
        if (sb.length() + 1 > limit) { sb.append(TRUNCATED); break; }
        sb.append('\n');
      }
      if (sb.length() + 1 > limit) { sb.append(TRUNCATED); break; }
      if (appendBlock(sb, layout, records.get(i), limit, false)) break;
    }
    return sb.toString();
  }

  /** Appende un blocco (intestazione, riga vuota, tabella); true se ha troncato. */
  private static boolean appendBlock(StringBuilder sb, CobolLayout layout,
      CobolLayout.Field selected, int limit, boolean syncNote) {
    if (syncNote && layout.syncIgnored) sb.append(SYNC_IGNORED);
    CobolLayout.Field record = layout.recordOf(selected);
    boolean item = selected.parent != null;
    if (item) {
      sb.append("ITEM ").append(selected.name)
        .append("   RECORD ").append(record == null ? selected.name : record.name)
        .append("   OFFSET ").append(selected.start)
        .append("   LENGTH ").append(selected.totalLength)
        .append("   FIELDS ").append(layout.fieldCount(selected))
        .append('\n');
    } else {
      sb.append("RECORD ").append(selected.name);
      if (selected.redefines != null) {
        sb.append(" REDEFINES ").append(selected.redefines);
      }
      sb.append("   LENGTH ").append(selected.totalLength)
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
    String head = left("LVL", wLvl) + "  "
        + left("NAME", wName) + "  "
        + left("PICTURE / CLAUSES", wClause) + "  "
        + left("TYPE", wType) + "  "
        + right("START", wStart) + "  "
        + right("END", wEnd) + "  "
        + right("LEN", wLen) + '\n';
    if (sb.length() + head.length() > limit) {
      sb.append(TRUNCATED);
      return true;
    }
    sb.append(head);
    for (Row r : rows) {
      CobolLayout.Field f = r.field;
      String line = left(level(f.level), wLvl) + "  "
          + left(name(r), wName) + "  "
          + left(f.clausesText(), wClause) + "  "
          + left(f.type(), wType) + "  "
          + right(String.valueOf(f.start), wStart) + "  "
          + right(String.valueOf(f.end), wEnd) + "  "
          + right(String.valueOf(f.length), wLen) + '\n';
      if (sb.length() + line.length() > limit) {
        sb.append(TRUNCATED);
        return true;
      }
      sb.append(line);
    }
    return false;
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
