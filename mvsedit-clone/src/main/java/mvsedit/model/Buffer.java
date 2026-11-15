package mvsedit.model;

import mvsedit.highlight.Language;
import mvsedit.io.view.ViewSession;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/** In-memory data buffer: owns lines, viewport, cursor, dirty flag, undo. */
public class Buffer {
  /** Default record width (LRECL) of a brand new file. */
  public static final int DEFAULT_LRECL = 80;

  private final List<Line> lines = new ArrayList<>();
  private final Profile profile = new Profile();
  private final Deque<List<Line>> undo = new ArrayDeque<>();
  private final Deque<List<Line>> redo = new ArrayDeque<>();
  /** Record width (LRECL): the maximum number of characters per line. On a
   *  mainframe this is a file attribute; here it is computed when the file is
   *  opened (longest line) and can be changed by hand. It is the right-hand
   *  limit of the horizontal scroll and the width typing is limited to. */
  private int lrecl = DEFAULT_LRECL;
  /** Record fisso ({@code --lrecl}) aperto in EDIT: 0 = file di testo/VISTA. */
  private int fixedLrecl = 0;
  private String datasetName = "UNNAMED";
  private boolean dirty = false;
  private Runnable onBecameDirty; // fired once on each clean -> dirty transition
  private Language languageOverride = Language.AUTO; // menu forcing; AUTO = detect
  /** Charset actually used to read this file (shown in the status bar; may differ
   *  from Settings > Charset File when the file was not valid in that charset). */
  private String readCharset = "UTF-8";

  /** Sessione VIEW (fase 2): quando non e' null il contenuto vive sul file e
   *  il buffer e' di sola lettura. In EDIT resta null e le righe sono in
   *  {@link #lines}. */
  private ViewSession view;
  /** Nota mostrata all'apertura (perche' si e' finiti in VIEW). */
  private String openNote = "";

  // viewport (0-based)
  private int topLine = 0;   // first visible data line index
  private int leftCol = 0;   // first visible column (0-based into text)
  // cursor in data coords
  private int cursorRow = 0; // index into lines
  private int cursorCol = 0;
  /** True when the cursor is on a data cell (see {@link #isCursorOnData()}). */
  private boolean cursorOnData = true;

  public List<Line> getLines() {
    // in VIEW le righe non sono in memoria: chi prova a iterarle e' codice di
    // modifica e non deve arrivarci (i comandi sono bloccati da ViewPolicy)
    return view == null ? lines : Collections.emptyList();
  }

  /** Buffer di sola lettura su un file aperto in VIEW. */
  public static Buffer view(ViewSession session, String name) {
    Buffer b = new Buffer();
    b.view = session;
    b.datasetName = name == null || name.isEmpty() ? "UNNAMED" : name;
    b.readCharset = session.charset().name();
    b.refreshViewMeta();
    return b;
  }

  /** La sessione VIEW, oppure null in EDIT. */
  public ViewSession getView() { return view; }

  /** True in VIEW (sola lettura, contenuto sul file). */
  public boolean isView() { return view != null; }

  /** True mentre lo store VIEW sta costruendo l'indice (buffer ancora vuoto). */
  public boolean isViewIndexing() { return view != null && view.isIndexing(); }

  /** Riallinea LRECL e charset dopo che l'indice VIEW e' pronto. */
  public void refreshViewMeta() {
    if (view == null) return;
    int max = view.lrecl();
    if (max > 0) setLreclRaw(max);
    // come in EDIT: i bound di default sono l'intero record (per una sessione a
    // record fissi il record e' esattamente --lrecl, padding compreso)
    profile.leftBound = 1;
    profile.rightBound = getLrecl();
    readCharset = view.charset().name();
  }

  /**
   * True quando la larghezza del record e' un attributo del file fissato
   * all'apertura ({@code --lrecl}): non si ricalcola dal contenuto e non si
   * cambia dalla status bar. Vale sia per l'EDIT fixed sia per la VIEW fixed.
   */
  public boolean isFixedLrecl() { return fixedLrecl > 0 || (view != null && view.isFixed()); }

  /** True per un file a record fissi aperto in EDIT (non in VIEW). */
  public boolean isFixedEdit() { return fixedLrecl > 0; }

