package mvsedit.primary;

import mvsedit.edit.TrimText;
import mvsedit.io.disk.DiskEditSession;
import mvsedit.io.disk.SwapLocation;
import mvsedit.model.*;
import mvsedit.scroll.ScrollEngine;
import mvsedit.view.HexView;
import mvsedit.view.VisibleLines;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Executes primary (command-line) commands. Returns message for status line.
 * lastFind/lastChange support '=' repeat and RFIND/RCHANGE.
 */
public class PrimaryEngine {
  private final ScrollEngine scroll = new ScrollEngine();
  public String lastFind = null;
  public int lastHit = -1;
  /** Single-hit FIND position (data column + matched length), for RFIND
   *  continuation. findFresh gates the controller highlight (one exec only). */
  public int findCol = -1, findLen = 0;
  public boolean findFresh = false;
  /** After CHANGE/RCHANGE the cursor sits at the END of the new text; the mark
   *  still covers [findCol, findCol+findLen-1]. The controller reads this. */
  public boolean cursorAtEnd = false;
  /** Line object that held the last hit: re-resolves the row after a line is
   *  inserted or deleted above it (the plain {@code lastHit} index goes stale). */
  private Line findLine;

  /**
   * Row of the last find hit, re-resolved through the anchored {@link Line}
   * object so the highlight follows the text when rows shift. Returns -1 when
   * the hit line no longer exists, {@code lastHit} when there is no anchor
   * (VIEW, where Line objects do not exist).
   */
  public int hitRow(Buffer b) {
    if (findLine == null || b == null || !b.isEdit()) return lastHit;
    int i = b.indexOf(findLine);
    if (i >= 0) lastHit = i;
    return i;
  }

  /** Remember the line of a fresh hit (EDIT only: VIEW has no Line objects). */
  private void anchorHit(Buffer b, int row) {
    findLine = (b != null && b.isEdit() && row >= 0 && row < b.size()) ? b.line(row) : null;
  }
  /** RFIND hit EOF without a match: next F5 restarts from the top. */
  public boolean bottomArmed = false;
  /** Backward counterpart of bottomArmed: next F5 restarts from the bottom. */
  public boolean topArmed = false;
  /** True when the last search was an EXCLUDE: the next RFIND (F5) hides the
   *  next occurrence too, like ISPF (F5 repeats the last command). */
  private boolean lastExclude = false;
  /** Row hidden by the last EXCLUDE: the next occurrence is looked for after it,
   *  so no occurrence between the two is skipped. */
  private int lastExcludeRow = -1;
  /** FIND column restriction (1-based, -1 = anywhere): match must start there. */
  public int lastFindCol = -1;
  /** Raw string tokens of the last search / last replacement, for '*' repeats. */
  private String lastString1Token, lastString2Token;
  /** Direction an RFIND/RCHANGE continues in (NEXT for NEXT/ALL/FIRST, PREV for LAST/PREV). */
  private FindSpec.Dir lastRepeatDir = FindSpec.Dir.NEXT;
  /** Full operand list kept for RFIND / '=' repeats (null = nothing searched yet).
   *  Re-parsed on every repeat, so a Charset Hex change applies without retyping. */
  private List<String> lastArgs;
  /** Operands of the last CHANGE: while set, RFIND/F5 walks the change chain instead
   *  of repeating a FIND. A fresh FIND/EXCLUDE/SHOW disarms it (RESET FIND does
   *  not: it only turns the highlight off). */
  private List<String> lastChangeArgs;
  /** The CHANGE occurrence F6/RCHANGE would replace: located, not replaced yet. */
  private ChangeSpec pendingChange;
  /** Charset for X'..' (Settings > Charset Hex). */
  private Charset charset = StandardCharsets.ISO_8859_1;
  /** Data lines the panel is showing right now (set by exec/locateChange). Used to
   *  keep the viewport still when a hit is already visible. */
  private int visibleLines = 20;

  /** Avanzamento di una scansione lunga, gia' formattato per la barra di stato. */
  public interface Progress { void progress(String message); }

  /**
   * Controllo di interruzione di una scansione lunga. La UI pompa la coda degli
   * eventi e risponde {@code true} quando l'utente ha premuto Esc; nei test
   * (nessuna pompa installata) la scansione prosegue e arriva a fine file.
   */
  public interface Pump { boolean pump(); }

  /** Righe fra due controlli di interruzione ({@code Esc}). */
  public static final int SCAN_PUMP_ROWS = 1000;

  /** Destinazione degli aggiornamenti durante la scansione (null = nessuno). */
  private Progress progress;
  /** Pompa degli eventi per l'interruzione con Esc (null = nessuna). */
  private Pump pump;

  /** Orologio delle scansioni (nanoTime): i test lo sostituiscono, nessuna attesa. */
  java.util.function.LongSupplier clock = System::nanoTime;
  /** Heap usato dalla guardia SORT: i test lo sostituiscono per forzare l'esterno. */
  java.util.function.LongSupplier heap = Runtime.getRuntime()::maxMemory;
  /** Cartella di swap del SORT esterno in memoria (i test la sostituiscono). */
  java.util.function.Supplier<Path> sortSwapDir = SwapLocation::resolve;

  /**
   * Aggancia la barra di stato: durante FIND/CHANGE su file enormi riceve un
   * testo aggiornato ogni 250 ms (animazione, percentuale, conteggi).
   */
  public void setProgress(Progress p) { this.progress = p; }

  /**
   * Aggancia la pompa degli eventi: ogni {@link #SCAN_PUMP_ROWS} righe la
   * scansione la chiama; {@code true} significa "Esc premuto, fermati qui".
   */
  public void setPump(Pump p) { this.pump = p; }

  /** Change the X'..' decoder live; the next FIND/RFIND picks it up. */
  public void setCharset(Charset cs) { this.charset = cs == null ? StandardCharsets.ISO_8859_1 : cs; }
  public Charset getCharset() { return charset; }

  /** F6/RCHANGE has an occurrence to replace (red mark, cursor sits on string1). */
  public boolean isChangePending() { return pendingChange != null; }
  /** RFIND/F5 walks the change chain until a fresh FIND disarms it. */
  public boolean isChangeArmed() { return lastChangeArgs != null; }

  /** Error text from the last resolveRange (null when the label range resolved). */
  private String rangeError;

  public static class Outcome {
    public boolean ok = true;
    public String message = "";
    public boolean requestExit = false; // END with/without save handled by controller via dirty
    public boolean cancelExit = false;
    /** Comando rifiutato dalla sola lettura (VIEW): il controller blocca la tastiera. */
    public boolean locked = false;
    /** RESET FIND (o RESET senza operandi): togli il mark FIND, la ricerca resta. */
    public boolean findHighlightOff = false;
  }

  public Outcome exec(Buffer b, String rawLine, int pageSize, int pageWidth) {
    Outcome o = new Outcome();
    visibleLines = Math.max(1, pageSize);
    PrimaryParser.Cmd c = PrimaryParser.parse(rawLine);
    String v = c.verb;
    List<String> a = c.args;
    if (v.isEmpty()) { o.message = ""; return o; }
    if (v.equals("=")) v = "RFIND"; // simplified: repeat find
    // LOCK/UNLOCK sono comandi di sessione: hanno un esito proprio e non
    // passano dall'elenco bianco (ne' da applyCaps).
    if (v.equals("LOCK") || v.equals("UNLOCK")) return lockCommand(b, v, a);
    // VIEW / EDIT bloccato: elenco bianco; il rifiuto blocca la tastiera come
    // una cella protetta. Il controllo sta qui perche' qui si conosce il verbo.
    if (!b.isEditable() && !mvsedit.control.ViewPolicy.allowsPrimary(v)) {
      o.ok = false;
      o.locked = true;
      o.message = b.isLocked()
          ? mvsedit.control.ViewPolicy.deniedLocked(v)
          : mvsedit.control.ViewPolicy.denied(v);
      return o;
    }
    findFresh = false; // stale single-hit highlight never survives a new command
    cursorAtEnd = false;
    try {
      switch (v) {
        // --- find / change ---
        case "F": case "FIND": case "RFIND": case "FINDNEXT":
          o.message = doRfind(b, a); break;
        // CHANGE locates (pending); RCHANGE/F6 replaces the located occurrence
        case "C": case "CHA": case "CHG": case "CHANGE":
          o.message = doChange(b, a, o); break;
        case "RCHANGE": case "RCHA": case "RCHG":
          o.message = doApplyChange(b, o); break;
        // EXCLUDE aliases per the ISPF syntax: EXCLUDE EXCLUDED EXC EX X
        case "EXCLUDE": case "EXCLUDED": case "EXC": case "EX": case "X":
          o.message = doExclude(b, a); break;
        // reverse the exclude status: no range = whole file, labela alone = one line
        case "FLIP": doFlip(b, a, o); break;
        case "S": case "SHOW": o.message = doShow(b, a); break;
        // HIDE removes the excluded-lines messages from the display
        case "HIDE": o.message = doHide(b, a, o); break;
        // --- navigation ---
        case "U": case "UP": o.message = doScroll(b, a, pageSize, true, false, o); break;
        case "D": case "DOWN": o.message = doScroll(b, a, pageSize, false, false, o); break;
        case "LEFT": o.message = doHScroll(b, a, pageWidth, true, o); break;
        case "R": case "RIGHT": o.message = doHScroll(b, a, pageWidth, false, o); break;
        case "TOP": case "UPMAX": scroll.top(b); o.message = "Top of data"; break;
        case "BOTTOM": case "DOWNMAX": scroll.bottom(b, pageSize); o.message = "Bottom of data"; break;
        case "L": case "LOC": case "LOCATE": o.message = doLocate(b, a); break;
        case "RESET": case "RES": o.message = doReset(b, a, o); break;
        case "DELETE": case "DEL": o.message = doDelete(b, a, o); break;
        // CUT/PASTE use the internal named buffers and need the panel's prefix marks:
        // the controller handles them; reaching here means they ran without marks.
        case "CUT": case "PASTE":
          o.ok = false; o.message = v + " needs C/CC/M/MM or A/B/O/OO marks on the command row"; break;
        case "RETRIEVE": case "RETR":
          o.message = "RETRIEVE fills the command line with an earlier command (F12)"; break;
        // --- file ---
        // SAVE only reaches here to be recognised: the CONTROLLER writes the file and
        // clears dirty/marks (adapters do it after the write really succeeded). Marking
        // clean here would let END drop the edits after a failed or cancelled save.
        case "SAVE": o.message = ""; break;
        case "END": o.requestExit = true; break; // F3 rule: the controller asks to save
        case "CANCEL": case "CAN": o.cancelExit = true; o.message = ""; break;
        case "UNDO": o.message = b.undo() ? "Undone" : "Nothing to undo"; break;
        // REDO is a clone extension (ISPF has no redo): re-applies the last undo.
        case "REDO": o.message = b.redo() ? "Redone" : "Nothing to redo"; break;
        // --- profile ---
        case "CAPS": o.message = setCaps(b, a); break;
        case "NUM": case "NUMBER": case "NUMBERS": case "SEQ": case "SEQUENCE": o.message = setNumbers(b, a); break;
        case "BOUNDS": case "BNDS": case "BOUND": case "BND": case "BOU":
          o.message = setBounds(b, a); break;
        case "COLS": o.message = "Columns " + fmtCols(b); break;
        case "LRECL": o.message = doLrecl(b, a, pageWidth, o); break;
        case "RENUM": o.message = "RENUM has no effect: no sequence area in free text"; break;
        case "HEX": setHexMode(b, a, o); break;
        case "NULLS": {
          boolean on = toggle(b.getProfile().nulls, a);
          if (on && b.isFixedLrecl()) {
            o.ok = false;
            o.message = "NULLS ON is incompatible with fixed records (padding is 0x00)";
            break;
          }
          b.getProfile().nulls = on;
          o.message = "NULLS " + onoff(on);
          break;
        }
        case "TABS": o.message = setTabs(b, a); break;
        case "PROFILE": o.message = profileStr(b); break;
        case "SORT": o.message = doSort(b, a, o); break;
        case "TRIM": o.message = doTrim(b, a, o); break;
        case "COPY": case "MOVE": case "CREATE": case "REPLACE":
          o.message = v + " needs a file path on the command row"; break;
        case "LABEL": case ".": o.message = doLabel(b, a); break;
        case "SUBMIT": case "PRINT":
          o.message = v + " not supported in clone"; break;
        case "HELP": case "?": o.message = "Key help (F1)"; break;
        default: o.ok = false; o.message = "Invalid command '" + v + "'";
      }
    } catch (Exception ex) {
      o.ok = false; o.message = ex.getMessage() == null ? "Command failed" : ex.getMessage();
    }
    if (b.isEditable() && b.getProfile().caps) applyCaps(b);
    return o;
  }

