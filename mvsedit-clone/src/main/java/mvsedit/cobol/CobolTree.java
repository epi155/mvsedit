package mvsedit.cobol;

import java.util.*;

/**
 * The PERFORM call tree of a COBOL program (pure, headless-testable).
 *
 * <p>The source is split into the labels of the PROCEDURE DIVISION (the
 * names written in Area A). The code of a <b>paragraph</b> ends at the first
 * EXIT statement (or at the next label, whichever comes first) and every
 * PERFORM of a label inside that code becomes a child of the paragraph, in
 * source order.
 *
 * <p>A <b>section</b> ({@code NAME SECTION}) is another kind of label: its
 * code goes on until the next section (or the end of the file), because the
 * EXIT statements belong to the paragraphs inside it. Every PERFORM of the
 * whole section becomes a child of the section.
 *
 * <p>Two markers keep the tree readable:
 * <ul>
 *   <li>a PERFORM of a label that is not in the file (it lives in a COPY of
 *       the PROCEDURE DIVISION) becomes a leaf shown as {@code (LABEL)};</li>
 *   <li>a PERFORM that goes back to an ancestor becomes a leaf shown as
 *       {@code LABEL*}: the traversal stops there, so a loop never spins.</li>
 * </ul>
 *
 * <p>Only real statements are read: comments (fixed format col 7 = '*' or '/'),
 * debugging lines (col 7 = 'D' or 'd', still code), invalid indicator lines
 * (a compilation error: the line is ignored), continuation lines (col 7 = '-':
 * not a statement of their own) and quoted literals are skipped, and an inline
 * PERFORM (PERFORM VARYING / UNTIL / n TIMES) is not a call.
 */
public final class CobolTree {
  /** Safety net: a pathological program must not hang the editor. */
  public static final int MAX_NODES = 20000;

  /**
   * Massima profondita' espansa del albero. Una catena di PERFORM lunga
   * migliaia di livelli e' patologica; fermarsi qui evita output enorme e
   * tiene il rendering (iterativo) breve. Il nodo al limite viene mostrato,
   * i suoi figli no.
   */
  public static final int MAX_DEPTH = 1000;

  private CobolTree() {}

  // ---------------------------------------------------------------- model

  /** The kind of a call found in the code of a label. */
  public enum CallKind {
    /** PERFORM of a label of the same program. */
    PERFORM,
    /** CALL of an external program (the name is a literal or a variable). */
    CALL,
    /** CICS LINK of an external program (the name is in PROGRAM(...)). */
    LINK
  }

  /** A call found in the code of a label. */
  public static final class Call {
    /** The label performed, or the program called. */
    public final String target;
    /** What kind of call it is. */
    public final CallKind kind;
    Call(String target, CallKind kind) {
      this.target = target == null ? "" : target;
      this.kind = kind;
    }
  }

  /** One node of the call tree. */
  public static final class Node {
    public final String label;    // the label as it appears in the source
    public final boolean missing; // PERFORM of a label not present in the file
    public final boolean loop;    // PERFORM back to an ancestor: traversal stopped
    public final boolean section; // the label is a SECTION, not a paragraph
    public final CallKind call;  // CALL/LINK of an external program, or null
    /** 0-based line of the label in the source, -1 when it is not in this file. */
    public final int line;
    public final List<Node> children = new ArrayList<>();

    public Node(String label, boolean missing, boolean loop) {
      this(label, missing, loop, false, null, -1);
    }

    public Node(String label, boolean missing, boolean loop, boolean section) {
      this(label, missing, loop, section, null, -1);
    }

    public Node(String label, boolean missing, boolean loop, boolean section, CallKind call) {
      this(label, missing, loop, section, call, -1);
    }

    public Node(String label, boolean missing, boolean loop, boolean section, CallKind call, int line) {
      this.label = label == null ? "" : label;
      this.missing = missing;
      this.loop = loop;
      this.section = section;
      this.call = call;
      this.line = line;
    }

    /** Text of the node: {@code (MISSING)}, {@code LABEL*}, {@code >> LABEL (call)},
     *  {@code >> LABEL (link)}, {@code LABEL (section)} or plain {@code LABEL}. */
    public String display() {
      if (missing) return "(" + label + ")";
      if (call != null) {
        String what = call == CallKind.CALL ? "call" : "link";
        return ">> " + label + " (" + what + ")";
      }
      String s = loop ? label + "*" : label;
      return section ? s + " (section)" : s;
    }
  }