  /** LRECL fisso impostato dall'EDIT fixed (0 per testo e VIEW). */
  public int getFixedLrecl() { return fixedLrecl; }

  /**
   * Imposta lo stato di record fisso EDIT. LRECL diventa il valore fissato e
   * non viene piu' ricalcolato; il padding (0x00) resta implicito.
   */
  public void setFixedLrecl(int n) {
    fixedLrecl = Math.max(0, n);
    if (fixedLrecl > 0) lrecl = fixedLrecl;
  }

  /** True quando una riga logica sta nel record fisso (o il buffer e' testo). */
  public boolean fitsRecord(String text) {
    return !isFixedEdit() || (text == null ? 0 : text.length()) <= getLrecl();
  }

  /**
   * Byte del record: in EDIT fixed il testo logico codificato con il charset
   * di lettura e completato a LRECL con {@code 0x00}; in una VIEW fixed i byte
   * veri del file; null per testo/VIEW testuale.
   *
   * <p>Valgono solo con il Charset Hex uguale a {@link #viewCharset()}: con un
   * altro charset i nibble si ricavano dal testo (menu Charset Hex operativo,
   * vedi {@code HexView.rawBytes}).
   */
  public byte[] rowBytes(int row) {
    if (fixedLrecl > 0) {
      if (row < 0 || row >= lines.size()) return null;
      byte[] enc = lines.get(row).getText().getBytes(charset());
      byte[] out = new byte[fixedLrecl];
      System.arraycopy(enc, 0, out, 0, Math.min(enc.length, out.length));
      return out;
    }
    return view == null ? null : view.rowBytes(row);
  }

  /** Charset con cui la VIEW ha letto il file; in EDIT fixed quello di lettura. */
  public java.nio.charset.Charset viewCharset() {
    if (fixedLrecl > 0) return charset();
    return view == null ? null : view.charset();
  }

  /** Byte dello spazio nel charset di lettura (celle hex oltre il record). */
  public int spaceByte() {
    if (fixedLrecl > 0) return 0x00; // padding fixed: sempre 0x00
    return view == null ? 0x20 : view.spaceByte() & 0xFF;
  }

  private java.nio.charset.Charset charset() {
    try {
      return java.nio.charset.Charset.forName(readCharset);
    } catch (Exception e) {
      return java.nio.charset.StandardCharsets.ISO_8859_1;
    }
  }

  /** Nota di apertura (es. "Opened in VIEW: file too large"), "" se nessuna. */
  public String getOpenNote() { return openNote; }
  public void setOpenNote(String note) { this.openNote = note == null ? "" : note; }

  /** Chiude lo store VIEW (la finestra non mostra piu' il file). */
  public void closeView() {
    ViewSession v = view;
    view = null;
    if (v != null) v.close();
  }

  /**
   * Sostituisce il contenuto con quello di {@code other} (Replace / Open in
   * place): copia le righe in EDIT, oppure <b>adotta</b> la sessione VIEW, che
   * passa di proprieta' a questo buffer. La finestra tiene la stessa istanza
   * di Buffer, quindi panel e controller non vanno ricablati.
   */
  public void adopt(Buffer other) {
    if (other == this) return;
    closeView();
    lines.clear();
    if (other.view != null) {
      view = other.view;
      other.view = null;
    } else {
      lines.addAll(other.lines);
    }
    profile.caps = other.profile.caps;
    profile.numbers = other.profile.numbers;
    profile.hexMode = other.profile.hexMode;
    profile.leftBound = other.profile.leftBound;
    profile.rightBound = other.profile.rightBound;
    profile.nulls = other.profile.nulls;
    profile.tabs.copyFrom(other.profile.tabs);
    profile.tabsOn = other.profile.tabsOn;
    profile.tabsAll = other.profile.tabsAll;
    profile.mask.copyFrom(other.profile.mask);
    profile.hideExcluded = other.profile.hideExcluded;
    profile.name = other.profile.name;
    lrecl = other.lrecl;
    fixedLrecl = other.fixedLrecl;
    datasetName = other.datasetName;
    readCharset = other.readCharset;
    languageOverride = other.languageOverride;
    dirty = other.dirty;
    openNote = other.openNote;
    topLine = 0;
    leftCol = 0;
    cursorRow = 0;
    cursorCol = 0;
    cursorOnData = true;
    invalidatePending();
    clearUndo();
    if (view != null) refreshViewMeta();
  }
  public Profile getProfile() { return profile; }
  /** Record width (LRECL): the maximum number of characters per line. */
  public int getLrecl() { return fixedLrecl > 0 ? fixedLrecl : lrecl; }
  /** Set the record width; the value is clamped to 1..{@link Integer#MAX_VALUE}
   *  (the width is an {@code int}: there is no narrower limit). Ignored when the
   *  width is a file attribute of a fixed-record VIEW (--lrecl). */
  public void setLrecl(int n) {
    if (isFixedLrecl()) return; // attributo del file: non si cambia
    setLreclRaw(n);
  }