  /**
   * LOCK / UNLOCK: bloccano o sbloccano un EDIT pulito e non vuoto. In VIEW
   * non hanno effetto (un file VIEW non puo' diventare EDIT); ripetere lo
   * stesso comando e' un no-op informativo. Non toccano dirty ne' l'undo.
   */
  private Outcome lockCommand(Buffer b, String v, List<String> a) {
    Outcome o = new Outcome();
    if (a != null && !a.isEmpty()) {
      o.ok = false;
      o.message = "Invalid " + v + " operand";
      return o;
    }
    if (b.isView()) {
      o.ok = false;
      o.locked = true;
      o.message = v.equals("LOCK")
          ? "LOCK is only available in EDIT (VIEW is already read-only)"
          : "Cannot UNLOCK a VIEW buffer (read-only)";
      return o;
    }
    if (v.equals("LOCK")) {
      if (b.isLocked()) { o.message = "Already locked"; return o; }
      if (b.size() == 0) { o.ok = false; o.message = "Nothing to lock - empty buffer"; return o; }
      if (b.isDirty()) {
        o.ok = false;
        o.message = "File has unsaved changes - SAVE or UNDO before LOCK";
        return o;
      }
      b.setLocked(true);
      o.message = "Locked (read-only until UNLOCK)";
      return o;
    }
    if (!b.isLocked()) { o.message = "Not locked"; return o; }
    b.setLocked(false);
    o.message = "Unlocked";
    return o;
  }

  // ---- implementations ----

  /**
   * FIND / RFIND: with operands it starts a new search, without them it goes
   * on with the last one. After an EXCLUDE the continuation hides the next
   * occurrence as well (ISPF: F5 repeats the last command).
   */
  private String doRfind(Buffer b, List<String> a) {
    boolean repeat = a == null || a.isEmpty();
    return doFind(b, a, repeat && lastExclude, repeat);
  }

  /**
   * EXCLUDE (X): hides the matching line. The search stays in exclude mode, so
   * F5 hides the next occurrence too.
   */
  private String doExclude(Buffer b, List<String> a) {
    return doFind(b, a, true, a == null || a.isEmpty(), "EXCLUDE");
  }

  private String doFind(Buffer b, List<String> a, boolean exclude) {
    return doFind(b, a, exclude, a == null || a.isEmpty());
  }

  private String doFind(Buffer b, List<String> a, boolean exclude, boolean repeat) {
    return doFind(b, a, exclude, repeat, "FIND");
  }

  /** Apre l'avanzamento di una scansione e annuncia subito che e' iniziata. */
  private ScanProgress scan(String verb, int from, int to, ScanProgress.Counters counters) {
    if (progress == null) return null;
    ScanProgress sp = new ScanProgress(verb, (long) to - from + 1, counters, clock.getAsLong());
    progress.progress(sp.message(0, 0, 0)); // la barra di stato non tace fino al primo tick
    return sp;
  }

  /** Aggiorna la barra di stato quando i 250 ms sono passati (non a ogni riga). */
  private void tick(ScanProgress sp, long done, int found, int changed) {
    if (sp == null || (done & 15) != 0) return;
    if (sp.due(clock.getAsLong())) progress.progress(sp.message(done, found, changed));
  }

  /**
   * @param repeat continue an existing search (RFIND, '=' or the change chain):
   *        always NEXT, never wraps on the first press, stops at the bottom and
   *        arms the restart. A fresh search (repeat = false) records its operands
   *        and disarms any pending change chain.
   */
  private String doFind(Buffer b, List<String> a, boolean exclude, boolean repeat, String verb) {
    // F5 during a change chain is "find next for change", not an RFIND
    if (repeat && a != null && a.isEmpty() && !exclude && lastChangeArgs != null) return doChangeNext(b);
    boolean fresh = !repeat;
    // the mode survives into the next RFIND: after an EXCLUDE, F5 hides the
    // next occurrence instead of just locating it
    if (fresh || exclude) lastExclude = exclude;
    List<String> use = a == null || a.isEmpty() ? lastArgs : a;
    if (use == null) return "Nothing to find";
    // re-parsed every time: the current Charset Hex decodes X'..' on each repeat
    FindSpec s = parseSearch(use, exclude, fresh);
    if (s.error != null) { findFresh = false; return s.error; }
    if (fresh) {
      if (!s.matchAll && !s.needle.isEmpty()) lastString1Token = s.display;
      lastArgs = List.copyOf(s.resolvedArgs);
      bottomArmed = false;
      topArmed = false;
      lastChangeArgs = null; // a fresh FIND/EXCLUDE/SHOW disarms a change chain
      pendingChange = null;
      // RFIND/RCHANGE continue in the direction of the original search
      lastRepeatDir = (s.dir == FindSpec.Dir.LAST || s.dir == FindSpec.Dir.PREV)
          ? FindSpec.Dir.PREV : FindSpec.Dir.NEXT;
    }
    lastFind = s.needle;
    lastFindCol = s.startCol;
    FindSpec.Dir dir = repeat ? lastRepeatDir : s.dir;
    if (b.size() == 0) { findFresh = false; return notFoundMsg(s); }
    int[] range = resolveRange(b, s);
    if (range == null) { findFresh = false; return rangeError; }
    if (dir == FindSpec.Dir.ALL || s.matchAll) return findAll(b, s, range, exclude, verb);

    boolean backward = dir == FindSpec.Dir.PREV || dir == FindSpec.Dir.LAST;
    int row, from;
    if (repeat && !backward && bottomArmed) {  // second press restarts from the top
      bottomArmed = false;
      row = range[0];
      from = 0;
    } else if (repeat && backward && topArmed) { // second press restarts from the bottom
      topArmed = false;
      row = range[1];
      from = Integer.MAX_VALUE;
    } else if (dir == FindSpec.Dir.LAST) {     // bottom of the range, then upward
      row = range[1];
      from = Integer.MAX_VALUE;
    } else if (dir == FindSpec.Dir.FIRST) {    // top of the range, then downward
      row = range[0];
      from = 0;
    } else if (dir == FindSpec.Dir.PREV) {     // repeat: from the cursor upward
      if (repeat) {
        row = Math.min(Math.max(b.getCursorRow(), range[0]), range[1]);
        from = b.getCursorCol() - 1;
      } else {                                 // fresh command line: from the bottom
        row = range[1];
        from = Integer.MAX_VALUE;
      }
    } else {                                   // NEXT
      if (repeat) {                            // RFIND: from the cursor downward
        if (exclude && lastExcludeRow >= 0) {  // EXCLUDE next: continue after the hidden line
          row = Math.min(Math.max(lastExcludeRow + 1, range[0]), range[1]);
          from = 0;
        } else {
          row = Math.min(Math.max(b.getCursorRow(), range[0]), range[1]);
          from = nextFrom(b, true);
        }
      } else {                                 // fresh command line: from the top (col 1 included)
        row = range[0];
        from = 0;
      }
    }
    int hit = -1, hitCol = -1;
    ScanProgress sp = backward
        ? scan(exclude ? "EXCLUDE" : verb, range[0], row, ScanProgress.Counters.NONE)
        : scan(exclude ? "EXCLUDE" : verb, row, range[1], ScanProgress.Counters.NONE);
    b.beginScan(); // una FIND che non trova scorre tutto il file: come FIND ALL
    boolean cancelled = false;
    int sincePump = 0;
    try {
      if (backward) {
        for (int i = row; i >= range[0] && hit < 0; i--) {
          if (exclude && b.isExcluded(i)) continue; // EXCLUDE acts on visible lines only
          hitCol = lastMatchAt(b, i, s, i == row ? from : Integer.MAX_VALUE);
          if (hitCol >= 0) hit = i;
          tick(sp, row - i + 1L, 0, 0);
          if (++sincePump >= SCAN_PUMP_ROWS) {
            sincePump = 0;
            if (pump != null && pump.pump()) { cancelled = true; break; }
          }
        }
      } else {
        for (int i = row; i <= range[1] && hit < 0; i++) {
          if (exclude && b.isExcluded(i)) continue; // EXCLUDE acts on visible lines only
          hitCol = matchAt(b, i, s, i == row ? from : 0);
          if (hitCol >= 0) hit = i;
          tick(sp, i - row + 1L, 0, 0);
          if (++sincePump >= SCAN_PUMP_ROWS) {
            sincePump = 0;
            if (pump != null && pump.pump()) { cancelled = true; break; }
          }
        }
      }
    } finally {
      b.endScan();
    }
    if (hit < 0 && cancelled) return verb + " interrupted";
    // A fresh miss is NO string FOUND: only a repeat stops and arms the restart
    // (manual: BOTTOM/TOP OF DATA REACHED first, wrap on the next RFIND/RCHANGE).
    if (hit < 0) {
      if (repeat && !backward) { bottomArmed = true; return "Bottom of data reached"; }
      if (repeat && backward) { topArmed = true; return "Top of data reached"; }
      return notFoundMsg(s);
    }
    lastHit = hit;
    b.setCursorRow(hit);
    b.setCursorCol(Math.max(0, hitCol));
    bottomArmed = false;
    topArmed = false;
    if (exclude) {
      reveal(b, hit); // keep the viewport when the hit is already visible
      b.setExcluded(hit, true);
      lastExcludeRow = hit; // the next EXCLUDE continues after this line
      relocateCursor(b);
      return "Line " + (hit + 1) + " excluded";
    }
    b.setExcluded(hit, false);      // a found row leaves hiding (standard highlight follows)
    reveal(b, hit);                 // scroll only when the hit is off screen
    findCol = hitCol;
    findLen = Math.max(0, FindMatcher.lengthAt(b.text(hit), s, hitCol));
    anchorHit(b, hit);
    findFresh = true;
    return "Found at line " + (hit + 1);
  }

  /** Parse a fresh search, reusing the last string when no string was typed
   *  (FIND ALL / EXCLUDE X after a previous search), and resolving '*'. */
  private FindSpec parseSearch(List<String> use, boolean exclude, boolean fresh) {
    String last1 = lastString1Token;
    FindSpec s = exclude ? FindSpec.parseExclude(use, charset, last1) : FindSpec.parse(use, charset, last1);
    if (fresh && "Nothing to find".equals(s.error) && last1 != null) {
      List<String> w = new ArrayList<>(use);
      w.add(0, last1);
      s = exclude ? FindSpec.parseExclude(w, charset, null) : FindSpec.parse(w, charset, null);
    }
    return s;
  }

  /** ALL: exact occurrence count over the range; cursor + highlight on the first. */
  private String findAll(Buffer b, FindSpec s, int[] range, boolean exclude, String verb) {
    int n = 0, first = -1, firstCol = -1, firstLen = 0;
    Profile p = b.getProfile();
    String label = exclude ? "EXCLUDE ALL" : verb + " ALL";
    // EXCLUDE conta righe nascoste, non occorrenze: nessun "found" nell'avanzamento
    ScanProgress sp = scan(label, range[0], range[1],
        exclude ? ScanProgress.Counters.NONE : ScanProgress.Counters.FOUND);
    b.beginScan(); // full scan: read each row once, no row cache (see Buffer.beginScan)
    boolean cancelled = false;
    try {
      for (int i = range[0]; i <= range[1]; i++) {
        tick(sp, i - range[0], n, 0); // righe gia' lette: il conteggio e' coerente
        if (i > range[0] && (i - range[0]) % SCAN_PUMP_ROWS == 0
            && pump != null && pump.pump()) { cancelled = true; break; }
        boolean hidden = b.isExcluded(i);
        if (exclude && hidden) continue; // count and hide visible lines only
        if (s.xonly && !hidden) continue;
        if (s.nxonly && hidden) continue;
        if (s.matchAll) { // EXCLUDE ALL: no string, every line of the range matches
          b.setExcluded(i, true); lastExcludeRow = i; n++; continue;
        }
        String txt = b.text(i);
        String up = FindMatcher.upperOf(txt, s);
        int at = FindMatcher.firstIn(txt, up, s, 0, p.leftBound, p.rightBound);
        if (at < 0) continue;
        if (exclude) { b.setExcluded(i, true); lastExcludeRow = i; n++; continue; }
        n += countMatches(txt, up, s, p, at);
        if (hidden) b.setExcluded(i, false); // found rows leave hiding
        if (first < 0) {
          first = i; firstCol = at;
          firstLen = Math.max(0, FindMatcher.lengthAt(txt, s, at));
        }
      }
    } finally {
      b.endScan();
    }
    if (n == 0) {
      // interrotta prima di trovare qualcosa: non e' un "not found" definitivo
      return cancelled ? label + " interrupted" : notFoundMsg(s);
    }
    if (exclude) {
      relocateCursor(b);
      return n + " lines excluded" + (cancelled ? " (interrupted)" : "");
    }
    placeHit(b, first, firstCol, firstLen);
    return n + " occurrences" + (cancelled ? " (interrupted)" : "");
  }