  /** A label of the PROCEDURE DIVISION: a paragraph or a section. */
  public static final class Para {
    public final String label; // as written in the source
    public final int line;     // 0-based line of the definition
    public final boolean section; // true for a SECTION (its code ends at the next section)
    /** The PERFORM targets, in order. */
    public final List<String> performs = new ArrayList<>();
    /** Every call of the code, in source order (PERFORM, CALL and LINK). */
    public final List<Call> calls = new ArrayList<>();
    Para(String label, int line, boolean section) {
      this.label = label; this.line = line; this.section = section;
    }
  }

  /** The parsed program. */
  public static final class Program {
    /** UPPERCASE label -> paragraph, in source order. */
    public final Map<String, Para> paras = new LinkedHashMap<>();
    /** Labels in source order (as written). */
    public final List<String> order = new ArrayList<>();
    /** PROGRAM-ID value ("" when the program has none). */
    public String programId = "";
    /** First paragraph of the PROCEDURE DIVISION ("" when there is none). */
    public String firstLabel = "";
    /** True when a PROCEDURE DIVISION was found. */
    public boolean hasDivision = false;

    /** True when the label is a paragraph of this program. */
    public boolean has(String label) {
      return label != null && paras.containsKey(key(label));
    }
  }

  /** UPPERCASE lookup key of a label. */
  public static String key(String label) {
    return label == null ? "" : label.trim().toUpperCase(Locale.ROOT);
  }

  // ---------------------------------------------------------------- parse

  /**
   * Parse the source of a COBOL program.
   *
   * @param lines the source lines, one per buffer row
   */
  public static Program parse(List<String> lines) {
    Program p = new Program();
    if (lines == null) return p;
    p.programId = programId(lines);
    int div = procedureDivision(lines);
    p.hasDivision = div >= 0;
    if (div < 0) return p;
    // labels of the PROCEDURE DIVISION (paragraphs and sections)
    List<int[]> defs = new ArrayList<>(); // {line}
    List<String> names = new ArrayList<>();
    List<Boolean> sections = new ArrayList<>();
    for (int i = div + 1; i < lines.size(); i++) {
      Def d = definition(lines.get(i));
      if (d != null) { defs.add(new int[] { i }); names.add(d.name); sections.add(d.section); }
    }
    for (int k = 0; k < names.size(); k++) {
      String name = names.get(k);
      int start = defs.get(k)[0];
      boolean isSection = sections.get(k);
      // a section goes on until the next section (or the end of the file): the
      // EXIT of the paragraphs inside it does not end it. A paragraph ends at
      // its EXIT, at the next label or at the STOP RUN.
      int end = isSection
          ? sectionEnd(lines, start, nextSectionLine(lines, defs, sections, k))
          : codeEnd(lines, start, k + 1 < defs.size() ? defs.get(k + 1)[0] : lines.size());
      Para para = new Para(name, start, isSection);
      for (int i = start; i <= end && i < lines.size(); i++) {
        scanCalls(lines, i, end, para.calls);
      }
      for (Call c : para.calls) if (c.kind == CallKind.PERFORM) para.performs.add(c.target);
      String kk = key(name);
      if (!p.paras.containsKey(kk)) p.paras.put(kk, para);
      p.order.add(name);
    }
    if (!p.order.isEmpty()) p.firstLabel = p.order.get(0);
    return p;
  }

  /** Build the call tree rooted at {@code label} (null/empty: the first label). */
  public static Node build(Program p, String label) {
    if (p == null) return null;
    String root = (label == null || label.trim().isEmpty()) ? p.firstLabel : label.trim();
    if (root == null || root.isEmpty()) return null;
    if (!p.has(root)) return null;
    return buildIterative(p, key(root));
  }

  /** Un livello dello stack esplicito: il nodo, le sue chiamate e il prossimo indice. */
  private static final class Frame {
    final String key;
    final Node node;
    final List<Call> calls;
    final int depth;
    int next;
    Frame(String key, Node node, List<Call> calls, int depth) {
      this.key = key;
      this.node = node;
      this.calls = calls;
      this.depth = depth;
    }
  }

