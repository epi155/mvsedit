package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;

import java.util.*;

/**
 * Executes pending prefix commands. Caller passes map lineIndex -> raw prefix text.
 * Supports singles + CC/MM/RR/DD/XX/SS/OO/&lt;&lt;/&gt;&gt; and the UCC/LCC case
 * blocks; CC/MM (and single C/M)
 * take the A/B/O targets, R/RR only repeat in place, plus overlays and shifts.
 */
public class PrefixEngine {

  public static class Result {
    public boolean ok = true;
    public String message = "";
    /** true when nothing at all ran (bad cell): the caller must stop and let
     *  the marks stay, so the typo can be fixed in place. */
    public boolean halted = false;
    /** Marks kept for the next Enter: a C/CC/M/MM still waiting for its target,
     *  an A/B/O/OO still waiting for its source, or half of an unfinished block. */
    public final Map<Integer, String> pending = new LinkedHashMap<>();
    /** Caret requested by the operation (first pending I/In line), or -1 for none. */
    public int cursorRow = -1, cursorCol = -1;
    /** The caret belongs to the virtual =BNDS> boundary line above {@link #cursorRow}
     *  (not to the data line itself). */
    public boolean caretOnBnds = false;
    /** The caret belongs to the virtual =TABS> tab-definition line above
     *  {@link #cursorRow} (not to the data line itself). */
    public boolean caretOnTabs = false;
    /** The caret belongs to the virtual =MASK> mask line above
     *  {@link #cursorRow} (not to the data line itself). */
    public boolean caretOnMask = false;
    /** Comando di prefisso rifiutato dalla sola lettura (VIEW): la tastiera si blocca. */
    public boolean locked = false;
  }

  public Result apply(Buffer b, Map<Integer, String> prefixMap) {
    return apply(b, prefixMap, b.getCursorRow(), b.getCursorCol());
  }

  /** Same as the five-argument {@link #apply(Buffer, Map, int, int, int)} with a
   *  one-row default for a bare {@code TE}. */
  public Result apply(Buffer b, Map<Integer, String> prefixMap, int splitRow, int splitCol) {
    return apply(b, prefixMap, splitRow, splitCol, 1);
  }

  /**
   * Runs the pending line commands. {@code splitRow}/{@code splitCol} are the
   * caret position used by the {@code TS} (text split) line command: only the
   * TS mark on that row is split at that column, every other TS mark moves its
   * whole line down. Pass {@code splitRow < 0} when the caret is not on a data
   * line (prefix area, markers).
   *
   * <p>{@code teRows} is the default size of a bare {@code TE} text entry area:
   * ISPF fills the display from the line following the TE command down, so the
   * caller passes the number of visible data rows below it.
   */
  public Result apply(Buffer b, Map<Integer, String> prefixMap, int splitRow, int splitCol,
      int teRows) {
    Result r = new Result();
    Map<Integer, String> commands = withoutEmpty(prefixMap);
    if (commands.isEmpty()) return r;

    // parse all; a bad cell runs nothing and keeps every mark (fixable in place)
    Map<Integer, PrefixParser.Parsed> ops = new LinkedHashMap<>();
    for (Map.Entry<Integer, String> e : commands.entrySet()) {
      PrefixParser.Parsed p = PrefixParser.parse(e.getValue());
      if (!p.valid) {
        r.ok = false; r.halted = true; r.message = "Invalid prefix '" + e.getValue() + "'";
        r.pending.putAll(commands);
        return r;
      }
      ops.put(e.getKey(), p);
    }

    // VIEW / EDIT bloccato: solo i comandi di prefisso dell'elenco bianco. Un
    // comando bloccato non esegue nulla, lascia le marche per la correzione e
    // blocca la tastiera (come una cella protetta).
    if (!b.isEditable()) {
      for (PrefixParser.Parsed p : ops.values()) {
        if (!mvsedit.control.ViewPolicy.allowsPrefix(p.op)) {
          r.ok = false;
          r.halted = true;
          r.locked = true;
          r.message = b.isLocked()
              ? mvsedit.control.ViewPolicy.deniedLocked(p.op)
              : mvsedit.control.ViewPolicy.denied(p.op);
          r.pending.putAll(commands);
          return r;
        }
      }
    }

    // Un solo blocco pendente alla volta: un nuovo I/I[n]/TS/TE chiude prima
    // quello eventualmente ancora aperto (area TE, batch I[n]/TS o I singolo).
    // Le righe si spostano, quindi le marche vanno riancorate alle Line e solo
    // dopo riconvertite in indici; splitRow segue la stessa sorte.
    int splitAt = splitRow;
    if (startsPendingBlock(ops)) {
      List<Line> anchors = new ArrayList<>();
      for (Integer k : ops.keySet())
        anchors.add(k >= 0 && k < b.size() ? b.line(k) : null);
      Line splitLine = splitRow >= 0 && splitRow < b.size() ? b.line(splitRow) : null;
      closePendingBlocks(b);
      remapRows(b, ops, commands, anchors);
      splitAt = splitLine == null ? -1 : b.indexOf(splitLine);
    }

    List<Integer> cc = keysOf(ops, "CC"), mm = keysOf(ops, "MM"), rr = keysOf(ops, "RR"),
        ss = keysOf(ops, "SS"), shl = keysOf(ops, "<<"), shr = keysOf(ops, ">>"),
        chl = keysOf(ops, "(("), chr = keysOf(ops, "))"), hxx = keysOf(ops, "HXX"),
        oo = keysOf(ops, "OO"), dd = keysOf(ops, "DD"),
        ucc = keysOf(ops, "UCC"), lcc = keysOf(ops, "LCC");
    List<Integer> aT = new ArrayList<>(), bT = new ArrayList<>(), oT = new ArrayList<>();
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet()) {
      String op = e.getValue().op;
      if (op.equals("A")) aT.add(e.getKey());
      if (op.equals("B")) bT.add(e.getKey());
      if (op.equals("O")) oT.add(e.getKey());
    }

    // ---- what runs now vs what waits for its target / partner mark ----
    Set<Integer> waiting = new LinkedHashSet<>();
    if (rr.size() % 2 != 0) waiting.addAll(rr); // blocks need two marks
    if (ss.size() % 2 != 0) waiting.addAll(ss);
    if (shl.size() % 2 != 0) waiting.addAll(shl);
    if (shr.size() % 2 != 0) waiting.addAll(shr);
    if (chl.size() % 2 != 0) waiting.addAll(chl);
    if (chr.size() % 2 != 0) waiting.addAll(chr);
    if (hxx.size() % 2 != 0) waiting.addAll(hxx); // a block needs both HXX marks
    if (oo.size() % 2 != 0) waiting.addAll(oo);   // OO marks first and last target line
    // UCC/LCC (or their UCUC/LCLC spellings) mark a case-conversion block with
    // two marks, like CC/MM: a lone mark waits for its partner.
    if (ucc.size() % 2 != 0) waiting.addAll(ucc);
    if (lcc.size() % 2 != 0) waiting.addAll(lcc);
    // Un DD solitario aspetta il secondo marcatore: cosi' il blocco funziona
    // anche quando si scorre con F7/F8 o con LOCATE (che esegue i prefissi
    // prima del comando primario) e i due DD non sono nella stessa schermata.
    if (dd.size() % 2 != 0) waiting.addAll(dd);
    // destinations in file order: A/B insert, O overlay, OO overlay block
    List<Target> targets = destinations(ops, aT, bT, oT, oo.size() % 2 == 0 ? oo : new ArrayList<>());
    List<Integer> sC = readyRows(ops, "C", waiting), sM = readyRows(ops, "M", waiting);
    pairSourcesWithTargets(ops, cc, mm, sC, sM, targets, waiting);
    for (Target t : targets) if (t.waits(waiting)) t.addMarks(waiting);
    for (int row : waiting) r.pending.put(row, commands.get(row));
    if (!waiting.isEmpty()) { r.ok = false; r.message = pendingMessage(ops, waiting); }
    targets.removeIf(t -> t.waits(waiting));
    dropRows(cc, waiting); dropRows(mm, waiting); dropRows(rr, waiting);
    dropRows(ss, waiting); dropRows(shl, waiting); dropRows(shr, waiting);
    dropRows(chl, waiting); dropRows(chr, waiting); dropRows(hxx, waiting);
    dropRows(dd, waiting);
    dropRows(ucc, waiting); dropRows(lcc, waiting);
    ops.entrySet().removeIf(e -> waiting.contains(e.getKey()));