  /** Occurrences on one line, starting from the first match {@code at}. */
  private static int countMatches(String txt, String up, FindSpec s, Profile p, int at) {
    int n = 0;
    while (at >= 0) {
      n++;
      int len = FindMatcher.lengthAt(txt, s, at);
      // fixed strings count overlapping occurrences (old behaviour); a regex
      // advances past the whole match so the scan always makes progress
      int from = s.isRegex() ? at + Math.max(1, len) : at + 1;
      if (from > txt.length()) break;
      at = FindMatcher.firstIn(txt, up, s, from, p.leftBound, p.rightBound);
    }
    return n;
  }

  /** .labela/.labelb (and .ZFIRST/.ZLAST) -> inclusive [from,to] line indexes. */
  private int[] resolveRange(Buffer b, FindSpec s) {
    int from = 0, to = b.size() - 1;
    if (s.labela != null) {
      from = findLabel(b, s.labela);
      if (from < 0) { rangeError = "Label ." + s.labela + " not found"; return null; }
    }
    if (s.labelb != null) {
      to = findLabel(b, s.labelb);
      if (to < 0) { rangeError = "Label ." + s.labelb + " not found"; return null; }
    }
    if (from > to) { rangeError = "Label range is reversed"; return null; }
    return new int[] { from, to };
  }

  /**
   * Resolve a label operand (with or without the leading dot). The virtual
   * system labels .ZFIRST and .ZLAST always mean the first/last data line:
   * they are positions, not bookmarks, so no row displays them.
   *
   * @return the 0-based row, or -1 when the label/file has no such line
   */
  static int findLabel(Buffer b, String ref) {
    return Positions.findLabel(b, ref);
  }

  /** RFIND continues past the match we sit on; a new FIND starts after the cursor.
   *  After a change the highlight covers the replacement, so findLen - which may be
   *  0 when string2 is empty - resumes exactly where the new text ends. */
  private int nextFrom(Buffer b, boolean repeat) {
    int cur = b.getCursorCol();
    if (repeat && lastHit == b.getCursorRow() && findCol >= 0) {
      if (cur <= findCol) return findCol + findLen;
      // after a change the cursor sits at the end of the replacement: resume
      // exactly there, or the first character of the new text would be skipped
      if (cur == findCol + findLen) return cur;
    }
    return cur + 1;
  }

  /**
   * Cursor ended up on a hidden row (e.g. X excluded its own line):
   * move to the nearest visible row so it never goes invisible.
   */
  private void relocateCursor(Buffer b) {
    int cur = b.getCursorRow();
    if (cur < 0 || cur >= b.size() || !b.isExcluded(cur)) return;
    int n = cur + 1;
    while (n < b.size() && b.isExcluded(n)) n++;
    if (n >= b.size()) {
      n = cur - 1;
      while (n >= 0 && b.isExcluded(n)) n--;
    }
    if (n >= 0 && n < b.size()) b.setCursorRow(n);
  }

  /** Cursor + viewport + single-hit highlight state for a found match. */
  private void placeHit(Buffer b, int row, int col, int len) {
    lastHit = row;
    b.setCursorRow(row);
    b.setCursorCol(Math.max(0, col));
    b.setExcluded(row, false);      // a found row leaves hiding (also un-hides it for reveal)
    reveal(b, row);
    bottomArmed = false;
    topArmed = false;
    findCol = col; findLen = len; findFresh = true; cursorAtEnd = false;
    anchorHit(b, row);
  }

  /**
   * Keep the viewport as it is when the hit is already on screen; scroll only
   * when it is outside the current window. In that case the found line becomes
   * the SECOND displayed data line (manual), i.e. topLine = row - 1.
   */
  private void reveal(Buffer b, int row) {
    if (isVisible(b, row)) return;
    b.setTopLine(Math.max(0, row - 1));
  }

  /** True when {@code row} is one of the data lines the panel is showing now. */
  private boolean isVisible(Buffer b, int row) {
    int size = b.size();
    if (row < 0 || row >= size) return false;
    int top = Math.max(0, b.getTopLine());
    if (row < top) return false;
    int rows = visibleLines + (top <= 0 ? 1 : 0); // visibleLines = page capacity
    VisibleLines.Win win = VisibleLines.windowFor(b, top, rows);
    return VisibleLines.dataRowIndex(win, row) >= 0;
  }

  /** Absolute column of the first match at/after fromCol, or -1 (X/NX + bounds). */
  private int matchAt(Buffer b, int i, FindSpec s, int fromCol) {
    if (s.xonly && !b.isExcluded(i)) return -1;
    if (s.nxonly && b.isExcluded(i)) return -1;
    if (s.matchAll) return 0; // EXCLUDE ALL: no string, every line of the range matches
    Profile p = b.getProfile();
    return FindMatcher.firstIn(b.text(i), s, fromCol, p.leftBound, p.rightBound);
  }

  /** Absolute column of the last match starting at or before toCol, or -1 (PREV/LAST). */
  private int lastMatchAt(Buffer b, int i, FindSpec s, int toCol) {
    if (s.xonly && !b.isExcluded(i)) return -1;
    if (s.nxonly && b.isExcluded(i)) return -1;
    if (s.matchAll) return 0;
    Profile p = b.getProfile();
    return FindMatcher.lastIn(b.text(i), s, toCol, p.leftBound, p.rightBound);
  }

  /** Miss message, honouring the active column restriction. */
  private String notFoundMsg(FindSpec s) {
    if (s.matchAll) return "No lines to exclude"; // EXCLUDE ALL on an all-hidden range
    String base = "String '" + s.display + "' not found";
    if (s.startCol >= 1) return base + " at column " + s.startCol;
    if (s.rightCol >= 1) return base + " between columns " + s.leftCol + " and " + s.rightCol;
    return base;
  }

  /**
   * CHANGE string1 string2 [operands]: locates string1 exactly like FIND would
   * (nothing is replaced yet) and arms the change chain, so F6 replaces the
   * located occurrence and F5 walks to the next one. ALL replaces in one pass.
   */
  /**
   * CHANGE string1 string2 [operands]: locates string1 exactly like FIND would
   * and replaces the FIRST occurrence immediately (manual: after the change the
   * cursor sits at the end of the changed string). ALL replaces every occurrence
   * in one pass. The chain stays armed: F5 locates the next occurrence without
   * touching it, F6 replaces the located one.
   */
  private String doChange(Buffer b, List<String> a, Outcome o) {
    lastExclude = false; // a CHANGE is not an EXCLUDE: the next F5 finds, it does not hide
    ChangeSpec cs = ChangeSpec.parse(a, charset, lastString1Token, lastString2Token);
    if (cs.error != null) {
      o.ok = false; pendingChange = null; lastChangeArgs = null;
      return cs.error;
    }
    lastString1Token = cs.find.display;
    lastString2Token = cs.toDisplay;
    pendingChange = null;
    if (cs.isAll()) {
      lastChangeArgs = cs.resolvedArgs;
      return doChangeAll(b, cs);
    }
    String loc = doFind(b, cs.findArgs, false, false, "CHANGE"); // locate: labels/columns/word/X-NX inherited
    lastChangeArgs = cs.resolvedArgs;            // doFind fresh disarms the chain: re-arm it
    if (!findFresh) return loc;                  // not found / bad label: nothing replaced
    return applyLocatedChange(b, cs, o);         // Enter = immediate replacement
  }

  /**
   * F5 with a CHANGE command still on the command line. The manual ("instead of
   * pressing Enter after a CHANGE command, press PF5") treats this as the locate
   * step: the FIRST occurrence of string1 is found but nothing is replaced, the
   * chain is armed, so the next F6 replaces it and further F5 find the next.
   * Mirrors {@link #doChange} minus the immediate replacement.
   */
  public Outcome locateChange(Buffer b, String rawChange, int pageSize) {
    Outcome o = new Outcome();
    visibleLines = Math.max(1, pageSize);
    findFresh = false;
    cursorAtEnd = false;
    // VIEW / bloccato: anche il solo locate di CHANGE e' rifiutato (armerebbe
    // una catena che non puo' mai applicare la sostituzione)
    if (!b.isEditable()) {
      o.ok = false;
      o.locked = true;
      o.message = b.isLocked()
          ? mvsedit.control.ViewPolicy.deniedLocked("CHANGE")
          : mvsedit.control.ViewPolicy.denied("CHANGE");
      return o;
    }
    PrimaryParser.Cmd c = PrimaryParser.parse(rawChange);
    o.message = doChangeLocate(b, c.args, o);
    if (b.getProfile().caps) applyCaps(b);
    return o;
  }

  /** Locate step of CHANGE (no replacement), shared by F5 on the command line. */
  private String doChangeLocate(Buffer b, List<String> a, Outcome o) {
    lastExclude = false; // the change chain is not an exclude chain
    ChangeSpec cs = ChangeSpec.parse(a, charset, lastString1Token, lastString2Token);
    if (cs.error != null) {
      o.ok = false; pendingChange = null; lastChangeArgs = null;
      return cs.error;
    }
    lastString1Token = cs.find.display;
    lastString2Token = cs.toDisplay;
    pendingChange = null;
    String loc = doFind(b, cs.findArgs, false, false, "CHANGE"); // fresh: from the top, disarms the chain
    lastChangeArgs = cs.resolvedArgs;           // re-arm for the F6/F5 chain
    if (!findFresh) return loc;                 // not found / bad label: nothing pending
    pendingChange = cs;
    cursorAtEnd = false;                        // the cursor sits on string1, not past it
    return pendingMsg(loc);
  }

  /** F5 while a change chain is armed: locate the next occurrence, change nothing. */
  private String doChangeNext(Buffer b) {
    ChangeSpec cs = ChangeSpec.parse(lastChangeArgs, charset, lastString1Token, lastString2Token);
    if (cs.error != null) return cs.error;
    String msg = doFind(b, cs.findArgs, false, true, "CHANGE");
    if (findFresh) { pendingChange = cs; cursorAtEnd = false; return pendingMsg(msg); }
    return msg; // bottom/not found: a target already located stays usable
  }

  /** F6 / RCHANGE: replace the located occurrence. Without a pending target it
   *  repeats CHANGE on the next occurrence (manual: RCHANGE changes the next one).
   *  An ALL spec (CHANGE ALL ... + F5 + F6) still changes every occurrence. */
  private String doApplyChange(Buffer b, Outcome o) {
    cursorAtEnd = false;
    lastExclude = false; // the change chain is not an exclude chain
    if (pendingChange != null) {
      if (pendingChange.isAll()) return doChangeAll(b, pendingChange);
      return applyLocatedChange(b, pendingChange, o);
    }
    if (lastChangeArgs == null) { o.ok = false; return "No change pending"; }
    ChangeSpec cs = ChangeSpec.parse(lastChangeArgs, charset, lastString1Token, lastString2Token);
    if (cs.error != null) { o.ok = false; return cs.error; }
    if (cs.isAll()) return doChangeAll(b, cs);
    String loc = doFind(b, cs.findArgs, false, true, "CHANGE");
    if (!findFresh) return loc;
    return applyLocatedChange(b, cs, o);
  }

  /** Replace the occurrence the engine is sitting on (lastHit/findCol). */
  private String applyLocatedChange(Buffer b, ChangeSpec cs, Outcome o) {
    int row = lastHit, col = findCol;
    if (!regionMatches(b, row, col, cs)) {
      // edited since the locate: find it again before touching any text
      String loc = doFind(b, cs.findArgs, false, true, "CHANGE");
      if (!findFresh || !regionMatches(b, lastHit, findCol, cs)) {
        pendingChange = null;
        o.ok = false;
        return findFresh ? "Change target no longer matches '" + cs.find.display + "'" : loc;
      }
      row = lastHit; col = findCol;
    }
    Line l = b.line(row);
    String txt = l.getText();
    int len = FindMatcher.lengthAt(txt, cs.find, col);
    if (len <= 0) {
      pendingChange = null; o.ok = false;
      return "Change target no longer matches '" + cs.find.display + "'";
    }
    String repl = replacement(cs, txt, col, len);
    String changed = txt.substring(0, col) + repl + txt.substring(col + len);
    if (!b.fitsRecord(changed)) {
      o.ok = false;
      return "Change would exceed FIXED record of " + b.getLrecl() + " bytes";
    }
    b.snapshot(); // one undo step per replaced occurrence
    b.setText(row, changed);
    l.setExcluded(false); // a changed line is redisplayed (even if hidden after the locate)
    l.setChangeFlag("==CHG>");
    b.touch();
    // cursor at the END of the new text, mark still on the changed string (manual)
    b.setCursorRow(row);
    b.setCursorCol(col + repl.length());
    reveal(b, row); // keep the viewport when the changed line is already visible
    lastHit = row;
    findCol = col;
    findLen = repl.length();
    anchorHit(b, row);
    findFresh = true;
    cursorAtEnd = true;
    bottomArmed = false;
    topArmed = false;
    pendingChange = null;
    return "'" + cs.find.display + "' changed to '" + cs.toDisplay + "'";
  }

