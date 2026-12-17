package mvsedit.model;

import mvsedit.highlight.Language;
import mvsedit.io.disk.DiskEditSession;
import mvsedit.io.view.ViewSession;

import java.util.*;

/** In-memory data buffer: owns lines, viewport, cursor, dirty flag, undo. */
public class Buffer {
  /** Default record width (LRECL) of a brand new file. */
  public static final int DEFAULT_LRECL = 80;
  /**
   * Massimo LRECL di un file a <b>record fissi</b> (32760, il limite dei
   * record di lunghezza variabile ISPF). Vale solo per il formato fixed
   * dichiarato esplicitamente: il LRECL di un file di testo e' la riga piu'
   * lunga e non ha questo limite.
   */
  public static final int MAX_FIXED_LRECL = 32760;
  /** Undo levels kept, as before the delta log. */
  public static final int MAX_UNDO_FRAMES = 50;
  /** Memory the undo history may hold (pre-images and removed lines). */
  public static final long DEFAULT_UNDO_BUDGET = 64L * 1024 * 1024;
  /**
   * Righe massime che una singola cancellazione tiene come pre-immagine per
   * l'undo. Oltre questa soglia la storia viene scartata (la cancellazione
   * resta, ma non e' annullabile): clonare milioni di righe, soprattutto in
   * EDIT su disco, bloccherebbe la session e consumerebbe tutta la memoria.
   */
  public static final int MAX_UNDO_DELETE_ROWS = 100_000;

  private final List<Line> lines = new ArrayList<>();
  /** {@link #getLines()}: the same list, but every structural change is
   *  recorded in the open undo frame (see {@link #snapshot()}). Buffer's own
   *  undo/redo/adopt code uses {@link #lines} directly, on purpose. */
  private final List<Line> rows = new RowList();
  private final Profile profile = new Profile();
  private final Deque<UndoFrame> undo = new ArrayDeque<>();
  private final Deque<UndoFrame> redo = new ArrayDeque<>();
  /** Open undo frame: null until the first {@link #snapshot()} (or after an
   *  undo/redo/clear), exactly like the old full snapshots: what is loaded or
   *  built before the first edit is the baseline and is not undoable. */
  private UndoFrame frame;
  private long undoBudget = DEFAULT_UNDO_BUDGET;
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
  /**
   * Timeline dell'undo per il flag "modificato": ogni frame chiuso produce uno
   * stato con un id monotono ({@link UndoFrame#state}); 0 e' la versione di
   * partenza. {@link #cleanState} e' lo stato salvato su disco, {@code floorState}
   * il piu' vecchio stato ancora raggiungibile quando i frame piu' vecchi sono
   * stati scartati (limite di livelli o di memoria). Il file e' modificato solo
   * se lo stato corrente non e' quello pulito <b>o</b> quello pulito non e' piu'
   * raggiungibile.
   */
  private long stateSeq;
  private long currentState;
  private long cleanState;
  private long floorState;
  /** Modifica avvenuta fuori da uno step: nessun undo puo' annullarla. */
  private boolean stateLost;
  /** L'ultimo step aperto e' stato scartato per il budget di memoria: il
   *  comando in corso lo dichiara con {@link #undoDropped()}. */
  private boolean undoDropped;
  private Language languageOverride = Language.AUTO; // menu forcing; AUTO = detect
  /** Charset actually used to read this file (shown in the status bar; may differ
   *  from Settings > Charset File when the file was not valid in that charset). */
  private String readCharset = "UTF-8";