  private void setLreclRaw(int n) { lrecl = Math.max(1, n); }

  /** Recompute the record width from the content (longest line). */
  public int scanLrecl() {
    if (view != null || fixedLrecl > 0) return getLrecl(); // attributo del file
    int max = 0;
    for (Line l : lines) max = Math.max(max, l.getText().length());
    setLrecl(Math.max(max, 1));
    return lrecl;
  }
  public String getDatasetName() { return datasetName; }
  public void setDatasetName(String n) { this.datasetName = n; }
  /** Charset the file was read with (menu setting when nothing was read yet). */
  public String getReadCharset() { return readCharset; }
  public void setReadCharset(String c) { this.readCharset = c == null ? "UTF-8" : c; }
  public boolean isDirty() { return dirty; }
  public void setDirty(boolean d) { if (d) markDirty(); else dirty = false; }
  /** Notify on the first edit only (clean -> dirty); a save re-arms it. */
  public void setOnBecameDirty(Runnable r) { this.onBecameDirty = r; }
  private void markDirty() {
    if (view != null) return; // sola lettura
    if (dirty) return;
    dirty = true;
    if (onBecameDirty != null) onBecameDirty.run();
  }
  public Language getLanguageOverride() { return languageOverride; }
  public void setLanguageOverride(Language l) { this.languageOverride = l == null ? Language.AUTO : l; }

  /** Data width of the record: the record width (LRECL). */
  public int dataWidth() { return lrecl; }

  public int getTopLine() { return topLine; }
  public void setTopLine(int t) { this.topLine = Math.max(0, t); }
  public int getLeftCol() { return leftCol; }
  public void setLeftCol(int c) { this.leftCol = Math.max(0, c); }
  public int getCursorRow() { return cursorRow; }
  public void setCursorRow(int r) { this.cursorRow = Math.max(0, Math.min(Math.max(0, size() - 1), r)); }
  public int getCursorCol() { return cursorCol; }
  public void setCursorCol(int c) { this.cursorCol = Math.max(0, c); }
  /** True when the cursor is on a data cell. On the prefix, on the markers or
   *  on the excluded-lines placeholder the column is not a file column, so the
   *  horizontal scroll cannot align itself to it (it pages instead). */
  public boolean isCursorOnData() { return cursorOnData; }
  public void setCursorOnData(boolean v) { this.cursorOnData = v; }

  public int size() { return view == null ? lines.size() : view.size(); }

  /** La {@code Line} in memoria; in VIEW non esiste e il chiamante sbaglia. */
  public Line line(int i) {
    if (view != null) throw new IllegalStateException("no Line objects in VIEW mode");
    return lines.get(i);
  }

  // ---------------------------------------------------------------------
  // Row seam. La vista (paint, FIND, copia, highlighter) e i comandi che
  // agiscono sullo stato di riga non devono materializzare una Line: in EDIT
  // questi accessori delegano alla Line, nella VIEW (fase 2) allo store su
  // file. Cosi' cambia solo il modello di memoria, non i chiamanti.
  // ---------------------------------------------------------------------

  /** True quando il buffer e' interamente in memoria e modificabile (EDIT). */
  public boolean isEdit() { return view == null; }

  /** Testo di una riga (percorso di lettura). */
  public String text(int row) { return view == null ? lines.get(row).getText() : view.text(row); }