  /** The located region must still hold string1 before it is replaced. */
  private boolean regionMatches(Buffer b, int row, int col, ChangeSpec cs) {
    if (row < 0 || row >= b.size() || col < 0) return false;
    FindSpec f = cs.find;
    String t = b.text(row);
    if (f.isRegex()) return FindMatcher.lengthAt(t, f, col) > 0;
    int n = f.needle.length();
    if (n == 0 || col + n > t.length()) return false;
    if (f.kind == FindSpec.Kind.PICTURE) return PictureMatcher.matchesAt(t, col, f.pattern);
    String got = t.substring(col, col + n);
    return f.caseSensitive ? got.equals(f.needle) : got.equalsIgnoreCase(f.needle);
  }

  /** Picture string2 (= keep, > upper, < lower) or the plain replacement text. */
  private String replacement(ChangeSpec cs, String matched) {
    if (!cs.toPicture) return cs.to;
    StringBuilder sb = new StringBuilder();
    for (int k = 0; k < cs.toPattern.length(); k++) {
      char pc = cs.toPattern.charAt(k);
      char mc = k < matched.length() ? matched.charAt(k) : ' ';
      switch (pc) {
        case '=': sb.append(mc); break;
        case '>': sb.append(Character.toUpperCase(mc)); break;
        case '<': sb.append(Character.toLowerCase(mc)); break;
        default: sb.append(pc);
      }
    }
    return sb.toString();
  }

  /**
   * Sostituzione del match che inizia in {@code at} (lunghezza {@code len}) in
   * {@code text}: una picture si costruisce dal testo trovato, un template
   * regex con {@code $n} si espande con i gruppi del match, tutto il resto e'
   * il string2 letterale. Il matcher e' ricostruito sulla riga intera (come
   * {@link RegexMatcher#lengthAt}), quindi lookbehind e ancore vedono lo stesso
   * contesto del locate.
   */
  private String replacement(ChangeSpec cs, String text, int at, int len) {
    if (!cs.toGroups) return replacement(cs, text.substring(at, at + len));
    java.util.regex.Pattern p = RegexMatcher.compile(cs.find);
    if (p == null) return cs.to;
    java.util.regex.Matcher m = p.matcher(text);
    if (!m.find(at) || m.start() != at) return cs.to; // irraggiungibile: gia' locato
    return RegexTemplate.apply(cs.to, m);
  }

  private String pendingMsg(String found) {
    return found + " - change pending (F6 change, F5 next)";
  }

  /** ALL: every occurrence in the label range, one snapshot, cursor at the end
   *  of the first changed string, ==CHG> on the changed lines. */
  private String doChangeAll(Buffer b, ChangeSpec cs) {
    int[] range = resolveRange(b, cs.find);
    if (range == null) return rangeError;
    // due passate sulle stesse righe (primo trovato, poi sostituzione): la
    // percentuale riparte, il conteggio e' quello della passata che cambia
    ScanProgress sp = scan("CHANGE ALL", range[0], range[1], ScanProgress.Counters.FOUND_CHANGED);
    int firstRow = -1, firstCol = -1;
    String firstRepl = "";
    boolean cancelled = false;
    for (int i = range[0]; i <= range[1] && firstRow < 0; i++) {
      tick(sp, i - range[0] + 1L, 0, 0);
      if (i > range[0] && (i - range[0]) % SCAN_PUMP_ROWS == 0
          && pump != null && pump.pump()) { cancelled = true; break; }
      int at = matchAt(b, i, cs.find, 0);
      if (at < 0) continue;
      firstRow = i; firstCol = at;
      String t = b.line(i).getText();
      int len = FindMatcher.lengthAt(t, cs.find, at);
      if (len > 0) firstRepl = replacement(cs, t, at, len);
    }
    if (cancelled) return "CHANGE ALL interrupted (no change made)";
    if (firstRow < 0) return notFoundMsg(cs.find);
    b.snapshot();
    int n = 0;
    for (int i = range[0]; i <= range[1]; i++) {
      if (i > range[0] && (i - range[0]) % SCAN_PUMP_ROWS == 0
          && pump != null && pump.pump()) { cancelled = true; break; }
      n += changeAllInLine(b, i, cs);
      // in ALL ogni occorrenza trovata viene sostituita: i due conteggi coincidono
      tick(sp, i - range[0] + 1L, n, n);
    }
    b.touch();
    placeHit(b, firstRow, firstCol, firstRepl.length());
    b.setCursorCol(firstCol + firstRepl.length());
    cursorAtEnd = true;
    // Un ALL su un file enorme puo' aver superato il budget undo: lo step e'
    // stato scartato, la sostituzione resta e il messaggio lo dichiara.
    return n + " occurrences changed" + (cancelled ? " (interrupted)" : "")
        + (b.undoDropped() ? " - too large for UNDO" : "");
  }

  /** Replace every match on one line (X/NX filter, bounds and word rule honoured).
   *  The scan runs over the original text, so a replacement that contains string1
   *  (e.g. a -> ab) is never rewritten twice. */
  private int changeAllInLine(Buffer b, int i, ChangeSpec cs) {
    Line l = b.line(i);
    if (cs.find.xonly && !l.isExcluded()) return 0;
    if (cs.find.nxonly && l.isExcluded()) return 0;
    String txt = l.getText();
    Profile p = b.getProfile();
    StringBuilder out = new StringBuilder();
    int idx = 0, hits = 0, at;
    while ((at = FindMatcher.firstIn(txt, cs.find, idx, p.leftBound, p.rightBound)) >= 0) {
      int len = FindMatcher.lengthAt(txt, cs.find, at);
      if (len <= 0) { l.setChangeFlag("==ERR>"); break; } // cannot determine the match
      out.append(txt, idx, at).append(replacement(cs, txt, at, len));
      idx = at + len;
      hits++;
    }
    if (hits > 0) {
      out.append(txt, idx, txt.length());
      String changed = out.toString();
      if (!b.fitsRecord(changed)) {
        l.setChangeFlag("==ERR>"); // nessun troncamento silenzioso
        return 0;
      }
      b.setText(i, changed);
      l.setExcluded(false); // a changed line is redisplayed (standard edit behaviour)
      l.setChangeFlag("==CHG>");
    }
    return hits;
  }

  private String doShow(Buffer b, List<String> a) {
    if (a.isEmpty() || a.get(0).equalsIgnoreCase("ALL")) {
      lastExclude = false; // SHOW ends the exclude chain: the next F5 is a plain find
      int n = 0; for (int i = 0; i < b.size(); i++) if (b.isExcluded(i)) { b.setExcluded(i, false); n++; }
      return n + " lines shown";
    }
    return doFind(b, a, false);
  }

  private String doScroll(Buffer b, List<String> a, int page, boolean up, boolean unused, Outcome o) {
    ScrollMode m;
    if (a.isEmpty()) m = ScrollMode.parse("PAGE");
    else {
      try { m = ScrollMode.parseStrict(a.get(0)); }
      catch (IllegalArgumentException e) { o.ok = false; return "Invalid scroll amount '" + a.get(0) + "'"; }
    }
    if (up) scroll.up(b, m, page); else scroll.down(b, m, page);
    return "";
  }
  private String doHScroll(Buffer b, List<String> a, int w, boolean left, Outcome o) {
    ScrollMode m;
    if (a.isEmpty()) m = ScrollMode.parse("PAGE");
    else {
      try { m = ScrollMode.parseStrict(a.get(0)); }
      catch (IllegalArgumentException e) { o.ok = false; return "Invalid scroll amount '" + a.get(0) + "'"; }
    }
    if (left) scroll.left(b, m, w); else scroll.right(b, m, w);
    return fmtCols(b);
  }

  /**
   * LRECL [n]: sets the record width (the maximum number of characters per
   * line), exactly like the double click on the status-bar label. Valid values
   * are {@code 1..Integer.MAX_VALUE}; without an operand the current value is
   * shown. In a fixed-record VIEW ({@code --lrecl}) the width is a file
   * attribute and cannot be changed.
   */
  private String doLrecl(Buffer b, List<String> a, int pageWidth, Outcome o) {
    if (b.isFixedLrecl()) {
      o.ok = false;
      return mvsedit.view.RecordWidth.fixedMessage(b.getLrecl());
    }
    if (a == null || a.isEmpty()) return "LRECL " + b.getLrecl();
    if (a.size() > 1) {
      o.ok = false;
      return "Invalid LRECL (one value)";
    }
    int n = mvsedit.view.RecordWidth.parse(a.get(0));
    if (n < 0) {
      o.ok = false;
      return "Invalid LRECL '" + a.get(0) + "' (1.." + Integer.MAX_VALUE + ")";
    }
    b.setLrecl(n);
    // the right boundary never stays past the new record width
    b.getProfile().rightBound = Math.min(b.getProfile().rightBound, n);
    // a narrower record must not leave the window past its end
    b.setLeftCol(ScrollEngine.clampLeft(b.getLeftCol(), b, Math.max(1, pageWidth)));
    return "LRECL " + n;
  }

  private String doLocate(Buffer b, List<String> a) {
    if (a.isEmpty()) return "LOCATE needs line# or .label";
    String t = a.get(0);
    // LOCATE CHG / LOCATE ERR: first line flagged by the last CHANGE (manual),
    // scanning from the cursor to the end of data and then wrapping to the top
    String up = t.toUpperCase();
    String want = null;
    if (up.equals("CHG") || up.equals("CHANGED") || up.equals("==CHG>")) want = "==CHG>";
    else if (up.equals("ERR") || up.equals("ERROR") || up.equals("==ERR>")) want = "==ERR>";
    if (want != null) {
      if (b.size() == 0) return "No " + want + " lines";
      int from = Math.max(0, Math.min(b.size() - 1, b.getCursorRow()));
      for (int k = 1; k <= b.size(); k++) {
        int i = (from + k) % b.size();
        if (want.equals(b.changeFlag(i))) {
          b.setExcluded(i, false);
          b.setCursorRow(i); b.setTopLine(i);
          return "Line " + (i + 1) + " " + want;
        }
      }
      return "No " + want + " lines";
    }
    if (t.startsWith(".")) {
      String lab = t.substring(1).toUpperCase();
      int idx = findLabel(b, t); // .ZFIRST/.ZLAST included (virtual system labels)
      if (idx >= 0) {
        b.setExcluded(idx, false);
        b.setCursorRow(idx); b.setTopLine(idx); return "Located ." + lab;
      }
      return "Label ." + lab + " not found";
    }
    try {
      int n = Integer.parseInt(t);
      if (b.size() == 0) return "No data"; // empty file: no line to locate
      int idx = Math.max(0, Math.min(b.size() - 1, n - 1));
      b.setExcluded(idx, false);
      b.setCursorRow(idx); b.setTopLine(idx);
      return "Line " + (idx + 1);
    } catch (NumberFormatException e) { return "Invalid LOCATE operand"; }
  }