  /**
   * Build iterativo (niente ricorsione: una catena di PERFORM molto profonda
   * non puo' piu' far scoppiare lo stack). {@code path} contiene le chiavi dei
   * nodi antenati, cosi' un PERFORM all'indietro e' un loop; la profondita' e'
   * limitata da {@link #MAX_DEPTH} e il numero di chiamate da
   * {@link #MAX_NODES}.
   */
  private static Node buildIterative(Program p, String rootKey) {
    Node root = nodeFor(p, rootKey);
    Deque<Frame> stack = new ArrayDeque<>();
    Set<String> path = new HashSet<>();
    stack.push(new Frame(rootKey, root, callsOf(p, rootKey), 0));
    path.add(rootKey);
    int budget = 0;
    while (!stack.isEmpty()) {
      Frame f = stack.peek();
      if (f.next >= f.calls.size()) {
        stack.pop();
        path.remove(f.key);
        continue;
      }
      if (budget++ >= MAX_NODES) break;
      Call c = f.calls.get(f.next++);
      if (c.kind != CallKind.PERFORM) {
        // an external program: the tree stops there
        f.node.children.add(new Node(c.target, false, false, false, c.kind));
        continue;
      }
      String t = key(c.target);
      if (path.contains(t)) {
        Para target = p.paras.get(t);
        // loop: traversal stops, but the label of the ancestor is still in the file
        f.node.children.add(new Node(c.target, false, true, false, null,
            target == null ? -1 : target.line));
      } else if (!p.has(t)) {
        f.node.children.add(new Node(c.target, true, false)); // label in a COPY
      } else {
        Node child = nodeFor(p, t);
        f.node.children.add(child);
        int depth = f.depth + 1;
        if (depth < MAX_DEPTH) {
          path.add(t);
          stack.push(new Frame(t, child, callsOf(p, t), depth));
        }
      }
    }
    return root;
  }

  private static Node nodeFor(Program p, String key) {
    Para para = p.paras.get(key);
    return new Node(para != null ? para.label : key, false, false,
        para != null && para.section, null, para == null ? -1 : para.line);
  }

  private static List<Call> callsOf(Program p, String key) {
    Para para = p.paras.get(key);
    return para == null ? Collections.emptyList() : para.calls;
  }

  // ------------------------------------------------------------- scanning

  /** Words that can start a statement: never a paragraph name. */
  private static final Set<String> KEYWORDS = keywords(
      "ACCEPT", "ADD", "ALTER", "CALL", "CANCEL", "CLOSE", "COMPUTE", "CONTINUE",
      "COPY", "DELETE", "DISPLAY", "DIVIDE", "EJECT", "ENTRY", "EVALUATE", "EXEC",
      "EXECUTE", "EXIT", "GENERATE", "GO", "GOBACK", "IF", "INITIALIZE", "INSPECT",
      "MERGE", "MOVE", "MULTIPLY", "OPEN", "PERFORM", "PURGE", "READ", "RELEASE",
      "RETURN", "REWRITE", "ROLLBACK", "SEARCH", "SET", "SORT", "START", "STOP",
      "STRING", "SUBTRACT", "UNSTRING", "USE", "WRITE", "WHEN", "OTHER",
      "DELIMITED", "INTO", "END-STRING",
      "IDENTIFICATION", "ENVIRONMENT", "DATA", "PROCEDURE", "DIVISION", "SECTION",
      "FILE", "WORKING-STORAGE", "LINKAGE", "LOCAL-STORAGE", "REPORT",
      "COMMUNICATION", "CONFIGURATION", "SPECIAL-NAMES", "INPUT-OUTPUT",
      // modifiers of an inline PERFORM: never a called label
      "VARYING", "UNTIL", "TIMES", "FOREVER", "WITH", "TEST", "AFTER", "BEFORE");

  private static Set<String> keywords(String... words) {
    return new HashSet<>(Arrays.asList(words));
  }

  /** True for a comment line: fixed format col 7 = '*' or '/', free format '*'. */
  public static boolean isComment(String line) {
    return CobolFormat.isComment(line);
  }

  /**
   * True when the line holds a real statement to scan: not a comment, not a
   * continuation and not an invalid indicator line.
   */
  static boolean isCode(String line) {
    return line != null && !CobolFormat.isComment(line)
        && CobolFormat.kind(line) == CobolFormat.Kind.CODE;
  }

