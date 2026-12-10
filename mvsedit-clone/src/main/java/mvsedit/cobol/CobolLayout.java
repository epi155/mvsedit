package mvsedit.cobol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The record layout of a COBOL copybook (pure, headless-testable).
 *
 * <p>The data description entries are read from the source, assembled into the
 * level hierarchy and given a byte position and a length. The layout is one
 * record per level-01 entry (a level-77 entry is a record of its own); every
 * record starts at byte 1.
 *
 * <p>Sizes follow the IBM mainframe rules: display pictures count one byte per
 * position ({@code S}, {@code V} and {@code P} take none, {@code SIGN
 * SEPARATE} adds one, {@code CR}/{@code DB} take two), {@code NATIONAL}/
 * {@code DISPLAY-1} and {@code G} take two bytes per position, {@code COMP}/
 * {@code COMP-4}/{@code COMP-5} take 2/4/8 bytes for 1-4/5-9/10-18 digits,
 * {@code COMP-3} {@code (digits + 2) / 2}, {@code COMP-1}/{@code COMP-2} 4/8,
 * the {@code BINARY-*} family 1/2/4/8, and {@code POINTER}/{@code INDEX} 4.
 * {@code OCCURS} multiplies (nested occurrences multiply too, and {@code
 * DEPENDING ON} uses the maximum), {@code REDEFINES} restarts at the same byte
 * and does not advance the cursor, a group is as long as the furthest byte it
 * covers. {@code SYNC} is reported but never aligns anything.
 *
 * <p>{@link Field#type()} reports the File Manager style codes ({@code AN},
 * {@code ZD}, {@code BI}, {@code PD}, {@code FP}, {@code DB}, {@code NA},
 * {@code GR}, {@code PT}, {@code IX}, {@code ??}).
 *
 * <p>The source is read in the COBOL fixed format: columns 1-6 are the
 * sequence/comment area and are always ignored, column 7 is the indicator
 * (blank = code, {@code D}/{@code d} = debug code, {@code *} or {@code /} =
 * comment line, {@code -} = continuation of the previous statement, any other
 * character = a compilation error and the line is ignored), the code is in
 * columns 8-72 and columns 73+ (the identification area) are ignored. Blank
 * lines, comment lines and
 * {@code EXEC SQL ... END-EXEC} blocks are skipped. A {@code COPY} statement
 * is not expanded and is reported by {@link #copyLine}, so the caller can
 * refuse the command instead of showing a layout whose offsets are wrong.
 * Level 66 and 88 entries are not storage and are left out (the 88 names are
 * kept for a specific error message).
 */
public final class CobolLayout {

  /** One data description entry. */
  public static final class Field {
    public final int level;
    public final String name;
    public final boolean filler;
    /**
     * Picture string as written (without the PIC keyword), normalized to the
     * parenthesized notation where possible ({@code 9999999999999V99} becomes
     * {@code 9(13)V9(2)}), or null. The repeat counts never keep non-significant
     * leading zeros; an edited picture keeps its symbols and separators.
     */
    public final String picture;
    /** Usage token in uppercase (COMP, COMP-3, NATIONAL, ...), "" for none. */
    public final String usage;
    /** REDEFINES target in uppercase, or null. */
    public final String redefines;
    /** DEPENDING ON object as written, or null. */
    public final String dependingOn;
    public final int occurrences;
    /** A SIGN clause is present. */
    public final boolean signClause;
    /** The sign is LEADING (the default when the clause omits it: TRAILING). */
    public final boolean signLeading;
    /** SIGN SEPARATE: the sign occupies a byte of its own. */
    public final boolean signSeparate;
    public final boolean sync;
    /** Unsupported picture/usage: the length is a best effort. */
    public boolean unsupported;
    /** 0-based line of the declaration. */
    public final int line;
    public final List<Field> children = new ArrayList<>();
    public Field parent;

    /** 1-based first byte. */
    public int start;
    /** Bytes of one occurrence. */
    public int length;
    /** Bytes of all the occurrences of this field. */
    public int totalLength;
    /** 1-based last byte of the last occurrence. */
    public int end;

    Field(int level, String name, boolean filler, String picture, String usage,
        String redefines, String dependingOn, int occurrences, boolean signClause,
        boolean signLeading, boolean signSeparate, boolean sync, int line) {
      this.level = level;
      this.name = name;
      this.filler = filler;
      this.picture = picture;
      this.usage = usage == null ? "" : usage;
      this.redefines = redefines;
      this.dependingOn = dependingOn;
      this.occurrences = Math.max(1, occurrences);
      this.signClause = signClause;
      this.signLeading = signLeading;
      this.signSeparate = signSeparate;
      this.sync = sync;
      this.line = line;
    }

    /** True when the item has children (a group). */
    public boolean isGroup() { return !children.isEmpty(); }

    /**
     * File Manager style type code shown by the layout window.
     *
     * <p>{@code AN} alphanumeric, {@code ZD} zoned decimal, {@code BI} binary,
     * {@code PD} packed decimal, {@code FP} floating point, {@code DB} DBCS,
     * {@code NA} national, {@code GR} group, {@code PT} pointer, {@code IX}
     * index and {@code ??} for an unsupported or unknown item.
     */
    public String type() {
      if (isGroup()) return "GR";
      if (unsupported) return "??";
      if (usage.equals("POINTER")) return "PT";
      if (usage.equals("INDEX")) return "IX";
      if (usage.equals("COMP-1") || usage.equals("COMP-2")) return "FP";
      if (usage.equals("COMP-3") || usage.equals("PACKED-DECIMAL")) return "PD";
      if (usage.equals("COMP") || usage.equals("COMP-4") || usage.equals("COMP-5")
          || usage.startsWith("BINARY")) return "BI";
      if (usage.equals("NATIONAL")) return "NA";
      if (usage.equals("DISPLAY-1")) return "DB";
      if (picture == null) return "??";
      String p = picture.toUpperCase(Locale.ROOT);
      // The repeat count inside parentheses is made of digits but is not a
      // picture symbol: X(39) is alphanumeric, not zoned decimal. Only the
      // symbols outside the counts decide the type.
      if (pictureSymbol(p, "N")) return "NA";
      if (pictureSymbol(p, "G")) return "DB";
      if (pictureSymbol(p, "9SVPZ")) return "ZD";
      if (pictureSymbol(p, "AX")) return "AN";
      return "??";
    }

    /** True when one of {@code symbols} appears in the picture outside a (count). */
    private static boolean pictureSymbol(String picture, String symbols) {
      for (int i = 0; i < picture.length(); i++) {
        char c = picture.charAt(i);
        if (c == '(') {
          int close = picture.indexOf(')', i + 1);
          if (close < 0) break; // malformed count: stop like the size parser
          i = close;
          continue;
        }
        if (symbols.indexOf(c) >= 0) return true;
      }
      return false;
    }

    /** PICTURE/USAGE/OCCURS/REDEFINES column. */
    public String clausesText() {
      StringBuilder sb = new StringBuilder();
      if (picture != null) sb.append(picture);
      if (!usage.isEmpty()) {
        if (sb.length() > 0) sb.append(' ');
        sb.append(usage);
      }
      if (signClause) {
        if (sb.length() > 0) sb.append(' ');
        sb.append("SIGN ").append(signLeading ? "LEADING" : "TRAILING");
        if (signSeparate) sb.append(" SEPARATE");
      }
      if (redefines != null) {
        if (sb.length() > 0) sb.append(' ');
        sb.append("REDEFINES ").append(redefines);
      }
      if (occurrences > 1) {
        if (sb.length() > 0) sb.append(' ');
        sb.append("OCCURS ").append(occurrences);
      }
      if (dependingOn != null) {
        if (sb.length() > 0) sb.append(' ');
        sb.append("DEPENDING ON ").append(dependingOn);
      }
      return sb.toString();
    }
  }

  private static final class Condition {
    final String name;
    final int line;
    Condition(String name, int line) { this.name = name; this.line = line; }
  }

  /** The level-01 (and level-77) records, in source order. */
  public final List<Field> roots = new ArrayList<>();
  /** True when a SYNC/SYNCHRONIZED clause was seen (never honoured). */
  public boolean syncIgnored;
  /** 0-based line of the first COPY in the data division, -1 when none. */
  public int copyLine = -1;

  private final List<Field> all = new ArrayList<>();
  private final List<Field> stack = new ArrayList<>();
  private final List<Condition> conditions = new ArrayList<>();

  private CobolLayout() {}

  /** Parses the data division of a copybook (or of a whole program). */
  public static CobolLayout parse(List<String> lines) {
    CobolLayout l = new CobolLayout();
    if (lines == null || lines.isEmpty()) return l;
    int[] range = dataRange(lines);
    l.scan(lines, range[0], range[1]);
    l.computeLayout();
    return l;
  }

  /**
   * Parses the fixed-format COBOL of the half-open line range
   * {@code [from, to)}: no DATA DIVISION detection, so the caller decides
   * exactly which declaration belongs to the record.
   */
  public static CobolLayout parseRange(List<String> lines, int from, int to) {
    CobolLayout l = new CobolLayout();
    if (lines == null || lines.isEmpty()) return l;
    int a = Math.max(0, from);
    int b = Math.min(lines.size(), to);
    if (b <= a) return l;
    l.scan(lines, a, b);
    l.computeLayout();
    return l;
  }

  /** All the fields in source (pre-order) order. */
  public List<Field> allFields() { return all; }

  /** The level-01 (or level-77) record a field belongs to. */
  public Field recordOf(Field f) {
    Field r = f;
    while (r != null && r.parent != null) r = r.parent;
    return r;
  }

  /** Every field of the subtree, root included. */
  public int fieldCount(Field root) {
    if (root == null) return 0;
    int n = 1;
    for (Field c : root.children) n += fieldCount(c);
    return n;
  }

  /** 0-based line of the first 88 condition with this name, or -1. */
  public int conditionLine(String name) {
    String n = name == null ? "" : name.trim();
    if (n.isEmpty()) return -1;
    for (Condition c : conditions) {
      if (c.name.equalsIgnoreCase(n)) return c.line;
    }
    return -1;
  }

  // ------------------------------------------------------------- scanning

  /** [start, end) lines of the DATA DIVISION (whole file for a copybook). */
  private static int[] dataRange(List<String> lines) {
    int start = 0, end = lines.size();
    boolean found = false;
    for (int i = 0; i < lines.size(); i++) {
      String t = codeArea(lines.get(i)).toUpperCase(Locale.ROOT);
      if (t.isEmpty()) continue;
      if (!found && t.contains("DATA DIVISION")) {
        start = i + 1;
        found = true;
        continue;
      }
      if (t.contains("PROCEDURE DIVISION")) {
        end = i;
        break;
      }
    }
    return new int[] { start, end };
  }

  /**
   * The useful code of a fixed-format line: columns 8-72, with the inline
   * {@code *>} comment removed. Columns 1-6 (sequence/comment area), the
   * column-7 indicator and columns 73+ (identification area) never reach the
   * parser, so a comment there cannot disturb the layout.
   */
  static String codeArea(String line) {
    return CobolFormat.codeAreaFixed(line);
  }

  /** True for a fixed-format comment line (col 7 {@code *}/{@code /}). */
  static boolean isCommentLine(String line) {
    return line == null || CobolFormat.fixedKind(line) == CobolFormat.Kind.COMMENT;
  }

  /** True for a fixed-format continuation line (col 7 = '-'). */
  static boolean isContinuation(String line) {
    return line != null && CobolFormat.fixedKind(line) == CobolFormat.Kind.CONTINUATION;
  }

  private void scan(List<String> lines, int from, int to) {
    StringBuilder cur = new StringBuilder();
    int curLine = -1;
    boolean inExec = false;
    for (int i = from; i < to; i++) {
      String line = lines.get(i);
      if (isCommentLine(line)) continue;
      String seg = codeArea(line);
      if (seg.isEmpty()) continue;
      String up = seg.toUpperCase(Locale.ROOT);
      if (inExec) {
        if (up.contains("END-EXEC")) inExec = false;
        continue;
      }
      if (up.equals("EXEC") || up.startsWith("EXEC ")) {
        if (!up.contains("END-EXEC")) inExec = true;
        continue;
      }
      boolean continuation = isContinuation(line);
      if (!continuation && cur.length() > 0 && startsWithLevel(seg)) {
        flush(cur.toString(), curLine);
        cur.setLength(0);
      }
      if (cur.length() == 0) {
        curLine = i;
        cur.append(seg);
      } else if (continuation) {
        cur.append(seg);
      } else {
        cur.append(' ').append(seg);
      }
      int p;
      while ((p = terminator(cur)) >= 0) {
        String stmt = cur.substring(0, p + 1).trim();
        cur.delete(0, p + 1);
        if (!stmt.isEmpty()) flush(stmt, curLine);
        curLine = i;
      }
    }
    if (cur.toString().trim().length() > 0) flush(cur.toString(), curLine);
  }

  /** True when the text starts with a data level number. */
  private static boolean startsWithLevel(String s) {
    int i = 0;
    while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
    int digits = 0;
    while (i < s.length() && Character.isDigit(s.charAt(i)) && digits < 2) { i++; digits++; }
    return digits > 0 && i < s.length() && Character.isWhitespace(s.charAt(i));
  }

  /** Index of the period that ends the statement, or -1. */
  private static int terminator(CharSequence s) {
    char q = 0;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (q != 0) {
        if (c == q) {
          if (i + 1 < s.length() && s.charAt(i + 1) == q) { i++; continue; }
          q = 0;
        }
        continue;
      }
      if (c == '\'' || c == '"') { q = c; continue; }
      if (c == '.' && (i + 1 >= s.length() || Character.isWhitespace(s.charAt(i + 1)))) return i;
    }
    return -1;
  }

  private static final Pattern LEVEL_ENTRY =
      Pattern.compile("^(\\d{1,2})\\s+([A-Za-z0-9_-]+)");
  private static final Pattern PIC =
      Pattern.compile("(?i)(?<![A-Za-z0-9_-])PIC(?:TURE)?\\s+(?:IS\\s+)?");
  private static final Pattern OCCURS =
      Pattern.compile("(?i)\\bOCCURS\\s+(\\d+)(?:\\s+TO\\s+(\\d+))?");
  private static final Pattern REDEFINES =
      Pattern.compile("(?i)\\bREDEFINES\\s+([A-Za-z0-9_-]+)");
  private static final Pattern DEPENDING =
      Pattern.compile("(?i)\\bDEPENDING\\s+ON\\s+([A-Za-z0-9_-]+)");
  private static final Pattern DIVISION_OR_SECTION =
      Pattern.compile("^(?:[A-Z0-9_-]+\\s+)?(?:SECTION|DIVISION)\\b");

  /** Level number of a fixed-format entry line, or -1 when it is not one. */
  static int entryLevel(String code) {
    if (code == null || code.isEmpty()) return -1;
    Matcher m = LEVEL_ENTRY.matcher(code);
    if (!m.find()) return -1;
    try {
      return Integer.parseInt(m.group(1));
    } catch (NumberFormatException e) {
      return -1;
    }
  }

  /** Name of the data entry of a code line, or null when it is not one. */
  static String entryName(String code) {
    if (code == null || code.isEmpty()) return null;
    Matcher m = LEVEL_ENTRY.matcher(code);
    return m.find() ? m.group(2) : null;
  }

  /** REDEFINES target of the data entry of a code line (uppercase), or null. */
  static String entryRedefines(String code) {
    if (code == null || code.isEmpty()) return null;
    Matcher m = REDEFINES.matcher(code);
    return m.find() ? m.group(1).toUpperCase(Locale.ROOT) : null;
  }

  /** True for a COBOL {@code DIVISION} or {@code SECTION} header line. */
  static boolean isDivisionOrSection(String code) {
    if (code == null || code.isEmpty() || entryLevel(code) >= 0) return false;
    return DIVISION_OR_SECTION.matcher(code.trim().toUpperCase(Locale.ROOT)).find();
  }

  /** Turns one logical statement into a field (or records a COPY/88). */
  private void flush(String raw, int line) {
    String stmt = raw.trim();
    if (stmt.isEmpty()) return;
    String up = stmt.toUpperCase(Locale.ROOT);
    if (up.equals("COPY") || up.startsWith("COPY ")) {
      if (copyLine < 0) copyLine = Math.max(0, line);
      return;
    }
    Matcher m = LEVEL_ENTRY.matcher(stmt);
    if (!m.find()) return;
    int level;
    try {
      level = Integer.parseInt(m.group(1));
    } catch (NumberFormatException e) {
      return;
    }
    String name = m.group(2);
    if (name.endsWith(".")) name = name.substring(0, name.length() - 1);
    String rest = stmt.substring(m.end()).trim();
    if (level == 88) {
      conditions.add(new Condition(name, Math.max(0, line)));
      return;
    }
    if (level == 66) return;
    if (!(level == 77 || (level >= 1 && level <= 49))) return;

    boolean filler = name.equalsIgnoreCase("FILLER");
    String clauses = rest;
    while (clauses.endsWith(".")) clauses = clauses.substring(0, clauses.length() - 1).trim();

    String picture = null;
    Matcher pm = PIC.matcher(clauses);
    if (pm.find()) {
      picture = normalizePicture(readPicture(clauses, pm.end()));
    }
    String usage = usageOf(clauses);
    String redef = null;
    Matcher rm = REDEFINES.matcher(clauses);
    if (rm.find()) redef = rm.group(1).toUpperCase(Locale.ROOT);
    String depending = null;
    Matcher dm = DEPENDING.matcher(clauses);
    if (dm.find()) depending = dm.group(1);
    int occurs = 1;
    Matcher om = OCCURS.matcher(clauses);
    if (om.find()) {
      try {
        occurs = Integer.parseInt(om.group(2) != null ? om.group(2) : om.group(1));
      } catch (NumberFormatException ignored) {
        occurs = 1;
      }
    }
    String u = clauses.toUpperCase(Locale.ROOT).replaceAll("[.,;]", " ").replaceAll("\\s+", " ").trim();
    boolean signClause = word(u, "SIGN");
    boolean signLeading = signClause && word(u, "LEADING");
    boolean signSeparate = signClause && word(u, "SEPARATE");
    boolean sync = word(u, "SYNC") || word(u, "SYNCHRONIZED");
    if (sync) syncIgnored = true;

    Field f = new Field(level, name, filler, picture, usage, redef, depending,
        occurs, signClause, signLeading, signSeparate, sync, Math.max(0, line));
    attach(f);
    all.add(f);
  }

  /** Word test on a space-normalized uppercase clause string. */
  private static boolean word(String u, String w) {
    if (u == null || u.isEmpty()) return false;
    return (" " + u + " ").contains(" " + w + " ");
  }

  private static String usageOf(String clauses) {
    String u = clauses == null ? ""
        : clauses.toUpperCase(Locale.ROOT).replaceAll("[.,;]", " ").replaceAll("\\s+", " ").trim();
    if (word(u, "COMP-1") || word(u, "COMPUTATIONAL-1")) return "COMP-1";
    if (word(u, "COMP-2") || word(u, "COMPUTATIONAL-2")) return "COMP-2";
    if (word(u, "COMP-3") || word(u, "COMPUTATIONAL-3")
        || word(u, "PACKED-DECIMAL")) return "COMP-3";
    if (word(u, "COMP-6")) return "COMP-6";
    if (word(u, "BINARY-CHAR")) return "BINARY-CHAR";
    if (word(u, "BINARY-SHORT")) return "BINARY-SHORT";
    if (word(u, "BINARY-LONG")) return "BINARY-LONG";
    if (word(u, "BINARY-DOUBLE")) return "BINARY-DOUBLE";
    if (word(u, "COMP-5") || word(u, "COMPUTATIONAL-5")) return "COMP-5";
    if (word(u, "COMP-4") || word(u, "COMPUTATIONAL-4")) return "COMP-4";
    if (word(u, "COMP") || word(u, "COMPUTATIONAL") || word(u, "BINARY")) return "COMP";
    if (word(u, "NATIONAL")) return "NATIONAL";
    if (word(u, "DISPLAY-1")) return "DISPLAY-1";
    if (word(u, "PROCEDURE-POINTER") || word(u, "FUNCTION-POINTER")
        || word(u, "POINTER")) return "POINTER";
    if (word(u, "INDEX")) return "INDEX";
    if (word(u, "BIT")) return "BIT";
    if (word(u, "OBJECT") && word(u, "REFERENCE")) return "OBJECT REFERENCE";
    return "";
  }

  /** Places the field in the hierarchy by level. */
  private void attach(Field f) {
    if (f.level == 1) {
      roots.add(f);
      stack.clear();
      stack.add(f);
      return;
    }
    if (f.level == 77) {
      roots.add(f); // standalone item: no children
      stack.clear();
      return;
    }
    while (!stack.isEmpty() && stack.get(stack.size() - 1).level >= f.level) {
      stack.remove(stack.size() - 1);
    }
    if (stack.isEmpty()) {
      roots.add(f); // orphan: treat it as a record of its own
      stack.add(f);
      return;
    }
    Field parent = stack.get(stack.size() - 1);
    f.parent = parent;
    parent.children.add(f);
    stack.add(f);
  }

  // --------------------------------------------------------------- layout

  private void computeLayout() {
    for (Field root : roots) layoutField(root, 0);
  }

  private void layoutField(Field f, int offset0) {
    f.start = addSat(offset0, 1);
    if (f.isGroup()) {
      int cursor = 0;
      int max = 0;
      for (Field c : f.children) {
        int childOffset;
        if (c.redefines != null) {
          Field target = siblingBefore(f, c, c.redefines);
          childOffset = target != null ? target.start - 1 - offset0 : cursor;
          layoutField(c, addSat(offset0, childOffset));
          // a REDEFINES child does not advance the cursor
        } else {
          childOffset = cursor;
          layoutField(c, addSat(offset0, childOffset));
          cursor = addSat(childOffset, c.totalLength);
        }
        max = Math.max(max, addSat(childOffset, c.totalLength));
      }
      // the redefines children already extended max; the normal cursor is the
      // furthest byte when every redefines stays inside the redefined item
      max = Math.max(max, cursor);
      f.length = Math.max(0, max);
      f.totalLength = mulSat(f.length, f.occurrences);
      f.end = addSat(f.start, Math.max(0, f.totalLength)) - 1;
      if (f.length < 0) f.length = 0;
      return;
    }
    int len = elementaryLength(f);
    if (len < 0) {
      f.unsupported = true;
      len = f.picture == null ? 0 : displayBytes(f.picture, twoByte(f.usage),
          f.signSeparate);
    }
    f.length = Math.max(0, len);
    f.totalLength = mulSat(f.length, f.occurrences);
    f.end = addSat(f.start, Math.max(0, f.totalLength)) - 1;
  }

  /**
   * Somma saturata: un picture pathological ({@code X(2147483647)} o un
   * {@code OCCURS} enorme) non deve avvolgere l'int e riportare una dimensione
   * negativa o assurda nella tabella STRUCT.
   */
  static int addSat(int a, int b) {
    long s = (long) a + (long) b;
    return s > Integer.MAX_VALUE ? Integer.MAX_VALUE
        : s < Integer.MIN_VALUE ? Integer.MIN_VALUE : (int) s;
  }

  /** Prodotto saturato, per gli stessi motivi di {@link #addSat}. */
  static int mulSat(int a, int b) {
    long s = (long) a * (long) b;
    return s > Integer.MAX_VALUE ? Integer.MAX_VALUE
        : s < Integer.MIN_VALUE ? Integer.MIN_VALUE : (int) s;
  }

  private static Field siblingBefore(Field group, Field child, String name) {
    for (Field c : group.children) {
      if (c == child) break;
      if (!c.filler && c.name.equalsIgnoreCase(name)) return c;
    }
    return null;
  }

  /** Length of one occurrence of an elementary item (-1 = unsupported). */
  private int elementaryLength(Field f) {
    String u = f.usage;
    if (u.equals("COMP-1")) return 4;
    if (u.equals("COMP-2")) return 8;
    if (u.equals("POINTER") || u.equals("INDEX")) return 4;
    if (u.equals("BINARY-CHAR")) return 1;
    if (u.equals("BINARY-SHORT")) return 2;
    if (u.equals("BINARY-LONG")) return 4;
    if (u.equals("BINARY-DOUBLE")) return 8;
    int digits = digits(f.picture);
    if (u.equals("COMP-3")) return digits <= 0 ? 1 : (digits + 2) / 2;
    if (u.equals("COMP") || u.equals("COMP-4") || u.equals("COMP-5")) {
      if (digits <= 0) return -1;
      if (digits <= 4) return 2;
      if (digits <= 9) return 4;
      if (digits <= 18) return 8;
      return -1;
    }
    if (u.equals("COMP-6")) return -1;
    if (u.equals("BIT") || u.equals("OBJECT REFERENCE")) return -1;
    if (f.picture == null) return u.isEmpty() ? 0 : -1;
    return displayBytes(f.picture, twoByte(u), f.signSeparate);
  }

  /** NATIONAL and DISPLAY-1 store two bytes per picture position. */
  private static boolean twoByte(String usage) {
    return usage.equals("NATIONAL") || usage.equals("DISPLAY-1");
  }

  // ------------------------------------------------------- picture notation

  /** Symbols that may carry a repeat count in a compressible picture. */
  private static final String REPEATABLE = "9XANGP";
  /** Symbols allowed in a picture that can be compressed. */
  private static final String COMPRESSIBLE = "S9XANGVP";
  /** Simboli ammessi in una PICTURE (le cifre dei conteggi sono accettate a parte). */
  private static final String PICTURE_SYMBOLS = "9AXNGZSVP*B0/,.+-$1ECRD";

  /**
   * Legge la picture che segue la keyword {@code PIC}/{@code PICTURE} (e
   * l'eventuale {@code IS}), a partire da {@code from}.
   *
   * <p>Gli spazi dentro la picture sono ignorati: {@code 9(   5)},
   * {@code 9(5)} e {@code 9 (  5  )} sono la stessa picture. Gli spazi
   * separano invece la picture dalla clausola successiva ({@code VALUE},
   * {@code COMP-3}, {@code OCCURS}, ...), che non va mai inghiottita: si
   * continua solo con un token fatto di soli simboli di picture e conteggi
   * bilanciati.
   */
  static String readPicture(String clauses, int from) {
    if (clauses == null || from < 0 || from >= clauses.length()) return null;
    StringBuilder out = new StringBuilder();
    int depth = 0;
    int i = from;
    while (i < clauses.length()) {
      char c = clauses.charAt(i);
      if (Character.isWhitespace(c)) {
        int next = i + 1;
        while (next < clauses.length() && Character.isWhitespace(clauses.charAt(next))) next++;
        if (next >= clauses.length()) break;
        if (depth > 0 || clauses.charAt(next) == '(') {
          i = next; // spazio dentro le parentesi o prima di un conteggio
          continue;
        }
        int end = next;
        while (end < clauses.length() && !Character.isWhitespace(clauses.charAt(end))) end++;
        if (!isPictureToken(clauses.substring(next, end))) break;
        i = next; // spazio fra due simboli della stessa picture: ignorato
        continue;
      }
      if (c == '(') {
        depth++;
        out.append(c);
        i++;
        continue;
      }
      if (c == ')') {
        if (depth == 0) break;
        depth--;
        out.append(c);
        i++;
        continue;
      }
      if (!isPictureChar(c)) break;
      out.append(c);
      i++;
    }
    return out.length() == 0 ? null : out.toString();
  }

  /** True quando {@code c} e' un simbolo di picture (o una cifra di conteggio). */
  private static boolean isPictureChar(char c) {
    return Character.isDigit(c)
        || PICTURE_SYMBOLS.indexOf(Character.toUpperCase(c)) >= 0;
  }

  /** True quando un token puo' continuare la picture invece di essere una clause. */
  private static boolean isPictureToken(String token) {
    if (token.isEmpty()) return false;
    int depth = 0;
    for (int i = 0; i < token.length(); i++) {
      char c = token.charAt(i);
      if (c == '(') {
        depth++;
      } else if (c == ')') {
        if (depth == 0) return false;
        depth--;
      } else if (!isPictureChar(c)) {
        return false;
      }
    }
    return depth == 0;
  }

  /**
   * Canonical form of a picture, as shown by the layout window.
   *
   * <p>The repeat counts always lose their non-significant leading zeros
   * ({@code 9(00013)} becomes {@code 9(13)}). A picture made only of
   * {@code S 9 X A N G V P} and counts is also compressed to the parenthesized
   * notation ({@code 9999999999999V99} becomes {@code 9(13)V9(2)}). An edited
   * picture ({@code Z * B 0 / , . + - $ CR DB ...}) keeps its symbols and
   * separators exactly as written; only the counts are normalized. Spaces
   * inside the picture are ignored.
   */
  static String normalizePicture(String picture) {
    if (picture == null || picture.isEmpty()) return picture;
    String counted = stripCountZeros(withoutSpaces(picture));
    if (counted.isEmpty()) return counted;
    return isCompressible(counted) ? compressRuns(counted) : counted;
  }

  /** Rimuove gli spazi interni: in una PICTURE sono separatori ignorati. */
  private static String withoutSpaces(String s) {
    StringBuilder out = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (!Character.isWhitespace(c)) out.append(c);
    }
    return out.toString();
  }

  /** Removes the non-significant leading zeros of every {@code (count)}. */
  private static String stripCountZeros(String picture) {
    if (picture.indexOf('(') < 0) return picture;
    StringBuilder out = new StringBuilder(picture.length());
    int i = 0;
    while (i < picture.length()) {
      char c = picture.charAt(i);
      if (c != '(') { out.append(c); i++; continue; }
      int close = picture.indexOf(')', i + 1);
      if (close < 0) { out.append(picture, i, picture.length()); break; }
      String count = picture.substring(i + 1, close).trim();
      if (isDigits(count)) out.append('(').append(trimZeros(count)).append(')');
      else out.append(picture, i, close + 1); // not a repeat count: keep it
      i = close + 1;
    }
    return out.toString();
  }

  /** True when every symbol is plain, so the runs can be compressed. */
  private static boolean isCompressible(String picture) {
    int i = 0;
    while (i < picture.length()) {
      char c = Character.toUpperCase(picture.charAt(i));
      if (Character.isWhitespace(c)) { i++; continue; }
      if (c == '(') {
        int close = picture.indexOf(')', i + 1);
        if (close < 0) return false;
        if (!isDigits(picture.substring(i + 1, close).trim())) return false;
        i = close + 1;
        continue;
      }
      if (COMPRESSIBLE.indexOf(c) < 0) return false;
      i++;
    }
    return true;
  }

  /** Turns a run of the same symbol into {@code sym(n)}, keeping single symbols. */
  private static String compressRuns(String picture) {
    StringBuilder out = new StringBuilder(picture.length());
    int i = 0;
    while (i < picture.length()) {
      char c = picture.charAt(i);
      if (c == '(') {
        int close = picture.indexOf(')', i + 1);
        if (close < 0) { out.append(picture, i, picture.length()); break; }
        out.append(picture, i, close + 1);
        i = close + 1;
        continue;
      }
      if (!Character.isWhitespace(c) && REPEATABLE.indexOf(Character.toUpperCase(c)) >= 0) {
        int j = i + 1;
        while (j < picture.length() && picture.charAt(j) == c) j++;
        int n = j - i;
        // A count attached to the last symbol of the run belongs to the same
        // group: 999(3) is 9(5), not 9(3)(3).
        if (j < picture.length() && picture.charAt(j) == '(') {
          int close = picture.indexOf(')', j + 1);
          int k = close > j ? parseInt(picture.substring(j + 1, close).trim(), -1) : -1;
          long merged = (long) n - 1 + k;
          if (k >= 0 && merged >= 0 && merged <= Integer.MAX_VALUE) {
            n = (int) merged;
            j = close + 1;
          }
        }
        out.append(c);
        if (n != 1) out.append('(').append(n).append(')');
        i = j;
        continue;
      }
      out.append(c);
      i++;
    }
    return out.toString();
  }

  private static boolean isDigits(String s) {
    if (s.isEmpty()) return false;
    for (int i = 0; i < s.length(); i++) if (!Character.isDigit(s.charAt(i))) return false;
    return true;
  }

  private static String trimZeros(String digits) {
    int k = 0;
    while (k < digits.length() - 1 && digits.charAt(k) == '0') k++;
    return digits.substring(k);
  }

  /** Bytes of a display picture (national/DBCS ones take two per position). */
  static int displayBytes(String picture, boolean twoByte, boolean signSeparate) {
    PicSize p = picSize(picture);
    int b = twoByte ? mulSat(p.positions, 2)
        : addSat(addSat(p.positions, p.nCount), p.gCount);
    if (signSeparate && !twoByte) b = addSat(b, 1);
    return b;
  }

  /** Digit positions (the {@code 9} symbols, repetitions expanded). */
  static int digits(String picture) {
    if (picture == null) return 0;
    String p = picture.toUpperCase(Locale.ROOT);
    int total = 0, last = 0;
    for (int i = 0; i < p.length(); i++) {
      char c = p.charAt(i);
      if (Character.isWhitespace(c)) continue;
      if (c == '(') {
        int close = p.indexOf(')', i + 1);
        if (close < 0) break;
        int n = parseInt(p.substring(i + 1, close), 1);
        total = addSat(total, mulSat(n - 1, last));
        i = close;
        continue;
      }
      int w = c == '9' ? 1 : 0;
      total = addSat(total, w);
      last = w;
    }
    return total;
  }

  /** Positions and national/DBCS characters of a picture. */
  static final class PicSize {
    int positions;
    int nCount;
    int gCount;
  }

  static PicSize picSize(String picture) {
    PicSize out = new PicSize();
    if (picture == null) return out;
    String p = picture.toUpperCase(Locale.ROOT);
    int last = 0, lastN = 0, lastG = 0;
    for (int i = 0; i < p.length(); i++) {
      char c = p.charAt(i);
      if (Character.isWhitespace(c)) continue;
      if (c == '(') {
        int close = p.indexOf(')', i + 1);
        if (close < 0) break;
        int n = parseInt(p.substring(i + 1, close), 1);
        out.positions = addSat(out.positions, mulSat(n - 1, last));
        out.nCount = addSat(out.nCount, mulSat(n - 1, lastN));
        out.gCount = addSat(out.gCount, mulSat(n - 1, lastG));
        i = close;
        continue;
      }
      int w, nc = 0, gc = 0;
      if (c == 'N') { w = 1; nc = 1; }
      else if (c == 'G') { w = 1; gc = 1; }
      else if (c == 'S' || c == 'V' || c == 'P') { w = 0; }
      else if (c == 'C' && i + 1 < p.length() && p.charAt(i + 1) == 'R') { w = 2; i++; }
      else if (c == 'D' && i + 1 < p.length() && p.charAt(i + 1) == 'B') { w = 2; i++; }
      else { w = 1; } // X, A, 9, edited symbols, B, 0, E, ...
      out.positions = addSat(out.positions, w);
      out.nCount = addSat(out.nCount, nc);
      out.gCount = addSat(out.gCount, gc);
      last = w;
      lastN = nc;
      lastG = gc;
    }
    return out;
  }

  private static int parseInt(String s, int fallback) {
    try {
      return Integer.parseInt(s.trim());
    } catch (NumberFormatException e) {
      return fallback;
    }
  }

  /** Kept for the tests: the clause words of a field, uppercase and spaced. */
  static List<String> words(String clauses) {
    if (clauses == null || clauses.isEmpty()) return List.of();
    String u = clauses.toUpperCase(Locale.ROOT).replaceAll("[.,;]", " ")
        .replaceAll("\\s+", " ").trim();
    return new ArrayList<>(Arrays.asList(u.split(" ")));
  }
}