  /**
   * RESET [CHANGE] [COMMAND] [ERROR] [EXCLUDED] [FIND] [HIDE] [LABEL]
   *       [SOURCE] [SPECIAL] [ALL] [range].
   *
   * <p>Senza operandi esegue tutto tranne LABEL; ALL esegue tutto, label
   * comprese. CHANGE/ERROR agiscono solo sul rispettivo flag, FIND spegne solo
   * l'evidenziazione (la ricerca resta valida) e SPECIAL toglie le righe
   * virtuali =COLS>, =BNDS>, =TABS>, =MASK>. Il range vale per le operazioni
   * sulle righe, non per FIND.
   */
  private String doReset(Buffer b, List<String> a, Outcome o) {
    ResetSpec r = ResetSpec.parse(a).resolve(b);
    if (r.error != null) {
      o.ok = false;
      return r.error;
    }
    int n = 0;
    int from = Math.max(0, r.from);
    int to = Math.min(b.size() - 1, r.to);
    for (int i = from; i <= to; i++) {
      if (r.excluded && b.isExcluded(i)) { b.setExcluded(i, false); n++; }
      if (r.special) { // righe virtuali temporanee del clone
        if (b.isRulerAbove(i)) { b.setRulerAbove(i, false); n++; } // =COLS>
        if (b.isBndsAbove(i)) { b.setBndsAbove(i, false); n++; }   // =BNDS>
        if (b.isTabsAbove(i)) { b.setTabsAbove(i, false); n++; }   // =TABS>
        if (b.isMaskAbove(i)) { b.setMaskAbove(i, false); n++; }   // =MASK>
      }
      if (r.change && "==CHG>".equals(b.changeFlag(i))) { b.setChangeFlag(i, null); n++; }
      if (r.errorFlag && "==ERR>".equals(b.changeFlag(i))) { b.setChangeFlag(i, null); n++; }
      if (r.command && b.isPendingInsert(i)) { // chiude la sequenza I/In
        b.setPendingInsert(i, false);
        b.setPendingMulti(i, false);
        n++;
      }
      if (r.label && b.label(i) != null) { b.setLabel(i, null); n++; }
    }
    if (r.special) b.getProfile().mask.resetDraft(); // la bozza va con la riga =MASK>
    if (r.hide && b.getProfile().hideExcluded) {      // RESET HIDE / RESET / RESET ALL
      b.getProfile().hideExcluded = false;
      n++;
    }
    if (r.find) {
      // solo l'evidenziazione: lastFind/lastArgs e la catena CHANGE restano,
      // pronti per il prossimo FIND/RFIND/CHANGE/RCHANGE
      o.findHighlightOff = true;
      if (lastFind != null || lastArgs != null || lastChangeArgs != null) n++;
    }
    boolean onlyHide = r.hide && !r.change && !r.command && !r.errorFlag && !r.excluded
        && !r.find && !r.label && !r.special;
    if (onlyHide) return "HIDE OFF";
    boolean onlyLabel = r.label && !r.change && !r.command && !r.errorFlag && !r.excluded
        && !r.find && !r.hide && !r.special;
    if (onlyLabel) return "Labels reset";
    boolean onlyFind = r.find && !r.change && !r.command && !r.errorFlag && !r.excluded
        && !r.hide && !r.label && !r.special;
    if (onlyFind) return "FIND highlight off";
    return n + " reset";
  }

  /**
   * FLIP [labela [labelb]]: reverse the exclude status of every line in the
   * range (excluded lines become visible, visible ones are excluded). No range
   * at all = the whole file; labela alone = that single line only (unlike FIND,
   * where labela alone just starts a range). Display state: never dirty, no
   * undo step. Headless-testable.
   */
  private String doFlip(Buffer b, List<String> a, Outcome o) {
    int from = 0, to = b.size() - 1;
    if (a != null && !a.isEmpty()) {
      String lab1 = flipLabel(a.get(0));
      int s = findLabel(b, lab1);
      if (s < 0) { o.ok = false; o.message = "Label ." + lab1 + " not found"; return o.message; }
      if (a.size() == 1) { from = to = s; } // labelb missing: a single line
      else {
        String lab2 = flipLabel(a.get(1));
        int e = findLabel(b, lab2);
        if (e < 0) { o.ok = false; o.message = "Label ." + lab2 + " not found"; return o.message; }
        if (s > e) { o.ok = false; o.message = "Label range is reversed"; return o.message; }
        from = s; to = e;
      }
    }
    int n = 0;
    for (int i = from; i <= to && i < b.size(); i++) {
      b.setExcluded(i, !b.isExcluded(i));
      n++;
    }
    o.message = n + (n == 1 ? " line flipped" : " lines flipped");
    return o.message;
  }

  /**
   * HIDE [EXCLUDE|EXCLUDED|EXC|EX|X]: removes the "N Line(s) not Displayed"
   * messages from the display and underscores the line-number field of the
   * line above each hidden run. It changes only the display: the rows stay
   * excluded and {@code RESET HIDE} brings the messages back.
   */
  private String doHide(Buffer b, List<String> a, Outcome o) {
    if (a != null && !a.isEmpty()) {
      String op = a.get(0) == null ? "" : a.get(0).toUpperCase();
      if (!op.equals("EXCLUDE") && !op.equals("EXCLUDED") && !op.equals("EXC")
          && !op.equals("EX") && !op.equals("X")) {
        o.ok = false;
        return "Invalid HIDE operand (EXCLUDE, EXCLUDED, EXC, EX, X)";
      }
      if (a.size() > 1) {
        o.ok = false;
        return "Invalid HIDE operand (EXCLUDE, EXCLUDED, EXC, EX, X)";
      }
    }
    b.getProfile().hideExcluded = true;
    return "HIDE ON";
  }

  /** ".name" / "name" / ".ZLAST" -> upper-case label without the dot. */
  private static String flipLabel(String t) {
    if (t == null) return "";
    String s = t.startsWith(".") ? t.substring(1) : t;
    return s.toUpperCase();
  }

  /**
   * DELETE|DEL [ALL] [labela labelb] [X|NX]: remove the lines of the range
   * (both ends included), following the ISPF syntax. Without a label range the
   * range is the whole file, so ALL is needed to say "everything" (a bare
   * DELETE is refused, the manual's precaution against errors); a single label
   * is refused too - the manual says to write the same label twice for one
   * line. X deletes only the excluded lines, NX only the ones that are not
   * excluded; without them every line of the range goes. Numbers (1-based) and
   * .ZFIRST/.ZLAST are accepted as operands; the numbers are a clone extension.
   * All the removed lines are one undo step, and nothing is deleted when the
   * range or the X/NX filter finds no line.
   */
  private String doDelete(Buffer b, List<String> a, Outcome o) {
    DeleteSpec s = DeleteSpec.parse(a);
    if (s.error != null) { o.ok = false; return s.error; }
    if (b.size() == 0) return "No data";
    int from = 0, to = b.size() - 1; // default range: .ZFIRST .ZLAST
    if (s.posa != null) {
      int f = parsePos(b, s.posa), t = parsePos(b, s.posb);
      if (f < 0 || f >= b.size()) { o.ok = false; return posError(s.posa); }
      if (t < 0 || t >= b.size()) { o.ok = false; return posError(s.posb); }
      if (f > t) { o.ok = false; return "Label range is reversed"; }
      from = f; to = t;
    }
    boolean filter = s.xOnly || s.nxOnly;
    int n = 0;
    for (int i = from; i <= to; i++)
      if (!filter || b.isExcluded(i) == s.xOnly) n++;
    if (n == 0) return "No lines to delete"; // e.g. DELETE ALL X with nothing excluded
    b.snapshot(); // one undo step for the whole block
    // Intervalli contigui dal basso: un DELETE di milioni di righe e' una sola
    // cancellazione in blocco, non un remove per riga.
    boolean undoDropped = false;
    int end = -1;
    for (int i = to; i >= from; i--) {
      boolean hit = !filter || b.isExcluded(i) == s.xOnly;
      if (hit) {
        if (end < 0) end = i;
      } else if (end >= 0) {
        if (!b.removeRows(i + 1, end - i)) undoDropped = true;
        end = -1;
      }
    }
    if (end >= 0 && !b.removeRows(from, end - from + 1)) undoDropped = true;
    b.touch(); b.clamp();
    return n + " deleted" + (undoDropped ? " - too large for UNDO" : "");
  }

  /** The red message for a range operand that does not resolve. */
  private static String posError(String t) {
    if (t.startsWith(".")) return "Label ." + t.substring(1) + " not found";
    return "Line " + t + " out of range";
  }
  private int parsePos(Buffer b, String t) {
    return Positions.row(b, t); // .ZFIRST/.ZLAST inclusi
  }

  private String setCaps(Buffer b, List<String> a) {
    if (a.isEmpty()) return "CAPS " + onoff(b.getProfile().caps);
    b.getProfile().caps = a.get(0).equalsIgnoreCase("ON");
    if (b.getProfile().caps) applyCaps(b);
    return "CAPS " + onoff(b.getProfile().caps);
  }
  private void applyCaps(Buffer b) { /* applied on input path; keep */ }
  private String setNumbers(Buffer b, List<String> a) {
    if (a.isEmpty()) return "NUMBERS " + onoff(b.getProfile().numbers);
    b.getProfile().numbers = a.get(0).equalsIgnoreCase("ON");
    return "NUMBERS " + onoff(b.getProfile().numbers);
  }