  /**
   * Index where the statement of the line starts (blanks skipped).
   *
   * <p>In the fixed format the statement lives in Area A/B, so the first six
   * columns (the sequence area) are ignored: they can hold blanks, a sequence
   * number or a user comment. Column 7 is the indicator: a blank (or {@code D}
   * for a debugging line) means the fixed format, so the statement starts after
   * it, and columns 73+ are never scanned.
   *
   * <p>A free format program has no sequence area: there the statement starts
   * at the first non-blank character (a sequence number is still skipped).
   */
  static int stmtStart(String line) {
    if (line == null) return 0;
    int n = CobolFormat.codeEnd(line);
    if (CobolFormat.isFixed(line)) { // fixed format: Area A starts at col 8
      int i = 7;
      while (i < n && line.charAt(i) == ' ') i++;
      return i;
    }
    int i = 0;
    while (i < n && line.charAt(i) == ' ') i++;
    int digits = 0;
    while (i < n && Character.isDigit(line.charAt(i)) && digits < 6) { i++; digits++; }
    while (i < n && line.charAt(i) == ' ') i++;
    return i;
  }

  static boolean isWordChar(char c) {
    return Character.isLetterOrDigit(c) || c == '-' || c == '_';
  }

  /** Word starting at {@code i}: {@code [start,end)} or null. */
  static int[] wordAt(String line, int i) {
    int n = CobolFormat.codeEnd(line);
    if (i < 0 || i >= n || !Character.isLetter(line.charAt(i))) return null;
    int s = i;
    while (i < n && isWordChar(line.charAt(i))) i++;
    return new int[] { s, i };
  }

  /** Index after a quoted literal starting at {@code i}. */
  static int skipQuoted(String line, int i) {
    char q = line.charAt(i);
    int j = i + 1;
    int n = CobolFormat.codeEnd(line);
    while (j < n) {
      if (line.charAt(j) == q) {
        if (j + 1 < n && line.charAt(j + 1) == q) { j += 2; continue; }
        return j + 1;
      }
      j++;
    }
    return j;
  }

  /** A label definition found on a line: a paragraph or a section. */
  public static final class Def {
    /** The label as written in the source. */
    public final String name;
    /** True when the label is a SECTION (its code ends at the next SECTION). */
    public final boolean section;
    Def(String name, boolean section) { this.name = name; this.section = section; }
  }

  /**
   * The label written on the line and its kind, or null when the line does not
   * start a label. The name sits in Area A (cols 8-11) of a fixed format
   * program, or at the start of the line of a free format one; it is never a
   * COBOL keyword and it is always followed by '.' (a paragraph) or by SECTION
   * (a section).
   */
  public static Def definition(String line) {
    if (!isCode(line)) return null;
    int end = CobolFormat.codeEnd(line);
    int s = stmtStart(line);
    if (s > 10) return null; // Area B: a statement, not a label
    int[] w = wordAt(line, s);
    if (w == null) return null;
    String name = line.substring(w[0], w[1]);
    if (name.length() > 30) return null;
    if (KEYWORDS.contains(name.toUpperCase(Locale.ROOT))) return null;
    int i = w[1];
    while (i < end && line.charAt(i) == ' ') i++;
    if (i < end && line.charAt(i) == '.') return new Def(name, false);
    if (i + 7 <= end && line.regionMatches(true, i, "SECTION", 0, 7)) {
      int after = i + 7;
      if (after >= end || !isWordChar(line.charAt(after))) return new Def(name, true);
    }
    return null;
  }

  /**
   * The paragraph name written on the line, or null when the line does not
   * start a paragraph (paragraphs and sections alike).
   */
  public static String paragraphName(String line) {
    Def d = definition(line);
    return d == null ? null : d.name;
  }

  /** True when the line holds an EXIT statement that ends the paragraph. */
  public static boolean hasExit(String line) {
    if (!isCode(line)) return false;
    int end = CobolFormat.codeEnd(line);
    int s = stmtStart(line);
    int[] w = wordAt(line, s);
    if (w == null || !line.substring(w[0], w[1]).equalsIgnoreCase("EXIT")) return false;
    // EXIT PERFORM closes an inline PERFORM, not the paragraph
    int i = w[1];
    while (i < end && line.charAt(i) == ' ') i++;
    int[] w2 = wordAt(line, i);
    return w2 == null || !line.substring(w2[0], w2[1]).equalsIgnoreCase("PERFORM");
  }

