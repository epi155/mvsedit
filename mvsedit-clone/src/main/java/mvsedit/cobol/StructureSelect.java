package mvsedit.cobol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Selects the level-01 record a {@code STRUCT}/{@code STRUCTURE} command must
 * lay out, in a fixed-format COBOL source (pure, headless-testable).
 *
 * <p>Only level-01 entries are accepted: a name that belongs to a level 05, 77
 * or to an 88 condition is an error. Without a name the range must contain
 * exactly one level-01 record, otherwise the caller is asked for the name.
 * The label range only limits the search: the structure always runs from the
 * selected level 01 to the next level 01, the next level 77, a
 * {@code SECTION}/{@code DIVISION} header or the end of the file.
 *
 * <p>A level-01 entry that {@code REDEFINES} a previous level 01 is not a
 * second record: it is another view of the same memory area, so a record and
 * its redefinitions count as one. Without a name the whole area is laid out
 * (the base record followed by its redefinitions) and the structure runs
 * through them, to the first level 01 that is not a redefinition of the area.
 */
public final class StructureSelect {

  /** Outcome of the selection: the record lines, or a ready status message. */
  public static final class Result {
    /** 0-based line of the selected level-01 entry, -1 when not found. */
    public int start = -1;
    /** Exclusive end of the structure (next record/section/division or EOF). */
    public int stop = -1;
    /** Name of the selected record, uppercase as written in the source. */
    public String name;
    /** True when the selection covers a whole area (base + redefinitions). */
    public boolean area;
    /** Ready English status message when the selection failed, else null. */
    public String error;

    public boolean found() { return start >= 0 && stop > start; }
  }

  private StructureSelect() {}

  /**
   * Selects the record in the inclusive line range {@code [from, to]}.
   *
   * @param name level-01 name, or null/empty when the command has none
   */
  public static Result find(List<String> lines, int from, int to, String name) {
    Result r = new Result();
    String wanted = name == null ? "" : name.trim();
    if (lines == null || lines.isEmpty()) {
      r.error = "STRUCT: no level-01 record found";
      return r;
    }
    int a = Math.max(0, from);
    int b = Math.min(lines.size() - 1, to);
    if (b < a) {
      r.error = "STRUCT: no level-01 record found";
      return r;
    }
    CobolLayout whole = CobolLayout.parseRange(lines, a, b + 1);
    CobolLayout.Field selected = null;
    List<CobolLayout.Field> area = null;
    if (wanted.isEmpty()) {
      List<List<CobolLayout.Field>> areas = areas(whole);
      if (areas.isEmpty()) {
        r.error = "STRUCT: no level-01 record found";
        return r;
      }
      if (areas.size() > 1) {
        r.error = "STRUCT: name required (" + areas.size() + " level-01 records)";
        return r;
      }
      area = areas.get(0);
      selected = area.get(0);
    } else {
      CobolLayout.Field match = null;
      for (CobolLayout.Field f : whole.allFields()) {
        if (!f.filler && f.name.equalsIgnoreCase(wanted)) { match = f; break; }
      }
      int condition = whole.conditionLine(wanted);
      if (match != null && (condition < 0 || match.line < condition)) {
        if (match.level != 1) {
          r.error = "STRUCT: '" + wanted + "' is not a level-01 name (line "
              + (match.line + 1) + ")";
          return r;
        }
        selected = match;
      } else if (condition >= 0) {
        r.error = "STRUCT: '" + wanted + "' is a condition name (88)";
        return r;
      } else {
        r.error = "STRUCT: '" + wanted + "' not found";
        return r;
      }
    }
    r.start = selected.line;
    r.name = selected.name;
    r.area = area != null;
    r.stop = area == null
        ? stopLine(lines, r.start)
        : areaStop(lines, r.start, names(area));
    return r;
  }

  /**
   * One memory area: a level-01 record and every level-01 entry that
   * {@code REDEFINES} it (directly or through another redefinition of the
   * same area). A redefinition after an unrelated record starts a new area.
   */
  private static List<List<CobolLayout.Field>> areas(CobolLayout whole) {
    List<List<CobolLayout.Field>> out = new ArrayList<>();
    Map<String, List<CobolLayout.Field>> byName = new HashMap<>();
    for (CobolLayout.Field f : whole.roots) {
      if (f.level != 1) continue;
      List<CobolLayout.Field> area = null;
      if (f.redefines != null) {
        area = byName.get(f.redefines.toUpperCase(Locale.ROOT));
      }
      if (area == null) {
        area = new ArrayList<>();
        out.add(area);
      }
      area.add(f);
      if (!f.filler) byName.put(f.name.toUpperCase(Locale.ROOT), area);
    }
    return out;
  }

  /** Uppercase names of the non-FILLER records of an area. */
  private static Set<String> names(List<CobolLayout.Field> area) {
    Set<String> names = new HashSet<>();
    for (CobolLayout.Field f : area) {
      if (!f.filler) names.add(f.name.toUpperCase(Locale.ROOT));
    }
    return names;
  }

  /** First line after {@code start} that begins another record or a section. */
  private static int stopLine(List<String> lines, int start) {
    for (int i = start + 1; i < lines.size(); i++) {
      String code = CobolLayout.codeArea(lines.get(i));
      if (code.isEmpty()) continue;
      int level = CobolLayout.entryLevel(code);
      if (level == 1 || level == 77) return i;
      if (CobolLayout.isDivisionOrSection(code)) return i;
    }
    return lines.size();
  }

  /**
   * Like {@link #stopLine} but the level-01 lines that redefine one of the
   * area {@code names} (or a previous redefinition of the area) belong to the
   * same memory area and do not close the structure.
   */
  private static int areaStop(List<String> lines, int start, Set<String> names) {
    Set<String> areaNames = new HashSet<>(names);
    for (int i = start + 1; i < lines.size(); i++) {
      String code = CobolLayout.codeArea(lines.get(i));
      if (code.isEmpty()) continue;
      int level = CobolLayout.entryLevel(code);
      if (level == 1) {
        String redef = CobolLayout.entryRedefines(code);
        if (redef != null && areaNames.contains(redef.toUpperCase(Locale.ROOT))) {
          String name = CobolLayout.entryName(code);
          if (name != null && !name.equalsIgnoreCase("FILLER")) {
            areaNames.add(name.toUpperCase(Locale.ROOT));
          }
          continue;
        }
        return i;
      }
      if (level == 77) return i;
      if (CobolLayout.isDivisionOrSection(code)) return i;
    }
    return lines.size();
  }
}