  /**
   * HEX [ON|VERT|DATA|OFF|RW|RO]: the hexadecimal display mode (ISPF). ON (VERT)
   * shows the high-nibble and the low-nibble row under the characters, DATA
   * shows the hexadecimal string (two characters per byte). Without an operand
   * the display mode toggles. HEX OFF also cancels every record left in hex by
   * HX/HXX (ISPF rule).
   *
   * <p>HEX RW / HEX RO choose whether the nibble rows are editable (session
   * state, not persisted). HEX RW is refused when the display is HEX DATA (the
   * DATA rows are not aligned with the characters) and when the Charset Hex is
   * multibyte (a byte is not a character); HEX DATA is refused while HEX RW is
   * on, so the two can never be active together.
   */
  private void setHexMode(Buffer b, List<String> a, Outcome o) {
    Profile p = b.getProfile();
    String arg = (a == null || a.isEmpty()) ? "" : a.get(0).trim().toUpperCase(java.util.Locale.ROOT);
    if (arg.equals("RW")) {
      if (p.hexMode == HexMode.DATA) { o.ok = false; o.message = HexView.MSG_DATA_RW; return; }
      if (HexView.isMultibyte(charset)) { o.ok = false; o.message = HexView.MSG_MULTIBYTE; return; }
      p.hexEdit = HexEdit.RW;
      o.message = "HEX " + p.hexEdit.label();
      return;
    }
    if (arg.equals("RO")) {
      p.hexEdit = HexEdit.RO;
      o.message = "HEX " + p.hexEdit.label();
      return;
    }
    HexMode mode;
    if (arg.isEmpty()) {
      mode = p.hexMode == HexMode.OFF ? HexMode.VERT : HexMode.OFF;
    } else if (arg.equals("ON") || arg.equals("VERT")) {
      mode = HexMode.VERT;
    } else if (arg.equals("DATA")) {
      if (p.hexEdit == HexEdit.RW) { o.ok = false; o.message = HexView.MSG_RW_DATA; return; }
      mode = HexMode.DATA;
    } else if (arg.equals("OFF")) {
      mode = HexMode.OFF;
    } else {
      o.ok = false;
      o.message = "HEX accepts ON|VERT|DATA|OFF|RW|RO";
      return;
    }
    p.hexMode = mode;
    if (mode == HexMode.OFF) for (int i = 0; i < b.size(); i++) b.setHex(i, false);
    o.message = "HEX " + mode.label();
  }
  /**
   * BOUNDS [left right | * | MAX]: sets the boundary columns (1-based data
   * columns) that limit the shifts and the searches. Without operands it
   * shows the current setting; {@code *} (or MAX) is the whole record.
   */
  private String setBounds(Buffer b, List<String> a) {
    Profile p = b.getProfile();
    int width = Math.max(1, b.dataWidth());
    if (a == null || a.isEmpty()) return "BOUNDS " + p.leftBound + " " + p.rightBound;
    String first = a.get(0);
    if (first.equals("*") || first.equalsIgnoreCase("MAX")) {
      p.leftBound = 1;
      p.rightBound = width;
      return "BOUNDS " + p.leftBound + " " + p.rightBound;
    }
    if (a.size() < 2) return "BOUNDS needs two columns (BOUNDS left right)";
    int left, right;
    try {
      left = Integer.parseInt(a.get(0));
      right = Integer.parseInt(a.get(1));
    } catch (NumberFormatException e) {
      return "Invalid BOUNDS";
    }
    if (left < 1 || right < left || right > width)
      return "Invalid BOUNDS (columns 1-" + width + ")";
    p.leftBound = left;
    p.rightBound = right;
    return "BOUNDS " + left + " " + right;
  }
  private String setTabs(Buffer b, List<String> a) {
    Profile p = b.getProfile();
    boolean on = true, all = false;
    for (String t : a) {
      String u = t == null ? "" : t.toUpperCase();
      if (u.equals("ON")) on = true;
      else if (u.equals("OFF")) on = false;
      else if (u.equals("STD")) { on = true; all = false; }
      else if (u.equals("ALL")) { on = true; all = true; }
      else return "Invalid TABS operand (ON, OFF, STD, ALL)";
    }
    p.tabsOn = on;
    if (!on) return "TABS OFF";
    p.tabsAll = all;
    return "TABS ON " + (all ? "ALL" : "STD");
  }
  private boolean toggle(boolean cur, List<String> a) {
    if (a.isEmpty()) return !cur;
    return a.get(0).equalsIgnoreCase("ON");
  }
  private String onoff(boolean v) { return v ? "ON" : "OFF"; }
  private String fmtCols(Buffer b) {
    int l = b.getLeftCol() + 1, r = Math.min(b.dataWidth(), l + 71);
    return String.format("%05d %05d", l, r);
  }
  private String profileStr(Buffer b) {
    Profile p = b.getProfile();
    return "CAPS " + onoff(p.caps) + " BOUNDS " + p.leftBound + " " + p.rightBound
        + " TABS " + (p.tabsOn ? (p.tabsAll ? "ON ALL" : "ON STD") : "OFF")
        + " NULLS " + onoff(p.nulls)
        + " HEX " + p.hexMode.label() + "/" + p.hexEdit.label()
        + " LRECL " + b.getLrecl();
  }
  /**
   * SORT: puts the data in the requested order. The comparison uses the given
   * fields (or the whole bounded area when there are no operands) and only the
   * data inside the current boundaries takes part; the rest of the record
   * stays where it is. The line flags (label, ==CHG&gt;, excluded) travel with
   * the data they belong to.
   */
  private String doSort(Buffer b, List<String> a, Outcome o) {
    SortSpec s = SortSpec.parse(a);
    if (s.error != null) { o.ok = false; return s.error; }
    Profile p = b.getProfile();
    final int left = p.leftBound, right = p.rightBound;
    final RecordTransform inrec = s.inrec, outrec = s.outrec;
    final boolean transform = inrec != null || outrec != null;
    final int lreclBefore = b.getLrecl();
    final boolean filter = s.filter != SortSpec.Filter.NONE;
    final RecordCondition condition = s.condition;
    if (condition != null) {
      // Il filtro legge il record originale: le colonne devono starci e i
      // BOUNDS devono coprirlo tutto (le righe omesse non avrebbero piu' una
      // posizione a cui restare), come per il filtro dei duplicati.
      if (left != 1 || right < lreclBefore) {
        o.ok = false;
        return SortSpec.boundsRefusal(condition.token());
      }
      String ce = condition.sourceError(lreclBefore, condition.token());
      if (ce != null) { o.ok = false; return ce; }
    }
    int sortLeft = left, sortRight = right;
    if (inrec != null) {
      if (left != 1 || right < lreclBefore) {
        o.ok = false;
        return RecordTransform.boundsRefusal("INREC");
      }
      String e = inrec.sourceError(lreclBefore, "INREC");
      if (e != null) { o.ok = false; return e; }
      if (b.isFixedLrecl()) {
        e = inrec.fixedOutputError(lreclBefore, "INREC");
        if (e != null) { o.ok = false; return e; }
      }
      sortLeft = 1;
      sortRight = inrec.width;
    }
    if (outrec != null) {
      int srcWidth = inrec != null ? inrec.width : lreclBefore;
      String e = outrec.sourceError(srcWidth, "OUTREC");
      if (e != null) { o.ok = false; return e; }
      if (b.isFixedLrecl()) {
        e = outrec.fixedOutputError(lreclBefore, "OUTREC");
        if (e != null) { o.ok = false; return e; }
      }
    }
    final int finalLrecl = outrec != null ? outrec.width
        : (inrec != null ? inrec.width : lreclBefore);
    // Il filtro elimina righe intere: le colonne fuori dai BOUNDS non avrebbero
    // piu' una posizione a cui restare, quindi si richiede il record intero.
    // Con INREC il record intero e' quello prodotto da INREC.
    if (filter && (sortLeft != 1
        || sortRight < (inrec != null ? inrec.width : lreclBefore))) {
      o.ok = false;
      return SortSpec.boundsRefusal(s.token());
    }
    // the fields: without operands the whole bounded area is the (ascending) key
    List<SortSpec.Field> fields = new ArrayList<>();
    for (SortSpec.Field f : s.fields) {
      int st = f.start < 0 ? sortLeft : f.start;
      int en = f.end < 0 ? sortRight : f.end;
      fields.add(new SortSpec.Field(st, en, f.asc ? 1 : -1));
    }
    if (fields.isEmpty()) fields.add(new SortSpec.Field(sortLeft, sortRight, 1));
    for (SortSpec.Field f : fields) {
      if (f.start < sortLeft || f.end > sortRight || f.start > f.end) {
        o.ok = false;
        return "Sort field must be within the boundaries (" + sortLeft + "-" + sortRight + ")";
      }
    }
    // the range of lines to sort
    int from = 0, to = b.size() - 1;
    String la = s.labela, lb = s.labelb;
    if (la != null && lb == null
        && (la.equalsIgnoreCase("ZFIRST") || la.equalsIgnoreCase("ZLAST"))) {
      la = null; lb = null; // .ZFIRST / .ZLAST alone mean the whole file
    }
    if (la != null) {
      from = findLabel(b, la);
      if (from < 0) { o.ok = false; return "Label ." + la + " not found"; }
    }
    if (lb != null) {
      to = findLabel(b, lb);
      if (to < 0) { o.ok = false; return "Label ." + lb + " not found"; }
    }
    if ((s.labela != null || s.labelb != null) && from > to) { o.ok = false; return "Label range is reversed"; }
    // the lines to reorder: X only the excluded ones, NX only the others,
    // without an operand every line of the range takes part
    int first = Math.max(0, from);
    int last = Math.min(to, b.size() - 1);
    final int rangeN = Math.max(0, last - first + 1);
    if (condition != null) {
      return sortWithCondition(b, s, fields, first, last, rangeN,
          left, right, finalLrecl, o);
    }
    int count = 0;
    for (int i = first; i <= last; i++) {
      boolean ex = b.isExcluded(i);
      if (s.xOnly && !ex) continue;
      if (s.nxOnly && ex) continue;
      count++;
    }
    if (transform) {
      if (inrec != null && inrec.hasSequence) {
        String e = inrec.overflowError("INREC", rangeN);
        if (e != null) { o.ok = false; return e; }
      }
      if (outrec != null && outrec.hasSequence && !filter) {
        String e = outrec.overflowError("OUTREC", rangeN);
        if (e != null) { o.ok = false; return e; }
      }
      if (rangeN == 0) {
        if (!b.isFixedLrecl()) b.setLrecl(finalLrecl);
        return sortMessage(s, 0);
      }
    } else {
      if (count < 2 && !filter) return "Sorted";
      if (count == 0) return sortMessage(s, 0); // filtro su un range vuoto: nulla da fare
    }
    // La guardia stima chiavi, indici e pre-immagini undo: oltre il budget il
    // percorso in memoria rischia l'OOM, quindi si passa sempre al merge
    // esterno (run cifrati + ordine applicato pigramente su disco o in memoria).
    // Con INREC/OUTREC il guardo conta tutte le righe del range, perche' la
    // trasformazione tocca anche chi non partecipa all'ordinamento.
    int keyWidth = 0;
    for (SortSpec.Field f : fields) keyWidth += Math.max(0, f.end - f.start + 1);
    long rowsGuard = transform ? rangeN : count;
    int textChars = b.getLrecl();
    if (inrec != null && inrec.width > textChars) textChars = inrec.width;
    if (outrec != null && outrec.width > textChars) textChars = outrec.width;
    SortPolicy.Decision decision = SortPolicy.decide(
        b.isDiskEdit(), rowsGuard, keyWidth, textChars, heap.getAsLong());
    if (decision.mode == SortPolicy.Mode.EXTERNAL) {
      return sortExternal(b, s, fields, first, last, sortLeft, sortRight, finalLrecl,
          decision, o, null);
    }
    if (transform) {
      return sortTransformSmall(b, s, fields, first, last, rangeN, count,
          left, right, finalLrecl, o);
    }
    int[] idx = new int[count];
    int n = 0;
    for (int i = first; i <= last; i++) {
      boolean ex = b.isExcluded(i);
      if (s.xOnly && !ex) continue;
      if (s.nxOnly && ex) continue;
      idx[n++] = i;
    }
    // Keys are built once per row with the Charset Hex: the sort is stable and
    // the comparator only walks int[], never the charset, inside O(n log n).
    List<SortRow> sorted = new ArrayList<>(count);
    for (int i : idx) {
      Line l = b.line(i);
      // In EDIT su disco la Line e' pigra e i flag vivono nella sessione: se
      // una riga sorgente viene sostituita prima della sua lettura, i flag
      // sarebbero gia' stati cancellati. La copia anticipata li porta con se'.
      if (b.isDiskEdit()) l = l.clone();
      int[][] keys = new int[fields.size()][];
      String t = l.getText();
      // una riga piu' lunga del right bound avrebbe colonne fuori dai BOUNDS
      if (filter && t.length() > right) {
        o.ok = false;
        return SortSpec.boundsRefusal(s.token());
      }
      for (int k = 0; k < fields.size(); k++) {
        SortSpec.Field f = fields.get(k);
        keys[k] = SortKey.of(t, f.start, f.end, charset);
      }
      sorted.add(new SortRow(l, keys));
    }
    sorted.sort((x, y) -> {                    // stable: equal keys keep their order
      for (int k = 0; k < fields.size(); k++) {
        int c = SortKey.compare(x.keys[k], y.keys[k]);
        if (c != 0) return fields.get(k).asc ? c : -c;
      }
      return 0;
    });
    if (filter) return applySortFilter(b, s, sorted, first, o);
    // the text outside the boundaries does not move
    List<String> head = new ArrayList<>(count), tail = new ArrayList<>(count);
    for (int i : idx) {
      String t = b.text(i);
      int len = t.length();
      head.add(t.substring(0, Math.min(left - 1, len)));
      tail.add(len > right ? t.substring(right) : "");
    }
    b.snapshot();
    // the line objects are permuted: the flags travel with the data
    for (int k = 0; k < idx.length; k++) b.getLines().set(idx[k], sorted.get(k).line);
    // ... and only the bounded part of the record is taken from the new line
    for (int k = 0; k < idx.length; k++) {
      String t = b.text(idx[k]);
      int len = t.length();
      String seg = t.substring(Math.min(left - 1, len), Math.min(right, len));
      b.setText(idx[k], head.get(k) + seg + tail.get(k));
    }
    b.touch();
    // Un SORT in memoria di un range enorme puo' aver superato il budget undo:
    // la permutazione resta, la storia e' stata scartata e lo si dichiara.
    return "Sorted" + (b.undoDropped() ? " - too large for UNDO" : "");
  }

  /**
   * SORT con il filtro di condizione {@code INCLUDE}/{@code OMIT}. Ordine
   * delle operazioni: condizione sulle righe originali, poi {@code INREC},
   * ordinamento, filtro duplicati e {@code OUTREC}. Le righe omesse dalla
   * condizione vengono eliminate dal range in un solo passo di undo (o
   * applicate pigramente dal SortBlock su disco).
   */
  private String sortWithCondition(Buffer b, SortSpec s, List<SortSpec.Field> fields,
                                   int first, int last, int rangeN,
                                   int left, int right, int finalLrecl, Outcome o) {
    final RecordCondition condition = s.condition;
    final boolean filter = s.filter != SortSpec.Filter.NONE;
    final RecordTransform inrec = s.inrec, outrec = s.outrec;
    final boolean transform = inrec != null || outrec != null;
    final RecordCondition.Compiled compiled = condition.compile(charset);
    final boolean[] interrupted = {false};
    KeptRows kept = KeptRows.scan(rangeN, local -> {
      if (interrupted[0]) return false;
      if (pump != null && (local + 1) % SCAN_PUMP_ROWS == 0 && pump.pump()) {
        interrupted[0] = true;
        return false;
      }
      return compiled.keeps(b.text(first + local));
    });
    if (interrupted[0]) { o.ok = false; return "Sort interrupted"; }
    final int keptCount = kept.keptCount();
    // INREC vede solo le righe tenute (numerazione 1..K); senza filtro
    // duplicati OUTREC vede le stesse righe nell'ordine finale.
    if (inrec != null && inrec.hasSequence) {
      String e = inrec.overflowError("INREC", keptCount);
      if (e != null) { o.ok = false; return e; }
    }
    if (outrec != null && outrec.hasSequence && !filter) {
      String e = outrec.overflowError("OUTREC", keptCount);
      if (e != null) { o.ok = false; return e; }
    }
    if (rangeN == 0) {
      if (transform && !b.isFixedLrecl()) b.setLrecl(finalLrecl);
      return sortConditionMessage(s, 0, 0, false);
    }
    if (keptCount == 0) {
      // Ogni riga omessa: il range sparisce con successo (il filtro duplicati
      // non deve trasformarlo in un errore "nessuna riga tenuta").
      return removeConditionRange(b, s, first, rangeN, transform, finalLrecl);
    }
    if (!transform && !filter && keptCount == rangeN && keptCount < 2) {
      return sortConditionMessage(s, 0, 0, false);
    }
    int keyWidth = 0;
    for (SortSpec.Field f : fields) keyWidth += Math.max(0, f.end - f.start + 1);
    // Ordinamento e trasformazioni toccano solo le righe tenute; le omesse
    // vengono rimosse in blocco.
    long rowsGuard = keptCount;
    int textChars = b.getLrecl();
    if (inrec != null && inrec.width > textChars) textChars = inrec.width;
    if (outrec != null && outrec.width > textChars) textChars = outrec.width;
    SortPolicy.Decision decision = SortPolicy.decide(
        b.isDiskEdit(), rowsGuard, keyWidth, textChars, heap.getAsLong());
    if (decision.mode == SortPolicy.Mode.EXTERNAL) {
      return sortExternal(b, s, fields, first, last, left, right, finalLrecl,
          decision, o, kept);
    }
    return sortConditionSmall(b, s, fields, first, rangeN, kept,
        left, right, finalLrecl, o);
  }