  /** True when the line ends the program (STOP RUN / GOBACK). */
  public static boolean hasStopRun(String line) {
    if (!isCode(line)) return false;
    int end = CobolFormat.codeEnd(line);
    int s = stmtStart(line);
    int[] w = wordAt(line, s);
    if (w == null) return false;
    String word = line.substring(w[0], w[1]).toUpperCase(Locale.ROOT);
    if (word.equals("GOBACK")) return true;
    if (!word.equals("STOP")) return false;
    int i = w[1];
    while (i < end && line.charAt(i) == ' ') i++;
    int[] w2 = wordAt(line, i);
    return w2 != null && line.substring(w2[0], w2[1]).equalsIgnoreCase("RUN");
  }

  /**
   * Collect the calls of a line, in order: the PERFORMs of the labels of the
   * program and the CALL/LINK of external programs.
   *
   * <p>A CALL names the program with a literal ({@code CALL 'BTIO0032'}) or
   * with a variable that holds the name ({@code CALL BTIO0032}): the tree shows
   * the literal content or the name of the variable. A CICS LINK names the
   * program in the PROGRAM(...) operand, which can be on the same line or on
   * one of the next lines of the EXEC block.
   */
  public static void scanCalls(List<String> lines, int idx, int end, List<Call> out) {
    if (lines == null || idx < 0 || idx >= lines.size()) return;
    String line = lines.get(idx);
    if (!isCode(line)) return;
    int i = stmtStart(line), n = CobolFormat.codeEnd(line); // cols 1-6 and 73+ are ignored
    while (i < n) {
      char c = line.charAt(i);
      if (c == '\'' || c == '"') { i = skipQuoted(line, i); continue; }
      if (Character.isLetter(c)) {
        int[] w = wordAt(line, i);
        String word = line.substring(w[0], w[1]);
        i = w[1];
        if (word.equalsIgnoreCase("PERFORM")) {
          int j = i;
          while (j < n && line.charAt(j) == ' ') j++;
          int[] t = wordAt(line, j);
          if (t == null) continue; // PERFORM n TIMES / PERFORM UNTIL ... / PERFORM VARYING
          String target = line.substring(t[0], t[1]);
          if (KEYWORDS.contains(target.toUpperCase(Locale.ROOT))) continue; // inline PERFORM
          out.add(new Call(target, CallKind.PERFORM));
          i = t[1];
          continue;
        }
        if (word.equalsIgnoreCase("CALL")) {
          int j = i;
          while (j < n && line.charAt(j) == ' ') j++;
          if (j < n && (line.charAt(j) == '\'' || line.charAt(j) == '"')) {
            String lit = literalContent(line, j);
            if (lit != null) {
              out.add(new Call(lit, CallKind.CALL));
              i = skipQuoted(line, j);
              continue;
            }
          }
          int[] t = wordAt(line, j);
          if (t == null) continue;
          String target = line.substring(t[0], t[1]);
          if (KEYWORDS.contains(target.toUpperCase(Locale.ROOT))) continue;
          out.add(new Call(target, CallKind.CALL));
          i = t[1];
          continue;
        }
        if (word.equalsIgnoreCase("LINK")) {
          // the CICS LINK: the program is in the PROGRAM(...) operand
          String prog = linkProgram(lines, idx, end, i);
          if (prog != null) out.add(new Call(prog, CallKind.LINK));
          continue;
        }
        continue;
      }
      i++;
    }
  }

  /**
   * The program of a CICS LINK: it is in the PROGRAM(...) operand, on the same
   * line or on one of the next lines of the EXEC block (the EXEC CICS form
   * spreads the operands over several lines).
   *
   * @return the program name, or null when there is none
   */
  static String linkProgram(List<String> lines, int idx, int end, int afterKeyword) {
    if (lines == null || idx < 0 || idx >= lines.size()) return null;
    String same = programOperand(lines.get(idx), afterKeyword);
    if (same != null) return same;
    int last = Math.min(end, lines.size() - 1);
    for (int k = idx + 1; k <= last && k <= idx + 10; k++) {
      String l = lines.get(k);
      if (l == null) continue;
      if (CobolFormat.upper(CobolFormat.codeArea(l)).contains("END-EXEC")) break; // the end of the block
      String prog = programOperand(l, 0);
      if (prog != null) return prog;
    }
    return null;
  }