  /** Sessione VIEW (fase 2): quando non e' null il contenuto vive sul file e
   *  il buffer e' di sola lettura. In EDIT resta null e le righe sono in
   *  {@link #lines}. */
  private ViewSession view;
  /** Blocco di sessione di un EDIT ({@code LOCK}): il file resta in memoria e
   *  si comporta come una VIEW per le modifiche, ma non lo e' ({@link #isEdit()}
   *  resta true). Non e' persistito e non entra nell'undo. */
  private boolean locked;
  /**
   * EDIT su disco (file molto grande): quando non e' null le righe vivono in
   * una piece table su file + journal, non in {@link #lines}. Il buffer resta
   * modificabile ({@link #isView()} e' false).
   */
  private DiskEditSession disk;
  /** {@link #getLines()} in modalita' disco: registra le modifiche per l'undo. */
  private final List<Line> diskRows = new DiskRowList();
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
    if (view != null) return Collections.emptyList();
    return disk != null ? diskRows : rows;
  }

  /** Buffer EDIT su disco su un file grande (indice in background). */
  public static Buffer disk(DiskEditSession session, String name) {
    Buffer b = new Buffer();
    b.disk = session;
    b.datasetName = name == null || name.isEmpty() ? "UNNAMED" : name;
    b.readCharset = session.charset().name();
    b.refreshDiskMeta();
    return b;
  }

  /** La sessione EDIT su disco, oppure null. */
  public DiskEditSession getDisk() { return disk; }

  /** True in EDIT su disco (modificabile, righe sul file + journal). */
  public boolean isDiskEdit() { return disk != null; }

  /** Versione del testo per la cache dell'highlighter: 0 in memoria (il
   *  confronto per identita' basta), cresce nell'EDIT su disco. */
  public long textGeneration() { return disk == null ? 0 : disk.textGeneration(); }

  /** Allinea LRECL e charset dopo che l'indice dell'EDIT su disco e' pronto. */
  public void refreshDiskMeta() {
    if (disk == null) return;
    int max = disk.lrecl();
    if (max > 0) {
      if (disk.isFixed()) setFixedLrecl(max); // record fissi: attributo del file
      else setLreclRaw(max);
    }
    profile.leftBound = 1;
    profile.rightBound = getLrecl();
    readCharset = disk.charset().name();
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

  /** True quando un EDIT e' stato bloccato con {@code LOCK}. */
  public boolean isLocked() { return locked; }

  /** True quando le modifiche sono vietate: VIEW o EDIT bloccato. */
  public boolean isReadOnly() { return isView() || locked; }

  /** True quando il buffer e' un EDIT modificabile (ne' VIEW ne' bloccato). */
  public boolean isEditable() { return !isReadOnly(); }

  /** Applica o toglie il blocco di sessione ({@code LOCK}/{@code UNLOCK}). */
  public void setLocked(boolean v) { locked = v; }

  /** True mentre lo store VIEW sta costruendo l'indice (buffer ancora vuoto). */
  public boolean isViewIndexing() { return view != null && view.isIndexing(); }

  /** True mentre l'EDIT su disco sta costruendo l'indice. */
  public boolean isDiskIndexing() { return disk != null && disk.isIndexing(); }

  /** True mentre un'apertura (VIEW o EDIT su disco) sta indicizzando. */
  public boolean isIndexing() { return isViewIndexing() || isDiskIndexing(); }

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
      if (disk != null) {
        byte[] raw = disk.rowBytes(row); // record originale: byte veri, padding compreso
        if (raw != null) return raw;
        return fixedEncoded(text(row)); // riga modificata: si ricodifica il testo
      }
      if (row < 0 || row >= lines.size()) return null;
      return fixedEncoded(lines.get(row).getText());
    }
    return view == null ? null : view.rowBytes(row);
  }

  /** Il testo codificato nel charset di lettura, completato a LRECL con 0x00. */
  private byte[] fixedEncoded(String text) {
    byte[] enc = (text == null ? "" : text).getBytes(charset());
    byte[] out = new byte[fixedLrecl];
    System.arraycopy(enc, 0, out, 0, Math.min(enc.length, out.length));
    return out;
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

  /** Chiude lo store VIEW / EDIT su disco (la finestra non mostra piu' il file). */
  public void closeView() {
    ViewSession v = view;
    view = null;
    if (v != null) v.close();
    DiskEditSession d = disk;
    disk = null;
    if (d != null) d.close();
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
    } else if (other.disk != null) {
      disk = other.disk;
      other.disk = null;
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
    locked = other.locked;
    openNote = other.openNote;
    topLine = 0;
    leftCol = 0;
    cursorRow = 0;
    cursorCol = 0;
    cursorOnData = true;
    invalidatePending();
    clearUndo();
    if (view != null) refreshViewMeta();
    if (disk != null) refreshDiskMeta();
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
    if (view != null || disk != null || fixedLrecl > 0) return getLrecl(); // attributo del file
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
  /**
   * Save path: {@code setDirty(false)} chiude lo step aperto e registra lo
   * stato corrente come versione pulita, cosi' un undo fino a quel punto
   * riporta il tab a "non modificato" e un redo lo rimarca.
   */
  public void setDirty(boolean d) {
    if (d) { markDirty(); return; }
    closeFrame();
    cleanState = currentState;
    stateLost = false; // il contenuto scritto e' ora lo stato pulito
    undoDropped = false;
    dirty = false;
  }
  /** Notify on the first edit only (clean -> dirty); a save re-arms it. */
  public void setOnBecameDirty(Runnable r) { this.onBecameDirty = r; }

  /** Una modifica fuori da uno step (nessuno snapshot aperto) non e'
   *  annullabile: lo stato pulito non e' piu' raggiungibile, cosi' il file
   *  resta modificato anche dopo un undo completo. */
  private void markDirty() {
    if (view != null) return; // sola lettura
    if (frame == null) stateLost = true;
    refreshDirty();
  }

  /** Ricalcola "modificato" dalla timeline dell'undo, notificando solo al
   *  passaggio pulito -> modificato. */
  private void refreshDirty() {
    boolean d = stateLost
        || currentState != cleanState
        || (frame != null && !frame.isEmpty())
        || !stateReachable(cleanState);
    if (d == dirty) return;
    dirty = d;
    if (d && onBecameDirty != null) onBecameDirty.run();
  }

  /** True quando lo stato pulito e' ancora nell'undo/redo o e' il piu' vecchio
   *  stato raggiungibile (i frame piu' vecchi sono stati scartati). */
  private boolean stateReachable(long id) {
    if (id == floorState) return true;
    for (UndoFrame f : undo) if (f.state == id) return true;
    for (UndoFrame f : redo) if (f.state == id) return true;
    return false;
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

  public int size() {
    if (view != null) return view.size();
    if (disk != null) return disk.size();
    return lines.size();
  }

  /**
   * Stima della memoria heap occupata da questo buffer, usata dal controller
   * per togliere dai budget dei tab successivi (vedi
   * {@link mvsedit.io.view.OpenPolicy}). Non e' un conteggio esatto: testo
   * UTF-16 (2 byte per char), un overhead per riga, la cronologia undo/redo e,
   * per VIEW / EDIT su disco, i budget delle sessioni. Headless e O(righe) solo
   * per i buffer in memoria; VIEW e disco rispondono con i loro contatori.
   */
  public long memoryBytes() {
    if (view != null) return view.memoryBytes();
    if (disk != null) return disk.memoryBytes() + undoBytes();
    long n = 64L * lines.size() + undoBytes();
    for (Line l : lines) n += 2L * l.getText().length();
    return n;
  }

  /** La {@code Line} in memoria; in VIEW non esiste e il chiamante sbaglia. */
  public Line line(int i) {
    if (view != null) throw new IllegalStateException("no Line objects in VIEW mode");
    if (disk != null) return disk.line(i);
    return lines.get(i);
  }

  // ---------------------------------------------------------------------
  // Mutations. Structure goes through {@link #getLines()} (the RowList) and
  // text changes through {@link #setText}: both feed the open undo step, so
  // undo no longer needs a copy of the whole buffer.
  // ---------------------------------------------------------------------

  /** Insert a row; recorded by the open undo step. */
  public void insertLine(int at, Line l) { getLines().add(at, l); }
  /** Remove a row; recorded by the open undo step. */
  public void removeLine(int at) { getLines().remove(at); }
  /** Replace a row (SORT); recorded by the open undo step. */
  public void replaceLine(int at, Line l) { getLines().set(at, l); }

  /**
   * Cancella in blocco {@code count} righe a partire da {@code from}, in un
   * solo passo di undo. E' il percorso delle cancellazioni grandi (DD..DD,
   * D[n], DELETE): in memoria e' una sola {@code subList().clear()}, in EDIT su
   * disco la piece table perde l'intervallo in O(blocchi) senza materializzare
   * le righe originali.
   *
   * <p>Oltre {@link #MAX_UNDO_DELETE_ROWS} righe, oppure quando le
   * pre-immagini superano il budget di memoria dell'undo, non si salvano le
   * righe cancellate: la storia dell'undo viene scartata perche' un undo
   * precedente non potrebbe comunque ricostruire lo stato senza le righe
   * cancellate.
   *
   * @return {@code true} quando la cancellazione e' annullabile, {@code false}
   *         quando la storia e' stata scartata
   */
  public boolean removeRows(int from, int count) {
    if (view != null || count <= 0) return true;
    int n = size();
    if (from < 0) { count += from; from = 0; }
    if (from < 0 || from >= n) return true;
    if ((long) from + count > n) count = n - from;
    if (count <= 0) return true;

    if (count > MAX_UNDO_DELETE_ROWS) {
      discardUndoForLargeChange();
      if (disk != null) disk.removeRange(from, count);
      else lines.subList(from, from + count).clear();
      return false;
    }

    if (disk != null) {
      if (frame == null) { // nessuno step aperto: niente pre-immagini da copiare
        disk.removeRange(from, count);
        return true;
      }
      List<Line> removed = new ArrayList<>(count);
      long bytes = 48; // l'Op che raccoglie l'intervallo
      for (int i = 0; i < count; i++) {
        Line l = disk.line(from + i);
        Line copy = l == null ? new Line("") : l.clone();
        removed.add(copy);
        bytes += 48 + 2L * copy.getText().length();
        if (bytes > undoBudget) {
          discardUndoForLargeChange();
          disk.removeRange(from, count);
          return false;
        }
      }
      disk.removeRange(from, count);
      recordRemoveRows(from, removed);
    } else {
      if (frame != null) {
        long bytes = 48;
        for (int i = from; i < from + count; i++) {
          bytes += 48 + 2L * lines.get(i).getText().length();
          if (bytes > undoBudget) {
            discardUndoForLargeChange();
            lines.subList(from, from + count).clear();
            return false;
          }
        }
      }
      if (frame == null) { // niente step: nessuna copia da conservare
        lines.subList(from, from + count).clear();
        return true;
      }
      List<Line> removed = new ArrayList<>(lines.subList(from, from + count));
      lines.subList(from, from + count).clear();
      recordRemoveRows(from, removed);
    }
    return true;
  }

  /** La storia non puo' ricostruire una cancellazione troppo grande: si
   *  riparte da qui, e il buffer resta modificato (lo stato pulito non e' piu'
   *  raggiungibile). */
  private void discardUndoForLargeChange() {
    undo.clear();
    redo.clear();
    frame = null;
    floorState = currentState;
    stateLost = true;
    undoDropped = true;
    refreshDirty();
  }

  /**
   * True quando l'ultimo {@link #snapshot()} ha dovuto scartare lo step aperto
   * (o una cancellazione in blocco non e' entrata nel budget undo): il comando
   * aggiunge {@code - too large for UNDO} al suo messaggio.
   */
  public boolean undoDropped() { return undoDropped; }

  /**
   * Scarta la storia undo di una modifica che non registra pre-immagini per
   * riga (il SORT esterno su disco): il buffer resta modificato e gli stati
   * precedenti non sono piu' raggiungibili.
   */
  public void discardUndo() { discardUndoForLargeChange(); }

  /** Change the text of a row (marks it changed) and record the old text. */
  public void setText(int row, String text) { changeText(row, text, true); }

  /** Like {@link #setText} without marking the row changed (masks, loaders). */
  public void setTextSilent(int row, String text) { changeText(row, text, false); }

  private void changeText(int row, String text, boolean markChanged) {
    if (view != null) return;
    String next = text == null ? "" : text;
    String before = text(row);
    if (before.equals(next)) return;
    if (disk != null) {
      disk.setText(row, next, markChanged);
      recordSet(row, before, next);
      return;
    }
    Line l = lines.get(row);
    if (markChanged) l.setText(next); else l.setTextSilent(next);
    recordSet(row, before, next);
  }

  // ---------------------------------------------------------------------
  // Row seam. La vista (paint, FIND, copia, highlighter) e i comandi che
  // agiscono sullo stato di riga non devono materializzare una Line: in EDIT
  // questi accessori delegano alla Line, nella VIEW (fase 2) allo store su
  // file. Cosi' cambia solo il modello di memoria, non i chiamanti.
  // ---------------------------------------------------------------------

  /** True quando il buffer e' un EDIT in memoria (anche se bloccato con LOCK). */
  public boolean isEdit() { return view == null; }

  /** Testo di una riga (percorso di lettura). */
  public String text(int row) {
    if (view != null) return view.text(row);
    if (disk != null) return disk.text(row);
    return lines.get(row).getText();
  }

  /**
   * Scansione completa (FIND ALL, EXCLUDE ALL): nella VIEW la riga si legge
   * senza popolare la cache, che su un file da milioni di righe si riempirebbe e
   * svuoterebbe una riga alla volta. In EDIT non fa nulla.
   */
  public void beginScan() { if (view != null) view.setScan(true); }
  public void endScan() { if (view != null) view.setScan(false); }

  public boolean isExcluded(int row) {
    if (view != null) return view.isExcluded(row);
    if (disk != null) return disk.isExcluded(row);
    return lines.get(row).isExcluded();
  }
  public void setExcluded(int row, boolean v) {
    if (view != null) view.setExcluded(row, v);
    else if (disk != null) disk.setExcluded(row, v);
    else lines.get(row).setExcluded(v);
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
    if (disk != null) return disk.excludedRunEnd(row);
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
    if (disk != null) return disk.excludedRunStart(row);
    int size = lines.size();
    if (row >= size || !lines.get(row).isExcluded()) return row;
    int k = row;
    while (k > 0 && lines.get(k - 1).isExcluded()) k--;
    return k;
  }
  public boolean isRulerAbove(int row) {
    if (view != null) return view.isRulerAbove(row);
    if (disk != null) return disk.isRulerAbove(row);
    return lines.get(row).isRulerAbove();
  }
  public void setRulerAbove(int row, boolean v) {
    if (view != null) view.setRulerAbove(row, v);
    else if (disk != null) disk.setRulerAbove(row, v);
    else lines.get(row).setRulerAbove(v);
  }
  public boolean isBndsAbove(int row) {
    if (view != null) return view.isBndsAbove(row);
    if (disk != null) return disk.isBndsAbove(row);
    return lines.get(row).isBndsAbove();
  }
  public void setBndsAbove(int row, boolean v) {
    if (view != null) view.setBndsAbove(row, v);
    else if (disk != null) disk.setBndsAbove(row, v);
    else lines.get(row).setBndsAbove(v);
  }
  public boolean isTabsAbove(int row) {
    if (view != null) return view.isTabsAbove(row);
    if (disk != null) return disk.isTabsAbove(row);
    return lines.get(row).isTabsAbove();
  }
  public void setTabsAbove(int row, boolean v) {
    if (view != null) view.setTabsAbove(row, v);
    else if (disk != null) disk.setTabsAbove(row, v);
    else lines.get(row).setTabsAbove(v);
  }
  /** MASK line command: the virtual {@code =MASK>} row is shown above this line. */
  public boolean isMaskAbove(int row) {
    if (view != null) return view.isMaskAbove(row);
    if (disk != null) return disk.isMaskAbove(row);
    return lines.get(row).isMaskAbove();
  }
  public void setMaskAbove(int row, boolean v) {
    if (view != null) view.setMaskAbove(row, v);
    else if (disk != null) disk.setMaskAbove(row, v);
    else lines.get(row).setMaskAbove(v);
  }
  public boolean isHex(int row) {
    if (view != null) return view.isHex(row);
    if (disk != null) return disk.isHex(row);
    return lines.get(row).isHex();
  }
  public void setHex(int row, boolean v) {
    if (view != null) view.setHex(row, v);
    else if (disk != null) disk.setHex(row, v);
    else lines.get(row).setHex(v);
  }
  public String label(int row) {
    if (view != null) return view.label(row);
    if (disk != null) return disk.label(row);
    return lines.get(row).getLabel();
  }
  public void setLabel(int row, String l) {
    if (view != null) view.setLabel(row, l);
    else if (disk != null) disk.setLabel(row, l);
    else lines.get(row).setLabel(l);
  }
  public String changeFlag(int row) {
    if (view != null) return null;
    if (disk != null) return disk.changeFlag(row);
    return lines.get(row).getChangeFlag();
  }
  public void setChangeFlag(int row, String f) {
    if (view != null) return;
    if (disk != null) { disk.setChangeFlag(row, f); return; }
    lines.get(row).setChangeFlag(f);
  }
  public boolean isPendingInsert(int row) {
    if (view != null) return false;
    if (disk != null) return disk.isPendingInsert(row);
    return lines.get(row).isPendingInsert();
  }
  public void setPendingInsert(int row, boolean v) {
    if (view != null) return;
    if (disk != null) { disk.setPendingInsert(row, v); return; }
    lines.get(row).setPendingInsert(v);
  }
  public boolean isPendingMulti(int row) {
    if (view != null) return false;
    if (disk != null) return disk.isPendingMulti(row);
    return lines.get(row).isPendingMulti();
  }
  public void setPendingMulti(int row, boolean v) {
    if (view != null) return;
    if (disk != null) { disk.setPendingMulti(row, v); return; }
    lines.get(row).setPendingMulti(v);
  }
  public boolean isChanged(int row) {
    if (view != null) return false;
    if (disk != null) return disk.isChanged(row);
    return lines.get(row).isChanged();
  }

  /** Riga di una {@code Line} del buffer, oppure -1 (identita', non testo). */
  public int indexOf(Line l) {
    if (view != null) return -1;
    if (disk != null) return disk.rowOf(l);
    return lines.indexOf(l);
  }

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
  public int[] pendingRows() {
    if (disk != null) return disk.pendingRows();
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

  /** Righe di un batch {@code I[n]}/TS ancora aperto (flag pendingMulti). */
  public int[] pendingMultiRows() {
    if (view != null) return new int[0];
    if (disk != null) return disk.pendingMultiRows();
    int n = 0;
    for (Line l : lines) if (l.isPendingInsert() && l.isPendingMulti()) n++;
    if (n == 0) return new int[0];
    int[] out = new int[n];
    int k = 0;
    for (int i = 0; i < lines.size() && k < n; i++) {
      if (lines.get(i).isPendingInsert() && lines.get(i).isPendingMulti()) out[k++] = i;
    }
    return out;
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
    if (row < 0 || row >= size()) return Math.max(1, row + 1);
    int[] pend = pendingRows();
    int n = row + 1;
    for (int p : pend) { if (p <= row) n--; else break; }
    return n;
  }

  private static final int OP_SET = 0, OP_INSERT = 1, OP_REMOVE = 2, OP_REPLACE = 3;

  /** One recorded change: its inverse and its forward form. */
  private static final class Op {
    final int kind;
    final int index;
    String before, after;   // OP_SET: old and new text of the row
    List<Line> lines;       // OP_INSERT / OP_REMOVE: the affected rows (cloned)
    Line oldLine, newLine;  // OP_REPLACE: the whole Line before and after

    Op(int kind, int index) { this.kind = kind; this.index = index; }

    long bytes() {
      long n = 48;
      if (before != null) n += 2L * before.length();
      if (after != null) n += 2L * after.length();
      if (lines != null) for (Line l : lines) n += 48 + 2L * l.getText().length();
      if (oldLine != null) n += 48 + 2L * oldLine.getText().length();
      if (newLine != null) n += 48 + 2L * newLine.getText().length();
      return n;
    }
  }

  /** The changes of one undo step (from one snapshot() to the next). */
  private static final class UndoFrame {
    final List<Op> ops = new ArrayList<>();
    long bytes;
    /** Id dello stato che il contenuto raggiunge applicando questo frame. */
    long state;
    boolean isEmpty() { return ops.isEmpty(); }
  }

  /** Records the pre-image when a row's text changes. Consecutive changes of
   *  the same row in the same step coalesce: typing a long line keeps one copy
   *  of the old text, not one per keystroke. */
  private void recordSet(int row, String before, String after) {
    if (frame == null) return;
    Op last = frame.ops.isEmpty() ? null : frame.ops.get(frame.ops.size() - 1);
    if (last != null && last.kind == OP_SET && last.index == row) {
      frame.bytes += 2L * (after.length() - last.after.length());
      last.after = after;
      capFrame();
      return;
    }
    Op o = new Op(OP_SET, row);
    o.before = before;
    o.after = after;
    frame.ops.add(o);
    frame.bytes += o.bytes();
    capFrame();
  }

  private void recordInsert(int at, Line added) {
    if (frame == null) return;
    Op o = new Op(OP_INSERT, at);
    o.lines = List.of(added.clone());
    frame.ops.add(o);
    frame.bytes += o.bytes();
    capFrame();
  }

  private void recordRemove(int at, Line removed) {
    if (frame == null) return;
    Op o = new Op(OP_REMOVE, at);
    o.lines = List.of(removed.clone());
    frame.ops.add(o);
    frame.bytes += o.bytes();
    capFrame();
  }

  /** Una sola operazione per un intero intervallo rimosso (bulk delete). */
  private void recordRemoveRows(int at, List<Line> removed) {
    if (frame == null || removed.isEmpty()) return;
    Op o = new Op(OP_REMOVE, at);
    o.lines = removed;
    frame.ops.add(o);
    frame.bytes += o.bytes();
    capFrame();
  }

  private void recordReplace(int at, Line before, Line after) {
    if (frame == null) return;
    Op o = new Op(OP_REPLACE, at);
    o.oldLine = before.clone();
    o.newLine = after.clone();
    frame.ops.add(o);
    frame.bytes += o.bytes();
    capFrame();
  }

  /**
   * Un solo step aperto non puo' superare il budget undo: le pre-immagini di
   * un CHANGE ALL su un file enorme, o di un SORT in memoria, non stanno in
   * heap. Senza l'inizio dello step la storia non e' piu' coerente, quindi si
   * scarta del tutto (come per una cancellazione troppo grande) e il buffer
   * resta modificato; il comando lo dichiara con {@link #undoDropped()}.
   */
  private void capFrame() {
    if (frame == null || frame.bytes <= undoBudget) return;
    discardUndoForLargeChange();
  }

  /** Closes the open step: it becomes an undo level only if it changed something. */
  private void closeFrame() {
    UndoFrame f = frame;
    frame = null;
    if (f == null || f.isEmpty()) return;
    f.state = ++stateSeq;
    undo.push(f);
    currentState = f.state;
    trimUndo();
  }

  private void trimUndo() {
    while (undo.size() > MAX_UNDO_FRAMES) dropOldest();
    long bytes = 0;
    for (UndoFrame f : undo) bytes += f.bytes;
    // Keep at least the most recent step even when it alone is over budget.
    while (bytes > undoBudget && undo.size() > 1) bytes -= dropOldest().bytes;
  }

  /** Scarta lo step piu' vecchio: il suo stato diventa il piu' vecchio
   *  raggiungibile, cosi' un undo completo non torna piu' all'originale. */
  private UndoFrame dropOldest() {
    UndoFrame f = undo.removeLast();
    floorState = f.state;
    return f;
  }

  private void applyFrame(UndoFrame f, boolean forward) {
    if (forward) {
      for (Op o : f.ops) applyForward(o);
    } else {
      for (int k = f.ops.size() - 1; k >= 0; k--) applyInverse(f.ops.get(k));
    }
  }

  private void applyForward(Op o) {
    switch (o.kind) {
      case OP_SET:
        if (disk != null) disk.setTextSilent(o.index, o.after);
        else lines.get(o.index).setTextSilent(o.after);
        break;
      case OP_INSERT:
        for (int i = 0; i < o.lines.size(); i++) insertSilent(o.index + i, o.lines.get(i).clone());
        break;
      case OP_REMOVE:
        for (int i = o.lines.size() - 1; i >= 0; i--) removeSilent(o.index + i);
        break;
      default: replaceSilent(o.index, o.newLine.clone()); break;
    }
  }

  private void applyInverse(Op o) {
    switch (o.kind) {
      case OP_SET:
        if (disk != null) disk.setTextSilent(o.index, o.before);
        else lines.get(o.index).setTextSilent(o.before);
        break;
      case OP_INSERT:
        for (int i = o.lines.size() - 1; i >= 0; i--) removeSilent(o.index + i);
        break;
      case OP_REMOVE:
        for (int i = 0; i < o.lines.size(); i++) insertSilent(o.index + i, o.lines.get(i).clone());
        break;
      default: replaceSilent(o.index, o.oldLine.clone()); break;
    }
  }

  private void insertSilent(int at, Line l) {
    if (disk != null) disk.insert(at, l); else lines.add(at, l);
  }

  private void removeSilent(int at) {
    if (disk != null) disk.remove(at); else lines.remove(at);
  }

  private void replaceSilent(int at, Line l) {
    if (disk != null) disk.replace(at, l); else lines.set(at, l);
  }

  public void snapshot() {
    if (view != null) return; // sola lettura: nessuno snapshot, nessuna modifica
    closeFrame();             // the previous step ends here
    redo.clear();             // a brand-new edit invalidates the redo branch
    undoDropped = false;      // il nuovo step parte con il budget pieno
    frame = new UndoFrame();
  }
  /** @return true when undone */
  public boolean undo() {
    if (view != null) return false;
    closeFrame(); // a typed-but-not-yet-closed step is undone too
    if (undo.isEmpty()) return false;
    UndoFrame f = undo.pop();
    applyFrame(f, false);
    redo.push(f);
    if (redo.size() > MAX_UNDO_FRAMES) redo.removeLast();
    currentState = undo.isEmpty() ? floorState : undo.peek().state;
    invalidatePending(); // le righe pendenti sono tornate con la lista
    refreshDirty();
    clamp();
    return true;
  }
  /** @return true when redone */
  public boolean redo() {
    if (view != null) return false;
    closeFrame();
    if (redo.isEmpty()) return false;
    UndoFrame f = redo.pop();
    applyFrame(f, true);
    undo.push(f);
    currentState = f.state;
    trimUndo();
    invalidatePending();
    refreshDirty();
    clamp();
    return true;
  }

  /** Drop undo/redo history (e.g. after opening another file in place). */
  public void clearUndo() {
    undo.clear();
    redo.clear();
    frame = null;
    stateSeq = 0;
    currentState = 0;
    cleanState = 0;
    // un buffer gia' modificato non ha piu' uno stato pulito raggiungibile
    stateLost = dirty;
    undoDropped = false;
    floorState = 0;
  }

  /**
   * Estimated bytes held by the undo/redo history (tests and diagnostics).
   * Both directions count: after an undo the step lives in the redo deck but
   * still holds its pre-images, and an EDIT-on-disk buffer's removed rows are
   * exactly there.
   */
  public long undoBytes() {
    long n = frame == null ? 0 : frame.bytes;
    for (UndoFrame f : undo) n += f.bytes;
    for (UndoFrame f : redo) n += f.bytes;
    return n;
  }

  /** Change the undo memory budget (tests; default {@link #DEFAULT_UNDO_BUDGET}). */
  public void setUndoBudget(long bytes) {
    undoBudget = Math.max(0, bytes);
    trimUndo();
  }

  public void touch() { if (view == null) markDirty(); }

  private long lastStroke = 0;
  /** Coalesce per-keystroke snapshots (one undo step per ~1s of typing). */
  public void snapshotOncePerStroke() {
    if (view != null) return;
    long now = System.currentTimeMillis();
    // Also open a step when none is open (first edit after an undo/redo):
    // otherwise that keystroke would stay outside the undo history.
    if (frame == null || now - lastStroke > 1000) { snapshot(); lastStroke = now; }
  }

  public Line getGridRowSafe(int r) {
    if (view != null) return null; // in VIEW non esiste una Line
    if (disk != null) return (r < 0 || r >= disk.size()) ? null : disk.line(r);
    return (r < 0 || r >= lines.size()) ? null : lines.get(r);
  }

  public void clamp() {
    int n = size();
    if (topLine > Math.max(0, n - 1)) topLine = Math.max(0, n - 1);
    if (cursorRow > n - 1) cursorRow = Math.max(0, n - 1);
  }

  /**
   * {@link #getLines()}: the live row list, with the structural changes
   * recorded in the open undo step. Reads are a plain delegation, so existing
   * code keeps working; {@code setText} on a row must go through
   * {@link Buffer#setText} (a {@code Line} returned by {@code get} does not
   * know its buffer).
   */
  private final class RowList extends AbstractList<Line> {
    @Override public Line get(int i) { return lines.get(i); }
    @Override public int size() { return lines.size(); }
    @Override public Line set(int i, Line l) {
      Line old = lines.set(i, l);
      modCount++;
      recordReplace(i, old, l);
      return old;
    }
    @Override public void add(int i, Line l) {
      lines.add(i, l);
      modCount++;
      recordInsert(i, l);
    }
    @Override public Line remove(int i) {
      Line old = lines.remove(i);
      modCount++;
      recordRemove(i, old);
      return old;
    }
  }

  /** {@link #getLines()} in EDIT su disco: legge dalla sessione, registra le modifiche. */
  private final class DiskRowList extends AbstractList<Line> {
    @Override public Line get(int i) { return disk.line(i); }
    @Override public int size() { return disk == null ? 0 : disk.size(); }
    @Override public Line set(int i, Line l) {
      Line old = disk.line(i);
      Line before = old == null ? null : old.clone();
      disk.replace(i, l);
      modCount++;
      if (before != null) recordReplace(i, before, l);
      return old;
    }
    @Override public void add(int i, Line l) {
      disk.insert(i, l);
      modCount++;
      recordInsert(i, l);
    }
    @Override public Line remove(int i) {
      Line old = disk.line(i);
      Line before = old == null ? null : old.clone();
      disk.remove(i);
      modCount++;
      if (before != null) recordRemove(i, before);
      return old;
    }
  }

}