  /** Rimuove l'intero range quando la condizione non tiene nessuna riga. */
  private String removeConditionRange(Buffer b, SortSpec s, int first, int rangeN,
                                      boolean transform, int finalLrecl) {
    b.snapshot();
    b.removeRows(first, rangeN);
    if (transform && !b.isFixedLrecl()) b.setLrecl(finalLrecl);
    b.touch();
    return sortConditionMessage(s, rangeN, 0, false)
        + (b.undoDropped() ? " - too large for UNDO" : "");
  }

  /** Una riga tenuta dalla condizione: offset, rango 1-based, testo e chiavi. */
  private static final class ConditionRow {
    final int offset;
    final int rank;
    final String raw;
    final int[][] keys;

    ConditionRow(int offset, int rank, String raw, int[][] keys) {
      this.offset = offset;
      this.rank = rank;
      this.raw = raw;
      this.keys = keys;
    }
  }

  /**
   * Percorso in memoria del SORT con {@code INCLUDE}/{@code OMIT}: legge solo
   * le righe tenute, le ordina e applica filtro duplicati e trasformazioni in
   * un solo passo di undo; le righe omesse e la coda eliminata cadono in una
   * sola rimozione.
   */
  private String sortConditionSmall(Buffer b, SortSpec s, List<SortSpec.Field> fields,
                                    int first, int rangeN, KeptRows kept,
                                    int left, int right, int finalLrecl, Outcome o) {
    final boolean filter = s.filter != SortSpec.Filter.NONE;
    final RecordTransform inrec = s.inrec, outrec = s.outrec;
    final boolean transform = inrec != null || outrec != null;
    final int keptCount = kept.keptCount();
    List<ConditionRow> rows = new ArrayList<>(keptCount);
    int rank = 0;
    for (int off = 0; off < rangeN; off++) {
      if (!kept.kept(off)) continue;
      rank++;
      String raw = b.text(first + off);
      if (filter && inrec == null && raw.length() > right) {
        o.ok = false;
        return SortSpec.boundsRefusal(s.token());
      }
      String keyText = inrec != null ? inrec.apply(raw, rank) : raw;
      int[][] keys = new int[fields.size()][];
      for (int k = 0; k < fields.size(); k++) {
        SortSpec.Field f = fields.get(k);
        keys[k] = SortKey.of(keyText, f.start, f.end, charset);
      }
      rows.add(new ConditionRow(off, rank, raw, keys));
    }
    rows.sort((x, y) -> {
      for (int k = 0; k < fields.size(); k++) {
        int c = SortKey.compare(x.keys[k], y.keys[k]);
        if (c != 0) return fields.get(k).asc ? c : -c;
      }
      return 0; // stabile: a parita' di chiavi vince l'ordine originale
    });
    int outCount = keptCount;
    List<ConditionRow> selected = rows;
    if (filter) {
      int[] keep = new int[rows.size()];
      final int[] kn = {0};
      SortFilter.Stream stream = new SortFilter.Stream(s.filter, s.policy);
      SortFilter.Sink sink = pos -> keep[kn[0]++] = pos;
      for (int k = 0; k < rows.size(); k++) stream.accept(k, rows.get(k).keys, sink);
      stream.finish(sink);
      if (s.filter == SortSpec.Filter.DUPS && kn[0] == 0) {
        o.ok = false;
        return s.policy == SortSpec.Policy.DROP
            ? SortSpec.allDuplicates(s.token()) : SortSpec.noDuplicates(s.token());
      }
      outCount = kn[0];
      List<ConditionRow> sel = new ArrayList<>(outCount);
      for (int k = 0; k < outCount; k++) sel.add(rows.get(keep[k]));
      selected = sel;
    }
    if (outrec != null && outrec.hasSequence) {
      String e = outrec.overflowError("OUTREC", outCount);
      if (e != null) { o.ok = false; return e; }
    }
    // Cattura righe e testi finali prima di qualunque modifica: il range puo'
    // essere molto piu' grande delle righe tenute.
    Line[] finalLines = new Line[outCount];
    String[] finalTexts = new String[outCount];
    for (int k = 0; k < outCount; k++) {
      ConditionRow r = selected.get(k);
      String t = r.raw;
      if (inrec != null) t = inrec.apply(t, r.rank);
      if (outrec != null) t = outrec.apply(t, k + 1L);
      // Copia la riga: resta anche nella coda che removeRows registra come
      // pre-immagine, quindi mutarla qui corromperebbe l'undo.
      Line l = b.line(first + r.offset).clone();
      finalLines[k] = l;
      finalTexts[k] = t;
    }
    b.snapshot();
    for (int k = 0; k < outCount; k++) b.getLines().set(first + k, finalLines[k]);
    for (int k = 0; k < outCount; k++) b.setText(first + k, finalTexts[k]);
    if (outCount < rangeN) b.removeRows(first + outCount, rangeN - outCount);
    if (transform && !b.isFixedLrecl()) b.setLrecl(finalLrecl);
    b.touch();
    int condRemoved = rangeN - keptCount;
    int dupRemoved = filter ? keptCount - outCount : 0;
    return sortConditionMessage(s, condRemoved, dupRemoved, filter)
        + (b.undoDropped() ? " - too large for UNDO" : "");
  }

  /** Esito del SORT con INCLUDE/OMIT, eventualmente combinato col filtro duplicati. */
  private static String sortConditionMessage(SortSpec s, int removed,
                                             int duplicateRemoved, boolean withDuplicate) {
    String cond = "Sorted - " + removed + " row" + (removed == 1 ? "" : "s")
        + " removed (" + s.condition.token() + ")";
    if (s.filter == SortSpec.Filter.NONE || !withDuplicate) return cond;
    String dup;
    if (s.filter == SortSpec.Filter.UNIQUE) {
      dup = duplicateRemoved + " duplicate" + (duplicateRemoved == 1 ? "" : "s") + " removed";
    } else {
      dup = duplicateRemoved + " row" + (duplicateRemoved == 1 ? "" : "s")
          + " removed (" + s.token() + ")";
    }
    return cond + " - " + dup;
  }

  /** Riga del SORT con INREC/OUTREC: offset nel range e chiavi. */
  private static final class TransformRow {
    final int offset;
    final int[][] keys;

    TransformRow(int offset, int[][] keys) {
      this.offset = offset;
      this.keys = keys;
    }
  }

  /**
   * SORT con {@code INREC}/{@code OUTREC} nel percorso in memoria (o su un
   * range piccolo di EDIT su disco): prima si calcolano ordine e filtro senza
   * toccare il buffer, poi in un solo passo di undo si spostano le righe e si
   * applicano le trasformazioni. INREC numera le righe nel loro ordine
   * originale (tutte quelle del range), OUTREC numera le righe rimaste
   * nell'ordine finale. Con INREC i BOUNDS coprono gia' il record
   * trasformato; con OUTREC soltanto si compone prima il tratto ordinato con i
   * BOUNDS originali e poi si applica OUTREC.
   */
  private String sortTransformSmall(Buffer b, SortSpec s, List<SortSpec.Field> fields,
                                    int first, int last, int rangeN, int count,
                                    int left, int right, int finalLrecl, Outcome o) {
    final boolean filter = s.filter != SortSpec.Filter.NONE;
    final RecordTransform inrec = s.inrec, outrec = s.outrec;
    int[] idx = new int[count];
    int n = 0;
    for (int i = first; i <= last; i++) {
      boolean ex = b.isExcluded(i);
      if (s.xOnly && !ex) continue;
      if (s.nxOnly && ex) continue;
      idx[n++] = i - first; // offset nel range
    }
    List<TransformRow> sorted = new ArrayList<>(count);
    for (int slot = 0; slot < count; slot++) {
      int off = idx[slot];
      String raw = b.text(first + off);
      String keyText = inrec != null ? inrec.apply(raw, off + 1L) : raw;
      if (filter && inrec == null && raw.length() > right) {
        o.ok = false;
        return SortSpec.boundsRefusal(s.token());
      }
      int[][] keys = new int[fields.size()][];
      for (int k = 0; k < fields.size(); k++) {
        SortSpec.Field f = fields.get(k);
        keys[k] = SortKey.of(keyText, f.start, f.end, charset);
      }
      sorted.add(new TransformRow(off, keys));
    }
    sorted.sort((x, y) -> {
      for (int k = 0; k < fields.size(); k++) {
        int c = SortKey.compare(x.keys[k], y.keys[k]);
        if (c != 0) return fields.get(k).asc ? c : -c;
      }
      return 0;
    });
    int[] keep = null;
    int outCount = rangeN;
    if (filter) {
      int[] kept = new int[sorted.size()];
      final int[] kn = {0};
      SortFilter.Stream stream = new SortFilter.Stream(s.filter, s.policy);
      SortFilter.Sink sink = pos -> kept[kn[0]++] = pos;
      for (int k = 0; k < sorted.size(); k++) stream.accept(k, sorted.get(k).keys, sink);
      stream.finish(sink);
      if (s.filter == SortSpec.Filter.DUPS && kn[0] == 0) {
        o.ok = false;
        return s.policy == SortSpec.Policy.DROP
            ? SortSpec.allDuplicates(s.token()) : SortSpec.noDuplicates(s.token());
      }
      keep = kept;
      outCount = kn[0];
    }
    if (outrec != null && outrec.hasSequence) {
      String e = outrec.overflowError("OUTREC", outCount);
      if (e != null) { o.ok = false; return e; }
    }
    // Da qui in poi non ci sono piu' errori: una sola fotografia undo.
    b.snapshot();
    Line[] curLines = new Line[rangeN];
    String[] curTexts = new String[rangeN];
    for (int k = 0; k < rangeN; k++) {
      curTexts[k] = b.text(first + k);
      Line l = b.line(first + k);
      curLines[k] = b.isDiskEdit() ? l.clone() : l;
    }
    Line[] finalLines = new Line[outCount];
    String[] finalTexts = new String[outCount];
    if (filter) {
      for (int k = 0; k < outCount; k++) {
        int src = sorted.get(keep[k]).offset;
        String t = curTexts[src];
        if (inrec != null) t = inrec.apply(t, src + 1L);
        if (outrec != null) t = outrec.apply(t, k + 1L);
        // La riga sorgente resta nella coda rimossa (pre-immagine undo):
        // la destinazione deve essere una copia.
        finalLines[k] = curLines[src].clone();
        finalTexts[k] = t;
      }
    } else {
      int[] srcForOffset = new int[rangeN];
      for (int k = 0; k < rangeN; k++) srcForOffset[k] = k;
      for (int slot = 0; slot < count; slot++) srcForOffset[idx[slot]] = sorted.get(slot).offset;
      for (int k = 0; k < rangeN; k++) {
        int src = srcForOffset[k];
        String t;
        if (inrec != null) t = inrec.apply(curTexts[src], src + 1L);
        else if (src != k) t = SortApply.compose(curTexts[k], curTexts[src], left, right);
        else t = curTexts[k];
        if (outrec != null) t = outrec.apply(t, k + 1L);
        finalLines[k] = curLines[src];
        finalTexts[k] = t;
      }
    }
    for (int k = 0; k < outCount; k++) b.getLines().set(first + k, finalLines[k]);
    for (int k = 0; k < outCount; k++) b.setText(first + k, finalTexts[k]);
    if (filter && outCount < rangeN) b.removeRows(first + outCount, rangeN - outCount);
    if (!b.isFixedLrecl()) b.setLrecl(finalLrecl);
    b.touch();
    int removed = filter ? rangeN - outCount : 0;
    return sortMessage(s, removed) + (b.undoDropped() ? " - too large for UNDO" : "");
  }