  /**
   * Scansione completa (FIND ALL, EXCLUDE ALL): nella VIEW la riga si legge
   * senza popolare la cache, che su un file da milioni di righe si riempirebbe e
   * svuoterebbe una riga alla volta. In EDIT non fa nulla.
   */
  public void beginScan() { if (view != null) view.setScan(true); }
  public void endScan() { if (view != null) view.setScan(false); }

  public boolean isExcluded(int row) { return view == null ? lines.get(row).isExcluded() : view.isExcluded(row); }
  public void setExcluded(int row, boolean v) {
    if (view == null) lines.get(row).setExcluded(v); else view.setExcluded(row, v);
  }

  /**
   * Last row of the excluded run that contains {@code row} ({@code row} when it
   * is not excluded). In VIEW the flags are a {@code BitSet}, so the run is
   * resolved a word at a time: an EXCLUDE that hides the whole 10-million-line
   * file does not turn every paint into a full scan.
   */
  public int excludedRunEnd(int row) {
    if (row < 0) return row;
    if (view != null) return view.excludedRunEnd(row);
    int size = lines.size();
    if (row >= size || !lines.get(row).isExcluded()) return row;
    int k = row;
    while (k + 1 < size && lines.get(k + 1).isExcluded()) k++;
    return k;
  }

  /** First row of the excluded run that contains {@code row}. */
  public int excludedRunStart(int row) {
    if (row < 0) return row;
    if (view != null) return view.excludedRunStart(row);
    int size = lines.size();
    if (row >= size || !lines.get(row).isExcluded()) return row;
    int k = row;
    while (k > 0 && lines.get(k - 1).isExcluded()) k--;
    return k;
  }
  public boolean isRulerAbove(int row) { return view == null ? lines.get(row).isRulerAbove() : view.isRulerAbove(row); }
  public void setRulerAbove(int row, boolean v) {
    if (view == null) lines.get(row).setRulerAbove(v); else view.setRulerAbove(row, v);
  }
  public boolean isBndsAbove(int row) { return view == null ? lines.get(row).isBndsAbove() : view.isBndsAbove(row); }
  public void setBndsAbove(int row, boolean v) {
    if (view == null) lines.get(row).setBndsAbove(v); else view.setBndsAbove(row, v);
  }
  public boolean isTabsAbove(int row) { return view == null ? lines.get(row).isTabsAbove() : view.isTabsAbove(row); }
  public void setTabsAbove(int row, boolean v) {
    if (view == null) lines.get(row).setTabsAbove(v); else view.setTabsAbove(row, v);
  }
  /** MASK line command: the virtual {@code =MASK>} row is shown above this line. */
  public boolean isMaskAbove(int row) { return view == null ? lines.get(row).isMaskAbove() : view.isMaskAbove(row); }
  public void setMaskAbove(int row, boolean v) {
    if (view == null) lines.get(row).setMaskAbove(v); else view.setMaskAbove(row, v);
  }
  public boolean isHex(int row) { return view == null ? lines.get(row).isHex() : view.isHex(row); }
  public void setHex(int row, boolean v) {
    if (view == null) lines.get(row).setHex(v); else view.setHex(row, v);
  }
  public String label(int row) { return view == null ? lines.get(row).getLabel() : view.label(row); }
  public void setLabel(int row, String l) {
    if (view == null) lines.get(row).setLabel(l); else view.setLabel(row, l);
  }
  public String changeFlag(int row) { return view == null ? lines.get(row).getChangeFlag() : null; }
  public void setChangeFlag(int row, String f) {
    if (view == null) lines.get(row).setChangeFlag(f);
  }
  public boolean isPendingInsert(int row) { return view == null && lines.get(row).isPendingInsert(); }
  public void setPendingInsert(int row, boolean v) {
    if (view == null) lines.get(row).setPendingInsert(v);
  }
  public boolean isPendingMulti(int row) { return view == null && lines.get(row).isPendingMulti(); }
  public void setPendingMulti(int row, boolean v) {
    if (view == null) lines.get(row).setPendingMulti(v);
  }
  public boolean isChanged(int row) { return view == null && lines.get(row).isChanged(); }