    // a display-only batch (exclude/show/colours) never dirties nor snapshots
    boolean fileOp = false;
    for (PrefixParser.Parsed p : ops.values()) if (!isDisplayOnly(p.op)) { fileOp = true; break; }
    if (fileOp) b.snapshot();

    // order: labels first (attach to Line objects, travel with moves), then
    // deletes/excludes/shifts/text, then moves/copies (index-safe: work bottom-up where needed)
    String labelMsg = "", opsMsg = "", shiftMsg = "", splitMsg = "", deleteMsg = "";
    TextOps textOps = new TextOps();
    SplitCaret split = new SplitCaret();
    try {
      // .name label definitions (session bookmarks, unique: redefine moves)
      labelMsg = applyLabels(b, ops);
      // DD / D
      deleteMsg = applyDelete(b, ops);
      // XX / X (exclude), SS/S (show handled as un-exclude); F/L only mean
      // first/last n on the "not Displayed" row (GapCommands turns them into S)
      applyExclude(b, ops);
      // HX / HXX: toggle the hexadecimal display (screen only, never the file)
      applyHex(b, ops);
      // shifts
      shiftMsg = applyShift(b, ops);
      // case
      applyCase(b, ops);
      // I insert, TS text split
      Line pendingInsert = applyInsert(b, ops, splitAt, splitCol, split);
      if (split.head != null) splitMsg = "Text split at column " + (split.col + 1);
      // TE/TF text entry and text flow (bottom-up: row counts change)
      textOps = applyTextOps(b, ops, teRows);
      // block + single copy/move/repeat with targets
      applyCopyMove(b, ops, cc, mm, rr, targets, sC, sM);
      // the pending line may have shifted: resolve its row after every operation
      if (pendingInsert != null) {
        int pi = b.indexOf(pendingInsert);
        if (pi >= 0) {
          // software tabs first, then the mask (the caret goes to its first
          // non-blank character: the mask is the template, typing overwrites it)
          int col = InsertPending.initialCaret(b, pendingInsert);
          r.cursorRow = pi; r.cursorCol = col;
          b.setCursorRow(pi); b.setCursorCol(r.cursorCol); // caret follows the pending line
        }
      } else if (split.head != null) {
        // the split head may have moved too: the caret stays on it, at the cut
        int si = b.indexOf(split.head);
        if (si >= 0) { r.cursorRow = si; r.cursorCol = split.col; }
      } else if (textOps.cursorRow >= 0) {
        r.cursorRow = textOps.cursorRow;
        r.cursorCol = textOps.cursorCol;
      }
      // COLS inserts a virtual =COLS> ruler row above the line; BOUNDS inserts
      // the virtual =BNDS> boundary definition line above it; MASK/TABS remain
      // display-only toggles -> message
      for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet()) {
        PrefixParser.Parsed p = e.getValue();
        if (p.op.equals("COLS") || p.op.equals("BOUNDS") || p.op.equals("MASK") || p.op.equals("TABS")) {
          if (p.op.equals("COLS")) {
            int row = e.getKey();
            if (row >= 0 && row < b.size()) b.setRulerAbove(row, true);
            opsMsg = "COLS ruler line displayed";
          } else if (p.op.equals("BOUNDS")) {
            int row = e.getKey();
            if (row >= 0 && row < b.size()) {
              // the line command shows the boundary definition line; running it
              // again on the same line takes it away (ISPF: D on the =BNDS> line)
              boolean on = !b.isBndsAbove(row);
              b.setBndsAbove(row, on);
              opsMsg = on ? "BOUNDS line displayed" : "BOUNDS line removed";
              if (on) {
                // the caret goes ON the boundary line, ready to type the markers
                // (on the mainframe the =BNDS> line is a real line of the data
                // set, so the caret can be moved onto it and edited)
                r.caretOnBnds = true;
                r.cursorRow = row;
                r.cursorCol = b.getProfile().leftBound; // the '<' marker (data column)
              }
            }
          } else if (p.op.equals("TABS")) {
            int row = e.getKey();
            if (row >= 0 && row < b.size()) {
              // the line command shows the tab-definition line; the definitions
              // themselves stay in the profile and survive the removal
              b.setTabsAbove(row, true);
              // the caret goes ON the tab-definition line, ready to type the marks
              r.caretOnTabs = true;
              r.cursorRow = row;
              r.cursorCol = 1; // first data column
            }
            opsMsg = "TABS line displayed";
          } else if (p.op.equals("MASK")) {
            int row = e.getKey();
            if (row >= 0 && row < b.size()) {
              // one mask row at a time: a new MASK moves it to the marked line
              for (int i = 0; i < b.size(); i++)
                if (i != row && b.isMaskAbove(i)) b.setMaskAbove(i, false);
              b.setMaskAbove(row, true);
              b.getProfile().mask.show(); // the confirmed mask, ready to edit
              // the caret goes ON the mask line, ready to type the mask
              r.caretOnMask = true;
              r.cursorRow = row;
              r.cursorCol = 1; // first data column
            }
            opsMsg = "MASK line displayed";
          } else {
            opsMsg = p.op + " line displayed";
          }
        }
      }
    } catch (Exception ex) {
      r.ok = false; r.message = ex.getMessage();
      if (fileOp) b.touch(); // partial work already applied must stay visible/dirty
      return r;
    }
    if (fileOp) b.touch();
    b.clamp();
    if (r.message.isEmpty())
      r.message = !deleteMsg.isEmpty() ? deleteMsg
          : !textOps.message.isEmpty() ? textOps.message
          : !splitMsg.isEmpty() ? splitMsg
          : !shiftMsg.isEmpty() ? shiftMsg
          : !opsMsg.isEmpty() ? opsMsg
          : (labelMsg.isEmpty() ? "Prefix commands processed" : labelMsg);
    // Un blocco copiato/spostato enorme puo' aver superato il budget undo: lo
    // step e' stato scartato. applyDelete/doDelete lo dicono gia' da soli.
    if (fileOp && b.undoDropped() && !r.message.contains("too large for UNDO"))
      r.message += " - too large for UNDO";
    return r;
  }

  /** X/XX, S/SS, COLS, MASK, TABS, BOUNDS, HX, HXX only change what is on screen. */
  private static boolean isDisplayOnly(String op) {
    return op.equals("X") || op.equals("XX") || op.equals("S") || op.equals("SS")
        || op.equals("COLS") || op.equals("MASK") || op.equals("TABS") || op.equals("BOUNDS")
        || op.equals("HX") || op.equals("HXX");
  }

  private static void dropRows(List<Integer> rows, Set<Integer> waiting) {
    if (!waiting.isEmpty()) rows.removeIf(waiting::contains);
  }

  /**
   * Copy/move source: the cloned lines and the rows a M/MM must delete once
   * every destination has been served. The same block can serve several
   * destinations (ISPF OOK/OK intermediate targets), so the removal happens
   * once, after all the overlays/inserts.
   */
  private static final class Source {
    final List<Line> lines = new ArrayList<>();
    final List<Integer> rows = new ArrayList<>();
    boolean move;
  }

  /**
   * One copy/move destination: {@code A} (insert after), {@code B} (insert
   * before), {@code O} (overlay {@code lines} receiving rows, count after O)
   * or {@code OO} (overlay the block between the two marks; the count is not
   * used, ISPF OO takes the first and last receiving line). {@code marks} are
   * the rows carrying the line commands, kept for the pending display.
   */
  private static final class Target {
    final int row;
    final boolean after, overlay;
    final int lines;
    final int[] marks;
    Source source;

    Target(int row, boolean after, boolean overlay, int lines, int[] marks) {
      this.row = row;
      this.after = after;
      this.overlay = overlay;
      this.lines = lines;
      this.marks = marks;
    }

    void addMarks(Set<Integer> waiting) { for (int r : marks) waiting.add(r); }

    boolean waits(Set<Integer> waiting) {
      for (int r : marks) if (waiting.contains(r)) return true;
      return false;
    }
  }

  /** Destinations in file order: A, B, O (n receiving lines) and OO blocks. */
  private static List<Target> destinations(Map<Integer, PrefixParser.Parsed> ops,
      List<Integer> aT, List<Integer> bT, List<Integer> oT, List<Integer> oo) {
    List<Target> out = new ArrayList<>();
    for (int t : aT) out.add(new Target(t, true, false, cntOf(ops, t), new int[]{t}));
    for (int t : bT) out.add(new Target(t, false, false, cntOf(ops, t), new int[]{t}));
    for (int t : oT) out.add(new Target(t, false, true, cntOf(ops, t), new int[]{t}));
    for (int i = 0; i + 1 < oo.size(); i += 2) {
      int first = oo.get(i), last = oo.get(i + 1);
      out.add(new Target(first, false, true, last - first + 1, new int[]{first, last}));
    }
    out.sort((x, y) -> Integer.compare(x.row, y.row));
    return out;
  }

  private static int cntOf(Map<Integer, PrefixParser.Parsed> ops, int row) {
    PrefixParser.Parsed p = ops.get(row);
    return p == null || p.count <= 0 ? 1 : p.count;
  }

  /**
   * Pair copy/move sources with the destinations, in the same file order
   * {@link #applyCopyMove} consumes them: a block source (CC/MM pair) serves
   * every destination, else the singles are used all-C first, then M, one per
   * destination row. Marks with no partner join {@code waiting}: C/CC/M/MM
   * wait for a target, A/B/O/OO wait for a source. R[n]/RR only repeat in
   * place (ISPF: the repeat commands take no target), so they never wait and
   * never serve a target: an A/B/O mark next to an R/RR mark has no source
   * and is flagged.
   */
  private static void pairSourcesWithTargets(Map<Integer, PrefixParser.Parsed> ops,
      List<Integer> cc, List<Integer> mm,
      List<Integer> sC, List<Integer> sM, List<Target> targets, Set<Integer> waiting) {
    boolean block = ready(cc, waiting) > 0 || ready(mm, waiting) > 0;
    if (block) { // the block serves every destination
      if (targets.isEmpty()) { addWaiting(cc, waiting); addWaiting(mm, waiting); }
      addWaiting(sC, waiting); addWaiting(sM, waiting);
      return;
    }
    int nC = sC.size(), nM = sM.size();
    int served = Math.min(targets.size(), nC + nM);
    for (int i = served; i < targets.size(); i++) targets.get(i).addMarks(waiting);
    int usedC = Math.min(nC, served);
    int usedM = Math.max(0, Math.min(nM, served - usedC));
    for (int i = usedC; i < nC; i++) waiting.add(sC.get(i));
    for (int i = usedM; i < nM; i++) waiting.add(sM.get(i));
  }

  private static int ready(List<Integer> rows, Set<Integer> waiting) {
    int n = 0;
    for (int r : rows) if (!waiting.contains(r)) n++;
    return n;
  }

  private static void addWaiting(List<Integer> rows, Set<Integer> waiting) {
    for (int r : rows) if (!waiting.contains(r)) waiting.add(r);
  }

  private static List<Integer> readyRows(Map<Integer, PrefixParser.Parsed> ops, String op, Set<Integer> waiting) {
    List<Integer> out = new ArrayList<>();
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet())
      if (e.getValue().op.equals(op) && !waiting.contains(e.getKey())) out.add(e.getKey());
    out.sort(Integer::compareTo);
    return out;
  }

  /** Why the marks are still there: the most specific reason wins. */
  private String pendingMessage(Map<Integer, PrefixParser.Parsed> ops, Set<Integer> waiting) {
    for (int row : waiting) {
      String op = ops.get(row).op;
      if (op.equals("C") || op.equals("CC") || op.equals("M") || op.equals("MM"))
        return "MOVE/COPY pending"; // ISPF: the line is not moved until a destination arrives
    }
    for (String op : new String[] {"DD", "RR", "HXX", "OO", "SS", "<<", ">>", "((", "))", "UCC", "LCC"})
      if (countOp(ops, op) % 2 != 0) return "Incomplete " + op + " block - mark two lines";
    return "No source for A/B/O target";
  }

  private static int countOp(Map<Integer, PrefixParser.Parsed> ops, String op) {
    int n = 0;
    for (PrefixParser.Parsed p : ops.values()) if (p.op.equals(op)) n++;
    return n;
  }

  /**
   * Fold marker copy/move targets into the row map: A on Top of Data means
   * after-the-top (B on sentinel row -1 = before line 1), B on Bottom of Data
   * means before-the-bottom (A on sentinel row size = after the last line).
   * Sentinel keys never collide with real rows, so same-row source+target
   * (single-line files) just works. I[n] inserts are NOT folded here
   * (see applyMarkers). Headless-testable.
   */
  public static void foldMarkerTargets(Map<Integer, String> rows, String topEdit, String botEdit, int size) {
    String t = topEdit == null ? "" : topEdit.trim().toUpperCase();
    String bo = botEdit == null ? "" : botEdit.trim().toUpperCase();
    if (t.equals("A")) rows.put(-1, "B");
    if (bo.equals("B")) rows.put(Math.max(0, size), "A");
  }

  /**
   * Boundary inserts on the Top of Data marker: {@code I[n]} inserts before
   * line 1, {@code TE[n]} opens a text-entry area there (same as {@code I[n]},
   * but the rows are a {@code TE} area; a bare {@code TE} fills the visible
   * data rows). Both close the pending block still open.
   * A/B copy/move targets are NOT handled here (see foldMarkerTargets).
   * Anything else is an error. Snapshot/undo + dirty like row prefixes.
   * Headless-testable.
   */
  public Result applyMarkers(Buffer b, String topEdit, String botEdit) {
    return applyMarkers(b, topEdit, botEdit, 1);
  }

  /** Same as {@link #applyMarkers(Buffer, String, String)} with the visible
   *  data rows used by a bare {@code TE} on the Top of Data marker. */
  public Result applyMarkers(Buffer b, String topEdit, String botEdit, int teRows) {
    Result r = new Result();
    String t = topEdit == null ? "" : topEdit.trim().toUpperCase();
    String bo = botEdit == null ? "" : botEdit.trim().toUpperCase();
    if (t.isEmpty() && bo.isEmpty()) return r;
    if (!b.isEditable()) { // VIEW/bloccato: I[n] inserisce righe, quindi e' vietato
      r.ok = false;
      r.locked = true;
      String op = t.isEmpty() ? bo : t;
      r.message = b.isLocked()
          ? mvsedit.control.ViewPolicy.deniedLocked(op)
          : mvsedit.control.ViewPolicy.denied(op);
      return r;
    }
    int topN = 0;
    boolean textEntry = false;
    if (!t.isEmpty()) {
      if (t.equals("I")) topN = 1;
      else if (t.startsWith("I") && t.substring(1).matches("\\d+")) topN = Integer.parseInt(t.substring(1));
      else if (t.equals("TE")) { textEntry = true; topN = Math.max(1, teRows); }
      else if (t.startsWith("TE") && t.substring(2).matches("\\d+")) {
        textEntry = true; topN = Integer.parseInt(t.substring(2));
      } else { r.ok = false; r.message = invalidTop(topEdit); return r; }
      if (topN < 1) { r.ok = false; r.message = invalidTop(topEdit); return r; }
    }
    if (!bo.isEmpty()) {
      r.ok = false; r.message = "Invalid prefix '" + botEdit.trim() + "' on Bottom of Data (B targets C/M lines)"; return r;
    }
    // un solo blocco pendente: un I/TE sul marcatore chiude quello ancora aperto
    closePendingBlocks(b);
    b.snapshot();
    if (textEntry) {
      TextEntry.start(b, -1, topN); // n entry rows at the very top (before line 1)
    } else {
      boolean single = topN == 1 && t.equals("I"); // bare I: continuation
      boolean multi = topN > 1;                     // I[n]: whole batch pending
      for (int k = 0; k < topN; k++) {
        Line nl = blankLine(b);
        b.getProfile().mask.applyTo(nl, b.getLrecl()); // empty data set: first line = mask
        if (single) nl.setPendingInsert(true);
        else if (multi) { nl.setPendingInsert(true); nl.setPendingMulti(true); }
        b.getLines().add(0, nl);
      }
    }
    // With software tabs the caret of the fresh pending line starts on the
    // first tab field (mask-only inserts keep column 0, as before). A TE area
    // puts the caret at the left bound, like TE on a data row.
    int caret;
    if (textEntry) caret = Math.max(0, Math.max(1, b.getProfile().leftBound) - 1);
    else caret = topN > 0 ? InsertPending.firstTabColumn(b.getProfile().tabs, b.line(0).getText()) : -1;
    if (caret < 0) caret = 0;
    b.setCursorRow(0);
    b.setCursorCol(caret);
    b.setTopLine(0);
    r.cursorRow = 0; r.cursorCol = caret;
    r.message = textEntry ? "Text entry mode: type, Enter ends it"
        : topN + (topN == 1 ? " line inserted" : " lines inserted");
    b.touch();
    b.clamp();
    return r;
  }

  private static String invalidTop(String raw) {
    return "Invalid prefix '" + (raw == null ? "" : raw.trim())
        + "' on Top of Data (I[n]/TE[n] only, A targets C/M lines)";
  }

  private static Line blankLine(Buffer b) {
    return new Line("");
  }

  /**
   * CUT source: the rows selected by C/CC/M/MM marks, using the same block
   * pairing as {@link #apply} (CC/MM pair, else a single C[n]/M[n]). Any other
   * mark is rejected. {@code move} is true for M/MM. Headless-testable.
   */
  public static class CutSource {
    public boolean ok = true;
    public String message = "";
    public final List<Integer> rows = new ArrayList<>();
    public boolean move;
  }

  public static CutSource cutSource(Map<Integer, String> prefixMap) {
    CutSource cs = new CutSource();
    Map<Integer, String> commands = withoutEmpty(prefixMap);
    if (commands.isEmpty()) { cs.ok = false; cs.message = "CUT: mark C/CC/M/MM lines first"; return cs; }
    List<Integer> cc = new ArrayList<>(), mm = new ArrayList<>(), sc = new ArrayList<>(), sm = new ArrayList<>();
    for (Map.Entry<Integer, String> e : commands.entrySet()) {
      PrefixParser.Parsed p = PrefixParser.parse(e.getValue());
      if (!p.valid) { cs.ok = false; cs.message = "Invalid prefix '" + e.getValue() + "'"; return cs; }
      switch (p.op) {
        case "CC": cc.add(e.getKey()); break;
        case "MM": mm.add(e.getKey()); break;
        case "C": sc.add(e.getKey()); break;
        case "M": sm.add(e.getKey()); break;
        default: cs.ok = false; cs.message = "CUT accepts only C/CC/M/MM marks"; return cs;
      }
    }
    int f, t;
    int groups = (cc.isEmpty() ? 0 : 1) + (mm.isEmpty() ? 0 : 1)
        + (sc.isEmpty() ? 0 : 1) + (sm.isEmpty() ? 0 : 1);
    if (groups > 1 || cc.size() > 2 || mm.size() > 2 || sc.size() > 1 || sm.size() > 1) {
      cs.ok = false;
      cs.message = "CUT: specify one block of C/CC/M/MM marks";
      return cs;
    }
    if (!cc.isEmpty()) {
      cc.sort(Integer::compareTo);
      f = cc.get(0); t = cc.size() >= 2 ? cc.get(1) : f; cs.move = false;
    } else if (!mm.isEmpty()) {
      mm.sort(Integer::compareTo);
      f = mm.get(0); t = mm.size() >= 2 ? mm.get(1) : f; cs.move = true;
    } else if (!sc.isEmpty()) {
      sc.sort(Integer::compareTo);
      f = sc.get(0); PrefixParser.Parsed p = PrefixParser.parse(commands.get(f)); t = f + (p.count <= 0 ? 1 : p.count) - 1; cs.move = false;
    } else if (!sm.isEmpty()) {
      sm.sort(Integer::compareTo);
      f = sm.get(0); PrefixParser.Parsed p = PrefixParser.parse(commands.get(f)); t = f + (p.count <= 0 ? 1 : p.count) - 1; cs.move = true;
    } else {
      cs.ok = false; cs.message = "CUT: mark C/CC/M/MM lines first"; return cs;
    }
    for (int i = f; i <= t; i++) cs.rows.add(i);
    return cs;
  }

  /**
   * Drops the blank prefix cells (empty or spaces): typing or erasing a command
   * leaves an empty string that is not a command and must not stop the batch.
   */
  static Map<Integer, String> withoutEmpty(Map<Integer, String> prefixMap) {
    Map<Integer, String> out = new LinkedHashMap<>();
    if (prefixMap == null) return out;
    for (Map.Entry<Integer, String> e : prefixMap.entrySet())
      if (e.getValue() != null && !e.getValue().trim().isEmpty()) out.put(e.getKey(), e.getValue());
    return out;
  }

  /** Block rows in ascending order (input maps are unordered HashMaps). */
  private List<Integer> keysOf(Map<Integer, PrefixParser.Parsed> ops, String op) {
    List<Integer> out = new ArrayList<>();
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet())
      if (e.getValue().op.equals(op)) out.add(e.getKey());
    out.sort(Integer::compareTo);
    return out;
  }
  private int cnt(PrefixParser.Parsed p, int dflt) { return p.count <= 0 ? dflt : p.count; }

  /** .name label definitions: session bookmarks (unique: redefine moves the label). @return last message or "". */
  private String applyLabels(Buffer b, Map<Integer, PrefixParser.Parsed> ops) {
    String msg = "";
    for (Map.Entry<Integer, PrefixParser.Parsed> e : new ArrayList<>(ops.entrySet())) {
      if (!e.getValue().op.equals("LABELDEF")) continue;
      int idx = e.getKey();
      String name = e.getValue().name;
      if (idx >= 0 && idx < b.size() && name != null && !name.isEmpty()) {
        for (int i = 0; i < b.size(); i++) if (name.equals(b.label(i))) b.setLabel(i, null);
        b.setLabel(idx, name);
        msg = "Label ." + name + " set on line " + (idx + 1);
      }
    }
    ops.entrySet().removeIf(e -> e.getValue().op.equals("LABELDEF"));
    return msg;
  }

  private String applyDelete(Buffer b, Map<Integer, PrefixParser.Parsed> ops) {
    // Intervalli chiusi [from, to]. I DD si accoppiano in ordine di riga
    // (primo-secondo, terzo-quarto, ...): l'unione dei blocchi e' la stessa
    // della vecchia ricerca del "DD successivo", ma senza il confronto
    // quadratico che bloccava i blocchi da milioni di righe.
    List<int[]> ranges = new ArrayList<>();
    List<Integer> dd = keysOf(ops, "DD");
    dd.sort(Integer::compareTo);
    for (int i = 0; i + 1 < dd.size(); i += 2)
      ranges.add(new int[] {dd.get(i), dd.get(i + 1)});
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet()) {
      if (!e.getValue().op.equals("D")) continue;
      int n = cnt(e.getValue(), 1);
      ranges.add(new int[] {e.getKey(), e.getKey() + n - 1});
    }
    ops.entrySet().removeIf(e -> e.getValue().op.equals("DD") || e.getValue().op.equals("D"));
    if (ranges.isEmpty()) return "";

    ranges.sort((x, y) -> Integer.compare(x[0], y[0]));
    List<int[]> merged = new ArrayList<>();
    for (int[] r : ranges) {
      if (r[0] < 0) r[0] = 0;
      if (!merged.isEmpty() && r[0] <= merged.get(merged.size() - 1)[1] + 1) {
        int[] last = merged.get(merged.size() - 1);
        if (r[1] > last[1]) last[1] = r[1];
      } else {
        merged.add(r);
      }
    }

    // Dal basso: gli indici dei blocchi sopra non cambiano.
    long deleted = 0;
    boolean undoDropped = false;
    for (int k = merged.size() - 1; k >= 0; k--) {
      int from = merged.get(k)[0];
      int to = Math.min(merged.get(k)[1], b.size() - 1);
      if (to < from) continue;
      int count = to - from + 1;
      deleted += count;
      if (!b.removeRows(from, count)) undoDropped = true;
    }
    if (deleted == 0) return "";
    return deleted + (deleted == 1 ? " line deleted" : " lines deleted")
        + (undoDropped ? " - too large for UNDO" : "");
  }

  /** Nearest same-op row above start (input maps are unordered HashMaps). */
  private int blockEnd(Map<Integer, PrefixParser.Parsed> ops, int start, String op) {
    int end = -1;
    for (int k : ops.keySet()) if (k > start && ops.get(k).op.equals(op) && (end < 0 || k < end)) end = k;
    return end < 0 ? start : end;
  }

  private void applyExclude(Buffer b, Map<Integer, PrefixParser.Parsed> ops) {
    for (Map.Entry<Integer, PrefixParser.Parsed> e : new ArrayList<>(ops.entrySet())) {
      String op = e.getValue().op;
      int idx = e.getKey();
      if (op.equals("X") || op.equals("XX")) {
        int n = op.equals("X") ? cnt(e.getValue(), 1) : 1;
        if (op.equals("XX")) { int to = blockEnd(ops, idx, "XX"); for (int i = idx; i <= to && i < b.size(); i++) b.setExcluded(i, true); }
        else for (int i = 0; i < n && idx + i < b.size(); i++) b.setExcluded(idx + i, true);
      } else if (op.equals("S") || op.equals("SS") || op.equals("F") || op.equals("L")) {
        // S/SS un-exclude. F/L belong on the "not Displayed" row, where
        // GapCommands expands them to S on the first/last n hidden rows; on a
        // data row they just un-exclude that row.
        if (op.equals("SS")) { int to = blockEnd(ops, idx, "SS"); for (int i = idx; i <= to && i < b.size(); i++) b.setExcluded(i, false); }
        else if (idx < b.size()) b.setExcluded(idx, false);
      }
    }
    ops.entrySet().removeIf(e -> { String o = e.getValue().op; return o.equals("X")||o.equals("XX")||o.equals("S")||o.equals("SS")||o.equals("F")||o.equals("L"); });
  }

  /**
   * HX[n] / HXX: flip the hexadecimal display of the marked records. This is a
   * screen-only attribute (never a file change, never dirty, no undo entry).
   * Both commands toggle: if the first marked record is already shown in hex,
   * the whole marked range turns the display off, otherwise it turns it on.
   * The full range shares the state of its first record, so a block is either
   * displayed or cleared as a whole.
   */
  private void applyHex(Buffer b, Map<Integer, PrefixParser.Parsed> ops) {
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet()) {
      if (!e.getValue().op.equals("HX")) continue;
      int from = e.getKey();
      toggleHex(b, from, from + cnt(e.getValue(), 1) - 1);
    }
    List<Integer> hxx = keysOf(ops, "HXX");
    for (int i = 0; i + 1 < hxx.size(); i += 2)
      toggleHex(b, hxx.get(i), hxx.get(i + 1));
    ops.entrySet().removeIf(e -> e.getValue().op.equals("HX") || e.getValue().op.equals("HXX"));
  }

  /** Set rows {@code from..to} to the opposite of the first row's hex state. */
  private static void toggleHex(Buffer b, int from, int to) {
    if (from < 0 || from >= b.size()) return;
    boolean on = !b.isHex(from);
    int last = Math.min(to, b.size() - 1);
    for (int i = from; i <= last; i++) b.setHex(i, on);
  }

  /**
   * Applies single and block shifts. {@code <}/{@code >} are data shifts,
   * {@code (}/{@code )} are column shifts; the doubled forms shift a block.
   * @return an error message, or "" when every requested shift completed.
   */
  private String applyShift(Buffer b, Map<Integer, PrefixParser.Parsed> ops) {
    boolean incomplete = false;
    for (Map.Entry<Integer, PrefixParser.Parsed> e : new ArrayList<>(ops.entrySet())) {
      String op = e.getValue().op;
      int idx = e.getKey();
      if (idx < 0 || idx >= b.size()) continue;
      if (op.equals("<") || op.equals(">") || op.equals("(") || op.equals(")")) {
        int n = e.getValue().hasCount && e.getValue().count > 0 ? e.getValue().count : 2;
        if (shiftLine(b, idx, op, n)) incomplete = true;
      }
    }
    String msg = "";
    String[] blocks = {"<<", ">>", "((", "))"};
    for (String block : blocks) {
      List<Integer> marks = keysOf(ops, block);
      for (int i = 0; i + 1 < marks.size(); i += 2) {
        int from = marks.get(i), to = marks.get(i + 1);
        int n = blockAmount(ops.get(from), ops.get(to));
        if (n < 0) { msg = "Conflicting shift amounts"; continue; }
        String one = block.substring(0, 1); // <, >, (, )
        for (int row = from; row <= to && row < b.size(); row++)
          if (row >= 0 && shiftLine(b, row, one, n)) incomplete = true;
      }
    }
    ops.entrySet().removeIf(e -> {
      String o = e.getValue().op;
      return o.equals("<") || o.equals(">") || o.equals("(") || o.equals(")")
          || o.equals("<<") || o.equals(">>") || o.equals("((") || o.equals("))");
    });
    return !msg.isEmpty() ? msg : incomplete ? "Data shifting incomplete" : "";
  }

  /** Shift amount on the two block marks; -1 when the two explicit amounts conflict. */
  private int blockAmount(PrefixParser.Parsed first, PrefixParser.Parsed last) {
    int a = first != null && first.hasCount && first.count > 0 ? first.count : 2;
    int b = last != null && last.hasCount && last.count > 0 ? last.count : 2;
    boolean aGiven = first != null && first.hasCount && first.count > 0;
    boolean bGiven = last != null && last.hasCount && last.count > 0;
    if (aGiven && bGiven && a != b && a != 2 && b != 2) return -1;
    if (aGiven && a != 2) return a;
    if (bGiven && b != 2) return b;
    return 2;
  }

  /** @return true when a data shift could not be completed ({@code ==ERR>}). */
  private boolean shiftLine(Buffer b, int idx, String op, int n) {
    Line l = b.line(idx);
    String text = l.getText();
    int left = b.getProfile().leftBound;
    int right = b.getProfile().rightBound;
    int width = b.dataWidth();
    if (op.equals("<") || op.equals(">")) {
      boolean rightward = op.equals(">");
      ShiftOps.DataResult r = ShiftOps.dataShift(text, left, right, n, rightward, width);
      String out = r.text;
      b.setText(idx, out);
      if (r.incomplete) l.setChangeFlag("==ERR>");
      return r.incomplete;
    }
    boolean rightward = op.equals(")");
    b.setText(idx, ShiftOps.columnShift(text, left, right, n, rightward, width));
    return false;
  }

  /**
   * Upper/lower case. {@code UC}/{@code LC} convert the marked row and the
   * next {@code n-1} rows (a bare command converts one row); {@code UCC}/
   * {@code LCC} convert the inclusive block between their two marks. The two
   * spellings {@code UCUC}/{@code LCLC} are already normalized to the block op
   * by {@link PrefixParser}. One undo step covers the whole batch.
   */
  private void applyCase(Buffer b, Map<Integer, PrefixParser.Parsed> ops) {
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet()) {
      String op = e.getValue().op;
      int idx = e.getKey();
      if (idx < 0 || idx >= b.size()) continue;
      if (op.equals("UC") || op.equals("LC"))
        convertCase(b, idx, idx + cnt(e.getValue(), 1) - 1, op.equals("UC"));
    }
    for (String block : new String[] {"UCC", "LCC"}) {
      List<Integer> marks = keysOf(ops, block);
      for (int i = 0; i + 1 < marks.size(); i += 2)
        convertCase(b, marks.get(i), marks.get(i + 1), block.equals("UCC"));
    }
    ops.entrySet().removeIf(e -> {
      String op = e.getValue().op;
      return op.equals("UC") || op.equals("LC") || op.equals("UCC") || op.equals("LCC");
    });
  }

  /** Convert rows {@code from..to} (inclusive, clamped); {@code upper} picks the direction. */
  private static void convertCase(Buffer b, int from, int to, boolean upper) {
    int first = Math.max(0, from);
    int last = Math.min(to, b.size() - 1);
    for (int row = first; row <= last; row++) {
      String text = b.text(row);
      b.setText(row, upper ? text.toUpperCase(Locale.ROOT) : text.toLowerCase(Locale.ROOT));
    }
  }

  /** Caret requested by the {@code TS} line command: the head line (its text is
   *  the part before the cut) and the split column. {@code head == null} when no
   *  TS ran. */
  private static final class SplitCaret {
    Line head;
    int col;
  }

  /**
   * Insert I/TE/TF lines and split TS lines. A bare I (one line) is the
   * single-line insert sequence; I[n] with n &gt; 1 leaves the whole batch
   * pending.
   *
   * <p>{@code TS[n]} is the ISPF text split: the marked line is cut at the caret
   * (row {@code splitRow}, column {@code splitCol}; other rows cut at 0, moving
   * the whole line down), and n pending blank lines are inserted between the two
   * halves. Typing on those rows and pressing Enter keeps them as real lines,
   * leaving them blank deletes them (the I[n] batch finalization). The first
   * inserted pending line is returned for caret placement; {@code split}
   * receives the head line of a TS.
   *
   * <p>Everything runs bottom-up, so every mark keeps pointing at its own row
   * even when a split above it has already added lines.
   */
  private Line applyInsert(Buffer b, Map<Integer, PrefixParser.Parsed> ops,
      int splitRow, int splitCol, SplitCaret split) {
    List<Integer> ins = new ArrayList<>();
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet()) {
      String op = e.getValue().op;
      if (op.equals("I") || op.equals("TS")) ins.add(e.getKey());
    }
    ins.sort((x, y) -> y - x);
    Line pending = null;
    mvsedit.model.Mask mask = b.getProfile().mask;
    for (int idx : ins) {
      if (idx < 0 || idx >= b.size()) continue;
      PrefixParser.Parsed p = ops.get(idx);
      if (p.op.equals("TS")) { // text split: head stays, n blank rows, tail below
        TextSplit.Split s = TextSplit.split(b.line(idx).getText(), idx == splitRow ? splitCol : 0);
        Line head = b.line(idx);
        b.setText(idx, s.head);
        int n = Math.max(1, cnt(p, 1));
        for (int i = 0; i < n; i++) {
          Line nl = new Line("");
          mask.applyTo(nl, b.getLrecl()); // the mask is the template of the new rows
          nl.setPendingInsert(true);
          nl.setPendingMulti(true); // the next Enter drops it when left blank
          b.getLines().add(idx + 1 + i, nl);
        }
        Line tail = new Line(s.tail);
        // the tail line starts from the mask and the moved text keeps its columns
        mask.applyOver(tail, s.head.length(), b.getLrecl());
        b.getLines().add(idx + 1 + n, tail);
        split.head = head;
        split.col = s.head.length();
        continue;
      }
      int n = cnt(p, 1);
      boolean single = p.op.equals("I") && !p.hasCount;        // bare I: continuation
      boolean multi = p.op.equals("I") && p.hasCount && n > 1; // I[n]: batch pending
      for (int i = 0; i < n; i++) {
        Line nl = new Line("");
        mask.applyTo(nl, b.getLrecl()); // I / I[n] rows start from the mask
        if (single || multi) {
          nl.setPendingInsert(true);
          nl.setPendingMulti(multi);
          if (pending == null) pending = nl; // topmost inserted line gets the caret
        }
        b.getLines().add(Math.min(idx + 1 + i, b.size()), nl);
      }
    }
    ops.entrySet().removeIf(e -> { String o = e.getValue().op; return o.equals("I")||o.equals("TS"); });
    return pending;
  }

  /** True when the batch starts a new pending block: {@code I}, {@code I[n]},
   *  {@code TS} or {@code TE}. Such a batch first closes the block still open. */
  private static boolean startsPendingBlock(Map<Integer, PrefixParser.Parsed> ops) {
    for (PrefixParser.Parsed p : ops.values())
      if (p.op.equals("I") || p.op.equals("TS") || p.op.equals("TE")) return true;
    return false;
  }

  /**
   * Chiude il blocco pendente ancora aperto: al massimo un blocco (area
   * {@code TE}, batch {@code I[n]}/{@code TS} oppure {@code I} singolo) puo'
   * restare in sospeso. L'area TE viene prima rifluita (le sue righe sono anche
   * {@code pendingMulti}: {@link InsertPending#finalizeMulti} le tratterebbe
   * come inserimenti vuoti), poi il batch {@code I[n]}/{@code TS} viene
   * finalizzato e infine l'eventuale {@code I} singolo viene eliminato se
   * intatto o consolidato se contiene testo.
   */
  /**
   * Chiude il blocco pendente eventualmente aperto (area {@code TE}, batch
   * {@code I[n]}/{@code TS} oppure {@code I} singolo). Serve ai comandi
   * primari CUT/PASTE, che devono operare su righe consolidate.
   */
  public static void closePending(Buffer b) {
    if (b != null) closePendingBlocks(b);
  }

  /**
   * Chiude il blocco pendente e riancora le marche dei comandi primari alle
   * proprie {@link Line}, restituendo una nuova mappa con gli indici aggiornati.
   * Le marche la cui riga e' sparita vengono scartate.
   */
  public static Map<Integer, String> closePendingAndRemap(Buffer b, Map<Integer, String> marks) {
    Map<Integer, String> out = new LinkedHashMap<>();
    if (b == null || marks == null) return out;
    List<Integer> keys = new ArrayList<>(marks.keySet());
    List<Line> anchors = new ArrayList<>(keys.size());
    for (Integer k : keys) anchors.add(k != null && k >= 0 && k < b.size() ? b.line(k) : null);
    closePendingBlocks(b);
    for (int i = 0; i < keys.size(); i++) {
      Line anchor = anchors.get(i);
      int at = anchor == null ? -1 : b.indexOf(anchor);
      if (at >= 0) out.put(at, marks.get(keys.get(i)));
    }
    return out;
  }

  private static void closePendingBlocks(Buffer b) {
    // VIEW o EDIT bloccato: chiudere un blocco pendente modifica le righe, quindi
    // non e' un effetto collaterale ammesso (CUT/COPY/CREATE devono solo copiare)
    if (b == null || !b.isEditable()) return;
    int left = Math.max(1, b.getProfile().leftBound);
    int right = Math.max(left, b.getProfile().rightBound);
    if (TextEntry.area(b) != null) TextEntry.finish(b, left, right);
    InsertPending.finalizeMulti(b, b.getCursorRow(), b.getCursorCol());
    String tpl = b.getProfile().mask.template(b.getLrecl());
    // Solo le righe pendenti, dall'indice cache: scorrere tutto il buffer a
    // ogni CUT/PASTE o I[n] costerebbe O(file) in EDIT su disco. Gli indici
    // sono crescenti e la rimozione va dal basso, cosi' restano validi.
    int[] pending = b.pendingRows();
    List<Integer> drop = new ArrayList<>(); // indici decrescenti
    for (int k = pending.length - 1; k >= 0; k--) {
      int i = pending[k];
      if (i < 0 || i >= b.size()) continue;
      Line l = b.line(i);
      if (!l.isPendingInsert()) continue;
      if (InsertPending.untouched(l.getText(), tpl)) drop.add(i);
      else { l.setPendingInsert(false); l.setPendingMulti(false); }
    }
    for (int k = 0; k < drop.size(); ) { // una removeRows per intervallo
      int hi = drop.get(k), lo = hi, j = k + 1;
      while (j < drop.size() && drop.get(j) == lo - 1) { lo = drop.get(j); j++; }
      b.removeRows(lo, hi - lo + 1);
      k = j;
    }
  }

  /**
   * Riscrive le chiavi di {@code ops}/{@code commands} dopo che la chiusura del
   * blocco precedente ha spostato le righe: ogni comando segue la propria
   * {@link Line} (identita', non indice). Un comando la cui riga e' sparita
   * (era una riga pendente chiusa) viene scartato.
   */
  private static void remapRows(Buffer b, Map<Integer, PrefixParser.Parsed> ops,
      Map<Integer, String> commands, List<Line> anchors) {
    Map<Integer, PrefixParser.Parsed> newOps = new LinkedHashMap<>();
    Map<Integer, String> newCommands = new LinkedHashMap<>();
    int i = 0;
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet()) {
      Line anchor = anchors.get(i++);
      int at = anchor == null ? -1 : b.indexOf(anchor);
      if (at < 0) continue;
      newOps.put(at, e.getValue());
      String raw = commands.get(e.getKey());
      if (raw != null) newCommands.put(at, raw);
    }
    ops.clear();
    ops.putAll(newOps);
    commands.clear();
    commands.putAll(newCommands);
  }

  /** Caret/message requested by the TE/TF text operations. */
  private static final class TextOps {
    int cursorRow = -1;
    int cursorCol = -1;
    String message = "";
  }

  /**
   * {@code TE} (text entry) and {@code TF} (text flow). Both can change the row
   * count, so they run bottom-up like the inserts. TE closes an open entry area
   * first (one area at a time) and inserts the new one below the marked line;
   * TF flows the paragraph that starts on the marked line up to the requested
   * column (the right bound when no number is typed).
   */
  private TextOps applyTextOps(Buffer b, Map<Integer, PrefixParser.Parsed> ops, int teRows) {
    TextOps r = new TextOps();
    List<Integer> rows = new ArrayList<>();
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet()) {
      String op = e.getValue().op;
      if (op.equals("TE") || op.equals("TF")) rows.add(e.getKey());
    }
    rows.sort((x, y) -> y - x);
    int left = Math.max(1, b.getProfile().leftBound);
    int right = Math.max(left, b.getProfile().rightBound);
    for (int idx : rows) {
      if (idx < 0 || idx >= b.size()) continue;
      PrefixParser.Parsed p = ops.get(idx);
      if (p.op.equals("TF")) {
        int col = TextFlow.column(p.count, p.hasCount, left, right);
        TextFlow.Result f = TextFlow.flow(b, idx, left, right, col);
        if (r.message.isEmpty() && !f.message.isEmpty()) r.message = f.message;
        r.cursorRow = f.row;
        r.cursorCol = f.col;
      } else {
        TextEntry.finish(b, left, right); // one text entry area at a time
        int n = p.hasCount ? Math.max(1, p.count) : Math.max(1, teRows);
        r.cursorRow = TextEntry.start(b, idx, n);
        r.cursorCol = Math.max(0, left - 1);
        r.message = "Text entry mode: type, Enter ends it";
      }
    }
    ops.entrySet().removeIf(e -> e.getValue().op.equals("TE") || e.getValue().op.equals("TF"));
    return r;
  }

  private void applyCopyMove(Buffer b, Map<Integer, PrefixParser.Parsed> ops,
      List<Integer> cc, List<Integer> mm, List<Integer> rr,
      List<Target> targets, List<Integer> sC, List<Integer> sM) {
    // sources: a CC/MM block serves every destination (ISPF OK/OOK multiple
    // targets), else the single C[n]/M[n] marks are consumed in file order
    // (all C first, then M), one per destination
    Source block = null;
    if (!cc.isEmpty() || !mm.isEmpty()) {
      boolean move = cc.isEmpty();
      block = source(b, move ? mm : cc, move);
    }
    int ci = 0, mi = 0;
    for (Target t : targets) {
      if (block != null) { t.source = block; continue; }
      if (ci < sC.size()) { int f = sC.get(ci++); t.source = source(b, ops, f, false); }
      else if (mi < sM.size()) { int f = sM.get(mi++); t.source = source(b, ops, f, true); }
    }

    // overlays first: they only change text, never the row count
    Set<Integer> receiving = new LinkedHashSet<>();
    for (Target t : targets)
      if (t.overlay && t.source != null) overlayAt(b, t, receiving);

    // M/MM: the whole source leaves, but a row that is also a receiving line
    // stays (moving a line onto itself does not delete it)
    java.util.TreeSet<Integer> remove = new java.util.TreeSet<>();
    for (Target t : targets)
      if (t.source != null && t.source.move)
        for (int r : t.source.rows) if (!receiving.contains(r)) remove.add(r);
    // Le righe da togliere sono per lo piu' contigue (un blocco CC/MM o M[n]):
    // si tolgono a gruppi con Buffer.removeRows, dal basso, invece di una
    // `getLines().remove` per riga (quadratico su un file grande). L'insieme
    // `remove` resta quello originale: serve sotto per correggere gli indici
    // dei target dopo le cancellazioni.
    List<int[]> groups = new ArrayList<>();
    for (int idx : remove) {
      if (idx < 0 || idx >= b.size()) continue;
      if (!groups.isEmpty()) {
        int[] last = groups.get(groups.size() - 1);
        if (idx == last[1] + 1) { last[1] = idx; continue; }
      }
      groups.add(new int[] {idx, idx});
    }
    for (int g = groups.size() - 1; g >= 0; g--) {
      int[] run = groups.get(g);
      b.removeRows(run[0], run[1] - run[0] + 1);
    }

    // A/B inserts bottom-up, with the row numbers shifted by the removals
    List<Target> inserts = new ArrayList<>();
    for (Target t : targets) if (!t.overlay && t.source != null) inserts.add(t);
    inserts.sort((x, y) -> Integer.compare(y.row, x.row));
    for (Target t : inserts) {
      int base = t.row - remove.headSet(t.row).size();
      int at = Math.max(0, Math.min(t.after ? base + 1 : base, b.size()));
      for (int r = 0; r < t.lines; r++)
        for (Line l : t.source.lines) b.getLines().add(Math.min(at++, b.size()), l.clone());
    }

    // R[n] repeats its line n times right after it; RR[n] repeats the block
    // n times right after its last line, bottom-up so earlier indices stay
    // valid (rr is sorted, count is even)
    for (Map.Entry<Integer, PrefixParser.Parsed> e : ops.entrySet()) {
      if (e.getValue().op.equals("R")) {
        int idx = e.getKey(), n = cnt(e.getValue(), 1);
        for (int i = 0; i < n; i++) b.getLines().add(Math.min(idx + 1 + i, b.size()), b.line(idx).clone());
      }
    }
    for (int p = rr.size() - 2; p >= 0; p -= 2) {
      int from = rr.get(p), to = rr.get(p + 1);
      if (to > from && from >= 0 && from < b.size()) {
        List<Line> blk = new ArrayList<>();
        for (int i = from; i <= to && i < b.size(); i++) blk.add(b.line(i).clone());
        int times = rrTimes(ops.get(from), ops.get(to));
        int at = to + 1;
        for (int r = 0; r < times; r++)
          for (Line l : blk) b.getLines().add(Math.min(at++, b.size()), l.clone());
      }
    }
  }

  /**
   * How many times an RR pair repeats its block: the count typed on the first
   * mark wins, else the one on the last mark (usually both carry the same
   * number), else 1 - ISPF: RR and RR1 repeat the block once.
   */
  private static int rrTimes(PrefixParser.Parsed first, PrefixParser.Parsed last) {
    if (first != null && first.hasCount && first.count > 0) return first.count;
    if (last != null && last.hasCount && last.count > 0) return last.count;
    return 1;
  }

  /** Clone a CC/MM block (first two marks) for the destinations. */
  private static Source source(Buffer b, List<Integer> marks, boolean move) {
    Source s = new Source();
    s.move = move;
    int f = marks.get(0), t = blockEnd2(marks, f);
    for (int i = f; i <= t && i < b.size(); i++) {
      if (i < 0) continue;
      s.lines.add(b.line(i).clone());
      s.rows.add(i);
    }
    return s;
  }

  /** Clone a single C[n]/M[n] source: n lines starting at its mark. */
  private static Source source(Buffer b, Map<Integer, PrefixParser.Parsed> ops, int from, boolean move) {
    Source s = new Source();
    s.move = move;
    int n = cntOf(ops, from);
    for (int i = 0; i < n && from + i < b.size(); i++) {
      s.lines.add(b.line(from + i).clone());
      s.rows.add(from + i);
    }
    return s;
  }

  /**
   * Overlay the source lines on the receiving rows: ISPF repeats the source
   * when the destination is longer and ignores the extra source lines when it
   * is shorter. The merge fills only the blank destination characters inside
   * the current column boundaries (see {@link OverlayMerge}).
   */
  private static void overlayAt(Buffer b, Target t, Set<Integer> receiving) {
    if (t.source.lines.isEmpty()) return;
    int left = b.getProfile().leftBound, right = b.getProfile().rightBound;
    for (int i = 0; i < t.lines; i++) {
      int row = t.row + i;
      if (row < 0 || row >= b.size()) continue;
      b.setText(row, OverlayMerge.merge(b.text(row),
          t.source.lines.get(i % t.source.lines.size()).getText(), left, right));
      receiving.add(row);
    }
  }

  private static int blockEnd2(List<Integer> pts, int start) {
    // block spans contiguous entries in the source list? use first..second occurrence
    if (pts.size() >= 2) return pts.get(1);
    return start;
  }
}