  /** The content of the PROGRAM(...) operand of a line, or null. */
  static String programOperand(String line, int from) {
    if (line == null) return null;
    int n = CobolFormat.codeEnd(line);
    int first = CobolFormat.isFixed(line) ? 7 : 0;
    String up = line.substring(0, n).toUpperCase(Locale.ROOT);
    int k = up.indexOf("PROGRAM", Math.max(Math.max(0, from), first));
    if (k < 0) return null;
    int p = k + 7;
    while (p < n && line.charAt(p) == ' ') p++;
    if (p >= n || line.charAt(p) != '(') return null;
    int close = line.indexOf(')', p);
    if (close < 0 || close >= n) return null;
    String name = line.substring(p + 1, close).trim();
    if (name.isEmpty()) return null;
    if ((name.startsWith("'") && name.endsWith("'")) || (name.startsWith("\"") && name.endsWith("\"")))
      name = name.substring(1, name.length() - 1); // a literal program name
    return name;
  }

  /** The content of the quoted literal starting at {@code i} (null when it is
   *  not terminated). */
  static String literalContent(String line, int i) {
    char q = line.charAt(i);
    StringBuilder sb = new StringBuilder();
    int j = i + 1;
    int n = CobolFormat.codeEnd(line);
    while (j < n) {
      char c = line.charAt(j);
      if (c == q) {
        if (j + 1 < n && line.charAt(j + 1) == q) { sb.append(q); j += 2; continue; }
        return sb.toString();
      }
      sb.append(c);
      j++;
    }
    return null;
  }

  /** Line of the next SECTION after the definition k (the end of the file when
   *  there is none). */
  private static int nextSectionLine(List<String> lines, List<int[]> defs, List<Boolean> sections, int k) {
    for (int j = k + 1; j < sections.size(); j++) if (sections.get(j)) return defs.get(j)[0];
    return lines.size();
  }

  /** Last line of the code of the SECTION starting at {@code start}: the code
   *  goes on until the next section (or the end of the file). The EXIT of the
   *  paragraphs inside the section does not end it; a STOP RUN does. */
  static int sectionEnd(List<String> lines, int start, int nextSection) {
    int end = Math.min(nextSection - 1, lines.size() - 1);
    for (int i = start; i <= end; i++) if (hasStopRun(lines.get(i))) return i;
    return end;
  }

  /** Last line of the code of the paragraph starting at {@code start}. */
  static int codeEnd(List<String> lines, int start, int nextParagraph) {
    int end = start;
    for (int i = start; i < lines.size(); i++) {
      if (i > start && paragraphName(lines.get(i)) != null) break; // next paragraph
      end = i;
      if (hasExit(lines.get(i)) || hasStopRun(lines.get(i))) break;
    }
    return Math.min(end, nextParagraph - 1);
  }

  /** Line of the PROCEDURE DIVISION, or -1. */
  public static int procedureDivision(List<String> lines) {
    for (int i = 0; i < lines.size(); i++) {
      if (CobolFormat.upper(CobolFormat.codeArea(lines.get(i))).contains("PROCEDURE DIVISION"))
        return i;
    }
    return -1;
  }

  /** Value of PROGRAM-ID ("" when the program has none). */
  public static String programId(List<String> lines) {
    for (int i = 0; i < lines.size(); i++) {
      String l = CobolFormat.codeArea(lines.get(i));
      if (l.isEmpty()) continue;
      int k = CobolFormat.upper(l).indexOf("PROGRAM-ID");
      if (k < 0) continue;
      int i2 = k + "PROGRAM-ID".length();
      while (i2 < l.length() && l.charAt(i2) == ' ') i2++;
      if (i2 < l.length() && l.charAt(i2) == '.') i2++;
      while (i2 < l.length() && l.charAt(i2) == ' ') i2++;
      int[] w = wordAt(l, i2);
      if (w == null) continue;
      String id = l.substring(w[0], w[1]);
      if (id.equalsIgnoreCase("IS")) continue; // PROGRAM-ID. X IS INITIAL
      return id;
    }
    return "";
  }
}