  // ---- display numbers (the prefix line numbers) ----
  // A pending inserted line has no number and does not consume one, so the
  // number of a row is its position plus one, minus the pending rows above it.
  // Counting them row by row was O(file) at every repaint (11 ms on a 100k-line
  // file), so the pending rows are listed once and kept until the pending state
  // changes (the epoch in Line).
  //
  // The cached list is also checked against the buffer itself: a pending row
  // can disappear without touching a flag (the blank rows of a TS/I[n] batch
  // are removed when the batch is finalized, undo restores a whole list), and a
  // stale index would give the rows below a duplicated number. The check is
  // O(pending rows), not O(file), so the paint cost does not change.
  private long pendingEpoch = -1;
  private int pendingSize = -1;
  private int[] pendingRows = new int[0];

  /** The pending-insert rows of this buffer (cached until the state changes). */
  private int[] pendingRows() {
    long now = Line.pendingEpoch();
    int size = lines.size();
    if (now == pendingEpoch && size == pendingSize && cachedRowsStillPending()) return pendingRows;
    pendingEpoch = now;
    pendingSize = size;
    int n = 0;
    for (Line l : lines) if (l.isPendingInsert()) n++;
    if (n == 0) { pendingRows = new int[0]; return pendingRows; }
    int[] out = new int[n];
    int k = 0;
    for (int i = 0; i < lines.size() && k < n; i++) if (lines.get(i).isPendingInsert()) out[k++] = i;
    pendingRows = out;
    return pendingRows;
  }

  /** True when every cached row is still a pending row of this buffer. */
  private boolean cachedRowsStillPending() {
    int[] rows = pendingRows;
    for (int p : rows) if (p >= lines.size() || !lines.get(p).isPendingInsert()) return false;
    return true;
  }

  /** Throw the pending-row cache away (a whole list was replaced: undo/redo/adopt). */
  private void invalidatePending() {
    pendingEpoch = -1;
    pendingSize = -1;
  }

  /** 1-based number shown in the prefix of a row (pending rows take none). */
  public int displayNumber(int row) {
    if (view != null) return Math.max(1, row + 1); // nessuna riga pendente in VIEW
    if (row < 0 || row >= lines.size()) return Math.max(1, row + 1);
    int[] pend = pendingRows();
    int n = row + 1;
    for (int p : pend) { if (p <= row) n--; else break; }
    return n;
  }

  private List<Line> copyLines() {
    List<Line> cp = new ArrayList<>(lines.size());
    for (Line l : lines) cp.add(l.clone());
    return cp;
  }

  public void snapshot() {
    if (view != null) return; // sola lettura: nessuno snapshot, nessuna modifica
    undo.push(copyLines());
    if (undo.size() > 50) undo.removeLast();
    redo.clear(); // a brand-new edit invalidates the redo branch
  }
  /** @return true when undone */
  public boolean undo() {
    if (view != null) return false;
    if (undo.isEmpty()) return false;
    redo.push(copyLines());
    if (redo.size() > 50) redo.removeLast();
    lines.clear();
    lines.addAll(undo.pop());
    invalidatePending(); // le righe pendenti sono tornate con la lista
    markDirty();
    clamp();
    return true;
  }
  /** @return true when redone */
  public boolean redo() {
    if (view != null) return false;
    if (redo.isEmpty()) return false;
    undo.push(copyLines());
    if (undo.size() > 50) undo.removeLast();
    lines.clear();
    lines.addAll(redo.pop());
    invalidatePending();
    markDirty();
    clamp();
    return true;
  }

  /** Drop undo/redo history (e.g. after opening another file in place). */
  public void clearUndo() { undo.clear(); redo.clear(); }

  public void touch() { if (view == null) markDirty(); }

  private long lastStroke = 0;
  /** Coalesce per-keystroke snapshots (one undo step per ~1s of typing). */
  public void snapshotOncePerStroke() {
    if (view != null) return;
    long now = System.currentTimeMillis();
    if (now - lastStroke > 1000) { snapshot(); lastStroke = now; }
  }

  public Line getGridRowSafe(int r) {
    if (view != null) return null; // in VIEW non esiste una Line
    return (r < 0 || r >= lines.size()) ? null : lines.get(r);
  }

  public void clamp() {
    int n = size();
    if (topLine > Math.max(0, n - 1)) topLine = Math.max(0, n - 1);
    if (cursorRow > n - 1) cursorRow = Math.max(0, n - 1);
  }

}