  /**
   * Applica il filtro {@code UNIQUE}/{@code FIRSTDUP}/{@code LASTDUP}/
   * {@code ALLDUPS}/{@code NODUPS} alla sequenza
   * gia' ordinata, in un solo passo di undo: le righe tenute vanno nei primi
   * posti del range, la coda viene rimossa con {@link Buffer#removeRows} (una
   * sola operazione, anche per milioni di righe). I BOUNDS coprono il record
   * intero (verificato da {@link #doSort}), quindi non c'e' testo da
   * ricomporre: le {@link Line} portano gia' il testo e i flag giusti.
   */
  private String applySortFilter(Buffer b, SortSpec s, List<SortRow> sorted,
                                 int first, Outcome o) {
    int[] keep = new int[sorted.size()];
    final int[] n = {0};
    SortFilter.Stream stream = new SortFilter.Stream(s.filter, s.policy);
    SortFilter.Sink sink = pos -> keep[n[0]++] = pos;
    for (int k = 0; k < sorted.size(); k++) stream.accept(k, sorted.get(k).keys, sink);
    stream.finish(sink);
    if (s.filter == SortSpec.Filter.DUPS && n[0] == 0) {
      // il filtro terrebbe zero righe: il buffer resta intatto
      o.ok = false;
      return s.policy == SortSpec.Policy.DROP
          ? SortSpec.allDuplicates(s.token()) : SortSpec.noDuplicates(s.token());
    }
    int removed = sorted.size() - n[0];
    b.snapshot();
    for (int k = 0; k < n[0]; k++) b.getLines().set(first + k, sorted.get(keep[k]).line);
    if (removed > 0) b.removeRows(first + n[0], removed);
    b.touch();
    return sortMessage(s, removed) + (b.undoDropped() ? " - too large for UNDO" : "");
  }

  /** Esito del SORT nella status bar, con il conteggio del filtro. */
  private static String sortMessage(SortSpec s, int removed) {
    switch (s.filter) {
      case UNIQUE:
        return "Sorted - " + removed + " duplicate" + (removed == 1 ? "" : "s") + " removed";
      case DUPS:
        return "Sorted - " + removed + " row" + (removed == 1 ? "" : "s")
            + " removed (" + s.token() + ")";
      default:
        return "Sorted";
    }
  }

  /**
   * Ramo esterno del SORT: run cifrati e merge k-way nella cartella di swap,
   * poi la permutazione viene applicata in modo pigro dalla piece table (EDIT
   * su disco, {@link DiskEditSession#installSort}) oppure sul posto da
   * {@link SortApply} (buffer in memoria). La storia undo viene scartata: una
   * pre-immagine per riga di un range da milioni di righe non sta in memoria, e
   * il messaggio lo dichiara.
   */
  private String sortExternal(Buffer b, SortSpec s, List<SortSpec.Field> fields,
                              int first, int last, int sortLeft, int sortRight,
                              int finalLrecl, SortPolicy.Decision decision, Outcome o,
                              KeptRows conditionKept) {
    DiskEditSession disk = b.getDisk();
    final RecordTransform inrec = s.inrec, outrec = s.outrec;
    final boolean transform = inrec != null || outrec != null;
    Path swap;
    if (disk != null) {
      swap = disk.swapDir();
    } else {
      swap = sortSwapDir.get();
      try {
        if (swap == null) throw new IOException("missing swap directory");
        Files.createDirectories(swap);
      } catch (IOException | RuntimeException e) {
        o.ok = false;
        return SortSpace.NO_SPACE;
      }
    }
    final int base = first;
    final int n = last - first + 1;
    final boolean filter = s.filter != SortSpec.Filter.NONE;
    final boolean whole = conditionKept != null || filter;
    final int left = b.getProfile().leftBound;
    final int right = b.getProfile().rightBound;
    // Con il filtro il record intero deve stare nei BOUNDS; getLrecl() e' solo
    // il limite del file, una riga modificata puo' essere piu' lunga.
    final boolean[] tooLong = {false};
    ExternalSort.Rows rows = new ExternalSort.Rows() {
      @Override public int size() { return n; }
      @Override public boolean participates(int local) {
        boolean ex = b.isExcluded(base + local);
        if (s.xOnly && !ex) return false;
        if (s.nxOnly && ex) return false;
        return true;
      }
      @Override public boolean included(int local) {
        return conditionKept == null || conditionKept.kept(local);
      }
      @Override public String text(int local) {
        String raw = b.text(base + local);
        if (inrec != null) {
          long seq = conditionKept != null ? conditionKept.rank(local) : local + 1L;
          return inrec.apply(raw, seq);
        }
        if ((filter || conditionKept != null) && raw.length() > right) tooLong[0] = true;
        return raw;
      }
    };
    ScanProgress sp = scan("SORT", 0, n - 1, ScanProgress.Counters.NONE);
    long free = ExternalSort.freeBytes(swap);
    long budget = Math.max(4L * 1024 * 1024, decision.budgetBytes / 2);
    ExternalSort.Result r = ExternalSort.sort(swap, rows, fields, charset,
        budget, free, s.filter, s.policy, new ExternalSort.Feedback() {
          @Override public void progress(long done, long total) { tick(sp, done, 0, 0); }
          @Override public boolean cancelled() { return pump != null && pump.pump(); }
        });
    if (r.cancelled) { o.ok = false; return "Sort interrupted"; }
    if (r.error != null) { o.ok = false; return r.error; }
    if (tooLong[0]) {
      r.order.close();
      o.ok = false;
      return SortSpec.boundsRefusal(s.token());
    }
    int kept = r.order.size();
    if (filter && kept == 0) {
      // nessuna riga tenuta: il buffer resta intatto
      r.order.close();
      o.ok = false;
      return s.filter == SortSpec.Filter.DUPS && s.policy != SortSpec.Policy.DROP
          ? SortSpec.noDuplicates(s.token()) : SortSpec.allDuplicates(s.token());
    }
    if (outrec != null && outrec.hasSequence) {
      String e = outrec.overflowError("OUTREC", kept);
      if (e != null) {
        r.order.close();
        o.ok = false;
        return e;
      }
    }
    if (disk != null) {
      try {
        // whole: con condizione o filtro l'ordine e' compattato e i BOUNDS
        // coprono il record intero, quindi la riga di output e' direttamente
        // quella tenuta; keptRows da' il rango INREC fra le righe incluse.
        disk.installSort(first, last + 1, r.order, sortLeft, sortRight, whole,
            inrec, outrec, conditionKept);
      } catch (RuntimeException e) {
        r.order.close();
        o.ok = false;
        return SortSpace.TEMP_ERROR;
      }
      if (transform && !b.isFixedLrecl()) b.setLrecl(finalLrecl);
      b.discardUndo();
      b.touch();
    } else {
      try {
        int applyLeft = inrec != null ? 1 : left;
        int applyRight = inrec != null ? Integer.MAX_VALUE : right;
        SortApply.apply(b, r.order, first, last + 1, applyLeft, applyRight, whole);
        if (transform) {
          int count = r.order.size();
          for (int k = 0; k < count; k++) {
            int src = r.order.get(k);
            String t = b.text(first + k);
            if (inrec != null) {
              long seq = conditionKept != null ? conditionKept.rank(src) : src + 1L;
              t = inrec.apply(t, seq);
            }
            if (outrec != null) t = outrec.apply(t, k + 1L);
            b.setText(first + k, t);
          }
          if (!b.isFixedLrecl()) b.setLrecl(finalLrecl);
          b.touch();
        }
      } catch (RuntimeException e) {
        o.ok = false;
        return SortSpace.TEMP_ERROR;
      } finally {
        r.order.close();
      }
    }
    int condRemoved = conditionKept != null ? n - conditionKept.keptCount() : 0;
    int preFilter = conditionKept != null ? conditionKept.keptCount() : n;
    int dupRemoved = filter ? preFilter - kept : 0;
    String msg = conditionKept == null ? sortMessage(s, dupRemoved)
        : sortConditionMessage(s, condRemoved, dupRemoved, filter);
    return msg + " - too large for UNDO";
  }

  /** One row of the sort: its {@link Line} and the keys of every field. */
  private static final class SortRow {
    final Line line;
    final int[][] keys;

    SortRow(Line line, int[][] keys) {
      this.line = line;
      this.keys = keys;
    }
  }

  /** Righe massime di un TRIM che conserva la storia undo (oltre: scartata). */
  public static final int MAX_UNDO_TRIM_ROWS = 100_000;

  /**
   * TRIM: toglie i blank ({@code 0x20}) in coda al testo logico delle righe
   * del range. Estensione del clone (ISPF non ha un equivalente).
   *
   * <p>Due passate: la prima conta le righe da cambiare e stima le pre-immagini
   * undo, cosi' un comando senza effetti non apre nessuno step (il redo resta
   * valido). La seconda applica, con l'avanzamento in barra di stato e la
   * possibilita' di fermarsi con Esc. Oltre la soglia di righe o di memoria la
   * storia undo viene scartata prima di applicare: una pre-immagine per riga di
   * un file enorme non starebbe in heap (stessa semantica del SORT esterno).
   *
   * <p>Non tocca l'ordine delle righe, quindi le marche pendenti e i blocchi
   * {@code I}/{@code TS}/{@code TE} restano validi. I fixed record sono
   * rifiutati: il padding e' {@code 0x00} e la lunghezza del record e' fissa.
   */
  private String doTrim(Buffer b, List<String> a, Outcome o) {
    TrimSpec s = TrimSpec.parse(a);
    if (s.error != null) { o.ok = false; return s.error; }
    if (b.isFixedLrecl()) {
      o.ok = false;
      return "TRIM is incompatible with fixed records";
    }
    if (b.size() == 0) return "No trailing blanks";
    int from = 0, to = b.size() - 1;
    if (s.posa != null) {
      from = parsePos(b, s.posa);
      if (from < 0 || from >= b.size()) { o.ok = false; return posError(s.posa); }
    }
    if (s.posb != null) {
      to = parsePos(b, s.posb);
      if (to < 0 || to >= b.size()) { o.ok = false; return posError(s.posb); }
    }
    if (from > to) { o.ok = false; return "Label range is reversed"; }
    final boolean filter = s.xOnly || s.nxOnly;

    // Passata 1: conteggio e stima, nessuna modifica. Un Esc qui annulla tutto.
    ScanProgress sp = scan("TRIM", from, to, ScanProgress.Counters.FOUND);
    int changes = 0;
    long estimated = 0;
    boolean interrupted = false;
    for (int i = from; i <= to; i++) {
      if ((i - from + 1) % SCAN_PUMP_ROWS == 0) {
        tick(sp, i - from + 1, changes, 0);
        if (pump != null && pump.pump()) { interrupted = true; break; }
      }
      if (filter && b.isExcluded(i) != s.xOnly) continue;
      String t = b.text(i);
      if (TrimText.hasTrailingBlanks(t)) {
        changes++;
        estimated += TrimText.undoBytes(t.length());
      }
    }
    if (interrupted) { o.ok = false; return "Trim interrupted"; }
    if (changes == 0) return "No trailing blanks";

    boolean dropUndo = changes > MAX_UNDO_TRIM_ROWS
        || estimated > Buffer.DEFAULT_UNDO_BUDGET;
    if (dropUndo) b.discardUndo();
    else b.snapshot();

    // Passata 2: applica. Un Esc qui lascia il lavoro gia' fatto e lo dichiara.
    int done = 0;
    boolean stopped = false;
    for (int i = from; i <= to; i++) {
      if ((i - from + 1) % SCAN_PUMP_ROWS == 0) {
        tick(sp, i - from + 1, done, 0);
        if (pump != null && pump.pump()) { stopped = true; break; }
      }
      if (filter && b.isExcluded(i) != s.xOnly) continue;
      String t = b.text(i);
      if (TrimText.hasTrailingBlanks(t)) {
        b.setText(i, TrimText.trim(t));
        done++;
      }
    }
    b.touch();
    String msg = "Trimmed " + done + " lines";
    if (stopped) msg += " (interrupted)";
    if (dropUndo || b.undoDropped()) msg += " - too large for UNDO";
    return msg;
  }

  private String doLabel(Buffer b, List<String> a) {
    if (a.size() < 2) return "LABEL needs line# .name";
    try {
      int idx = Integer.parseInt(a.get(0)) - 1;
      if (idx < 0 || idx >= b.size()) return "Invalid line";
      b.setLabel(idx, a.get(1).startsWith(".") ? a.get(1).substring(1) : a.get(1));
      return "Label set";
    } catch (NumberFormatException e) { return "Invalid LABEL"; }
  }
}
