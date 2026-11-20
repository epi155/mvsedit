package mvsedit.io.disk;

import mvsedit.io.AtomicFile;
import mvsedit.io.FixedRecordAdapter;
import mvsedit.io.SaveListener;
import mvsedit.io.view.ViewSession;
import mvsedit.model.Line;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * EDIT di un file molto grande con il testo su disco.
 *
 * <p>Il file originale resta in sola lettura e non viene mai copiato: le righe
 * non modificate si leggono a accesso casuale con {@link ViewSession} (indice
 * sparso + cache limitata). Una <b>piece table</b> di blocchi tiene la mappa
 * riga logica &rarr; origine:
 *
 * <ul>
 *   <li>{@link SrcBlock}: un intervallo contiguo di righe del file originale;</li>
 *   <li>{@link TxtBlock}: righe riscritte (o inserite), con il testo in memoria
 *       o, superato il budget, nel {@link RowJournal} nella cartella di swap.</li>
 * </ul>
 *
 * <p>La memoria e' proporzionale alle righe <b>modificate</b>, non alla
 * dimensione del file. Ogni riga logica ha un id stabile: le righe del file
 * usano l'indice originale (id negativo), quelle nuove un contatore positivo.
 * I flag di sessione (exclusion, righelli, HEX, etichette, pending) sono
 * mappe keyed by id, quindi insert/delete non riscrivono milioni di bit.
 *
 * <p>Salvataggio: streaming riga per riga su un file temporaneo nella stessa
 * cartella e rename atomico (vedi {@link AtomicFile}); il file non viene mai
 * tenuto tutto in memoria.
 *
 * <p>Single-thread (l'EDIT vive sull'EDT). L'indice si costruisce in background
 * come per la VIEW: finche' non e' pronto {@link #isReady()} e' false e il
 * buffer ha 0 righe.
 */
public final class DiskEditSession implements AutoCloseable {
  /** Tetto per riga: oltre, il file resta in VIEW (una riga non si materializza). */
  public static final int MAX_EDIT_LINE_BYTES = ViewSession.MAX_TEXT_BYTES;

  private final Path path;
  private final Charset preferred;
  private long textBudget;
  private ViewSession reader;
  private final RowJournal journal;

  private final List<Block> blocks = new ArrayList<>();
  private boolean blocksReady;
  private int size;

  private long nextId = 1;
  /** Cambia a ogni modifica di testo o di struttura (invalida la cache di
   *  evidenziazione: righe nuove o riscritte non hanno piu' lo stato di prima). */
  private long generation = 1;
  private long memTextBytes;
  /** Celle modificate (per markSaved senza scandire il file). */
  private final Set<Cell> changedRows = new HashSet<>();
  /** LRU dei testi in memoria, per lo spill nel journal (access-order). */
  private final LinkedHashMap<Cell, Boolean> lru = new LinkedHashMap<>(64, 0.75f, true);

  // ---- stato di riga, per id stabile (< 0 = riga del file) ----
  private final BitSet excludedSrc = new BitSet();
  private final BitSet excludedNew = new BitSet();
  private final Set<Long> ruler = new HashSet<>();
  private final Set<Long> bnds = new HashSet<>();
  private final Set<Long> tabs = new HashSet<>();
  private final Set<Long> mask = new HashSet<>();
  private final Set<Long> hex = new HashSet<>();
  private final Set<Long> textEntry = new HashSet<>();
  private final Set<Long> pendingInsert = new HashSet<>();
  private final Set<Long> pendingMulti = new HashSet<>();
  private final Map<Long, String> labels = new HashMap<>();
  private final Map<Long, String> changeFlags = new HashMap<>();

  /** Inizio (riga logica) di ogni blocco; null = da ricalcolare. */
  private int[] starts;

  /** Cache delle righe pending (si invalida su flag e modifiche strutturali). */
  private int[] pendingCache;
  private int[] pendingMultiCache;
  private boolean pendingDirty = true;

  private DiskEditSession(Path path, Charset preferred, ViewSession reader, RowJournal journal,
                          long textBudget) {
    this.path = path;
    this.preferred = preferred;
    this.reader = reader;
    this.journal = journal;
    this.textBudget = Math.max(0, textBudget);
  }

  /**
   * Apre in EDIT su disco, con l'indice in background (come la VIEW).
   *
   * @param swapDir    cartella del journal (creata se manca)
   * @param journalCap byte massimi scritti nel journal (oltre, testo in memoria)
   */
  public static DiskEditSession open(Path file, Charset preferred, Path swapDir, long journalCap)
      throws IOException {
    return start(file, preferred, 0, swapDir, journalCap, false);
  }

  /** Variante sincrona (test e aperti non interattivi). */
  public static DiskEditSession openSync(Path file, Charset preferred, Path swapDir, long journalCap)
      throws IOException {
    return start(file, preferred, 0, swapDir, journalCap, true);
  }

  /**
   * Apre in EDIT su disco un file a <b>record fissi</b> ({@code --lrecl}): la
   * lettura usa {@link ViewSession#startFixed}, che non ha indice (ogni record e'
   * a {@code row * lrecl}); il testo delle righe originali e' quello logico,
   * senza padding {@code 0x00} finale.
   */
  public static DiskEditSession openFixed(Path file, Charset preferred, int lrecl,
                                          Path swapDir, long journalCap) throws IOException {
    return start(file, preferred, lrecl, swapDir, journalCap, true);
  }

  private static DiskEditSession start(Path file, Charset preferred, int lrecl, Path swapDir,
                                       long journalCap, boolean sync) throws IOException {
    ViewSession reader;
    if (lrecl > 0) {
      reader = ViewSession.startFixed(file, preferred, lrecl); // gia' pronta, nessun indice
    } else {
      reader = sync
          ? ViewSession.startSync(file, preferred)
          : ViewSession.start(file, preferred);
    }
    cleanStaleJournals(swapDir);
    Path legacy = SwapLocation.homeDir();
    try {
      if (swapDir != null && !legacy.toAbsolutePath().normalize()
          .equals(swapDir.toAbsolutePath().normalize())) {
        cleanStaleJournals(legacy);
      }
    } catch (RuntimeException ignored) { /* best effort */ }
    RowJournal journal;
    try {
      journal = RowJournal.create(swapDir, journalCap);
    } catch (IOException e) {
      reader.close();
      throw e;
    }
    long heap = Runtime.getRuntime().maxMemory();
    long budget = Math.min(64L * 1024 * 1024, Math.max(4L * 1024 * 1024, heap / 16));
    return new DiskEditSession(file, preferred, reader, journal, budget);
  }

  /**
   * Cancella i journal rimasti da processi morti (un crash non esegue
   * {@link #close()}): un file {@code edit-<pid>-<hex>.jrnl} il cui pid non
   * esiste piu' non puo' essere usato da nessuno. Best effort: ogni errore
   * viene ignorato e non impedisce l'apertura.
   */
  private static void cleanStaleJournals(Path dir) {
    if (dir == null) return;
    try (java.nio.file.DirectoryStream<Path> ds =
             java.nio.file.Files.newDirectoryStream(dir, "edit-*.jrnl")) {
      long me = ProcessHandle.current().pid();
      for (Path p : ds) {
        String n = p.getFileName().toString();
        int dash = n.indexOf('-');
        int dash2 = dash < 0 ? -1 : n.indexOf('-', dash + 1);
        if (dash2 < 0) continue;
        try {
          long pid = Long.parseLong(n.substring(dash + 1, dash2));
          if (pid != me && !ProcessHandle.of(pid).isPresent()) {
            java.nio.file.Files.deleteIfExists(p);
          }
        } catch (NumberFormatException ignored) { /* nome non nostro */ }
      }
    } catch (IOException | RuntimeException ignored) { /* best effort */ }
  }

  // ---- apertura / indice ----

  public Path path() { return path; }
  public Charset charset() { return reader == null ? preferred : reader.charset(); }
  /** True per una sessione a record fissi ({@code --lrecl}). */
  public boolean isFixed() { return reader != null && reader.isFixed(); }
  public boolean isReady() { return reader != null && reader.isReady(); }
  public boolean isIndexing() { return reader != null && reader.isIndexing(); }
  public boolean isFailed() { return reader != null && reader.isFailed(); }
  public Throwable error() { return reader == null ? null : reader.error(); }
  public int percent() { return reader == null ? 100 : reader.percent(); }
  public void addListener(ViewSession.Listener l) {
    if (reader != null) reader.addListener(l);
    else l.ready();
  }

  /** Larghezza record del file (per il LRECL del buffer). */
  public int lrecl() { return reader == null ? 1 : Math.max(1, reader.lrecl()); }

  /** True quando una riga del file supera {@link #MAX_EDIT_LINE_BYTES}. */
  public boolean tooWide() { return reader != null && reader.maxLineBytes() > MAX_EDIT_LINE_BYTES; }

  private void ensureBlocks() {
    if (blocksReady || reader == null || !reader.isReady()) return;
    int n = reader.size();
    if (n > 0) blocks.add(new SrcBlock(0, n));
    if (n == 0) { // un file vuoto in EDIT ha una riga vuota, come in memoria
      TxtBlock t = new TxtBlock();
      t.cells.add(newCell("", false));
      t.count = 1;
      blocks.add(t);
    }
    recalc();
    blocksReady = true;
  }

  public int size() {
    ensureBlocks();
    return size;
  }

  public String text(int row) {
    int[] at = locate(row);
    if (at == null) return "";
    Block b = blocks.get(at[0]);
    if (b instanceof SrcBlock) return srcText(((SrcBlock) b).srcRow + at[1]);
    return cellText(((TxtBlock) b).cells.get(at[1]));
  }

  /** La riga come {@link Line} (materializzata, collegata alla sessione). */
  public Line line(int row) {
    int[] at = locate(row);
    if (at == null) return null;
    Block b = blocks.get(at[0]);
    if (b instanceof SrcBlock) {
      int srcRow = ((SrcBlock) b).srcRow + at[1];
      return new DiskLine(this, enc(srcRow), null, srcRow);
    }
    Cell c = ((TxtBlock) b).cells.get(at[1]);
    return new DiskLine(this, c.id, c, -1);
  }

  /** id stabile della riga ({@code < 0} = indice nel file originale). */
  public long idAt(int row) {
    int[] at = locate(row);
    if (at == null) return Long.MIN_VALUE;
    Block b = blocks.get(at[0]);
    if (b instanceof SrcBlock) return enc(((SrcBlock) b).srcRow + at[1]);
    return ((TxtBlock) b).cells.get(at[1]).id;
  }

  /** Riga dell'id, oppure -1. */
  public int rowOfId(long id) {
    ensureBlocks();
    if (id == Long.MIN_VALUE) return -1;
    int from = 0;
    for (Block b : blocks) {
      if (b instanceof SrcBlock) {
        SrcBlock s = (SrcBlock) b;
        if (isSrc(id)) {
          int r = srcOf(id);
          if (r >= s.srcRow && r < s.srcRow + s.count) return from + (r - s.srcRow);
        }
      } else {
        List<Cell> cells = ((TxtBlock) b).cells;
        for (int i = 0; i < cells.size(); i++) {
          if (cells.get(i).id == id) return from + i;
        }
      }
      from += b.count;
    }
    return -1;
  }

  /** Riga di una {@link Line} di questa sessione, oppure -1. */
  public int rowOf(Line l) {
    if (!(l instanceof DiskLine) || ((DiskLine) l).session() != this) return -1;
    return rowOfId(((DiskLine) l).id());
  }

  // ---- testo ----

  private String srcText(int srcRow) {
    if (reader == null || srcRow < 0 || srcRow >= reader.size()) return "";
    // fixed: testo logico (byte veri, senza padding sintetico ne' 0x00 finali)
    return reader.isFixed() ? reader.logicalText(srcRow) : reader.text(srcRow);
  }

  /**
   * Byte grezzi del record originale (solo fixed): il padding di spazio
   * dell'ultimo record corto e' quello di visualizzazione della VIEW. Per le
   * righe modificate restituisce null (i nibble si ricavano dal testo).
   */
  public byte[] rowBytes(int row) {
    if (reader == null || !reader.isFixed()) return null;
    int[] at = locate(row);
    if (at == null) return null;
    Block b = blocks.get(at[0]);
    if (!(b instanceof SrcBlock)) return null;
    return reader.rowBytes(((SrcBlock) b).srcRow + at[1]);
  }

  private String cellText(Cell c) {
    if (c.text != null) { lru.get(c); return c.text; }
    String s = journal.read(c.journalOff, c.journalLen);
    if (s == null) throw new IllegalStateException("edit journal read failed");
    return s;
  }

  /** Cambia il testo di una riga; {@code changed} marca la riga come modificata. */
  public void setText(int row, String text, boolean changed) {
    int bi = isolate(row);
    if (bi < 0) return;
    Block b = blocks.get(bi);
    if (b instanceof TxtBlock) {
      setCellText(((TxtBlock) b).cells.get(0), text == null ? "" : text, changed);
      return;
    }
    // riga del file: diventa una cella con lo STESSO id (i flag la seguono)
    SrcBlock s = (SrcBlock) b;
    TxtBlock t = new TxtBlock();
    Cell c = newCell(text == null ? "" : text, changed);
    c.id = enc(s.srcRow);
    t.cells.add(c);
    t.count = 1;
    blocks.set(bi, t);
    generation++;
    starts = null;
    mergeAt(bi - 1);
    mergeAt(bi);
  }

  public void setTextSilent(int row, String text) { setText(row, text, false); }

  /** Testo della cella (la usa {@link DiskLine}). */
  String cellTextOf(Cell c) { return cellText(c); }

  String srcTextOf(int srcRow) { return srcText(srcRow); }

  private void setCellText(Cell c, String t, boolean changed) {
    generation++;
    if (c.text != null) memTextBytes -= memOf(c);
    c.text = t;
    c.journalOff = -1;
    c.journalLen = 0;
    if (changed) c.changed = true;
    memTextBytes += memOf(c);
    lru.put(c, Boolean.TRUE);
    if (changed) changedRows.add(c);
    spillIfNeeded();
  }

  private long memOf(Cell c) { return c.text == null ? 0 : 48L + 2L * c.text.length(); }

  private void spillIfNeeded() {
    if (memTextBytes <= textBudget || !journal.available()) return;
    Iterator<Map.Entry<Cell, Boolean>> it = lru.entrySet().iterator();
    while (memTextBytes > textBudget && it.hasNext()) {
      Cell c = it.next().getKey();
      if (c.text == null) { it.remove(); continue; }
      long off = journal.write(c.id, c.text);
      if (off < 0) return; // journal pieno o errore: il testo resta in memoria
      it.remove();
      memTextBytes -= memOf(c);
      c.journalLen = journal.lastPayloadLen();
      c.journalOff = off;
      c.text = null;
    }
  }

  /** Versione del testo: cambia a ogni modifica (cache dell'highlighter). */
  public long textGeneration() { return generation; }

  /** Byte di testo delle righe modificate ancora in memoria (test/diagnostica). */
  public long memoryBytes() { return memTextBytes; }

  /** Budget del testo in memoria prima dello spill nel journal (test). */
  public void setTextBudget(long bytes) {
    textBudget = Math.max(0, bytes);
    spillIfNeeded();
  }

  /** Byte scritti nel journal (test/diagnostica). */
  public long journalBytes() { return journal.written(); }

  // ---- struttura (silent: l'undo lo registra Buffer) ----

  public void insert(int at, Line l) {
    ensureBlocks();
    if (at < 0) at = 0;
    if (at > size) at = size;
    int idx = boundary(at);
    TxtBlock t = new TxtBlock();
    t.cells.add(cellOf(l));
    t.count = 1;
    blocks.add(idx, t);
    size++;
    generation++;
    starts = null;
    pendingDirty = true;
    mergeAt(idx - 1);
    mergeAt(idx);
  }

  public void remove(int at) {
    int bi = isolate(at);
    if (bi < 0) return;
    forget(blocks.remove(bi));
    size--;
    generation++;
    starts = null;
    pendingDirty = true;
    mergeAt(bi - 1);
    mergeAt(bi);
  }

  public void replace(int at, Line l) {
    int bi = isolate(at);
    if (bi < 0) return;
    forget(blocks.get(bi));
    TxtBlock t = new TxtBlock();
    t.cells.add(cellOf(l));
    t.count = 1;
    blocks.set(bi, t);
    generation++;
    starts = null;
    mergeAt(bi - 1);
  }

  /** Rimuove la riga e la restituisce clonata (undo di {@code Buffer}). */
  public Line removeAndClone(int at) {
    Line l = line(at);
    if (l == null) return null;
    Line copy = l.clone();
    remove(at);
    return copy;
  }

  private void forget(Block b) {
    if (!(b instanceof TxtBlock)) return; // le righe del file non hanno celle
    for (Cell c : ((TxtBlock) b).cells) {
      cleared(c.id);
      changedRows.remove(c);
      lru.remove(c);
      if (c.text != null) memTextBytes -= memOf(c);
    }
  }

  private void cleared(long id) {
    if (isSrc(id)) {
      int r = srcOf(id);
      excludedSrc.clear(r);
    } else {
      excludedNew.clear((int) id);
    }
    ruler.remove(id); bnds.remove(id); tabs.remove(id); mask.remove(id); hex.remove(id);
    textEntry.remove(id); pendingInsert.remove(id); pendingMulti.remove(id);
    labels.remove(id); changeFlags.remove(id);
  }

  private Cell newCell(String text, boolean changed) {
    Cell c = new Cell();
    c.id = nextId++;
    c.text = text == null ? "" : text;
    c.changed = changed;
    memTextBytes += memOf(c);
    lru.put(c, Boolean.TRUE);
    if (changed) changedRows.add(c);
    return c;
  }

  private Cell cellOf(Line l) {
    Cell c = newCell(l.getText(), l.isChanged());
    if (l.isExcluded()) excludedId(c.id, true);
    if (l.isRulerAbove()) ruler.add(c.id);
    if (l.isBndsAbove()) bnds.add(c.id);
    if (l.isTabsAbove()) tabs.add(c.id);
    if (l.isMaskAbove()) mask.add(c.id);
    if (l.isHex()) hex.add(c.id);
    if (l.getLabel() != null) labels.put(c.id, l.getLabel());
    if (l.getChangeFlag() != null) changeFlags.put(c.id, l.getChangeFlag());
    if (l.isTextEntry()) textEntry.add(c.id);
    if (l.isPendingInsert()) { pendingInsert.add(c.id); Line.bumpPendingEpoch(); }
    if (l.isPendingMulti()) { pendingMulti.add(c.id); Line.bumpPendingEpoch(); }
    if (l.isPendingInsert() || l.isPendingMulti()) pendingDirty = true;
    return c;
  }

  private void recalc() {
    int n = 0;
    for (Block b : blocks) n += b.count;
    size = n;
    starts = null;
    pendingDirty = true;
  }

  /**
   * Porta la riga in un blocco da sola e restituisce l'indice del blocco, oppure
   * -1 quando la riga non esiste.
   */
  private int isolate(int row) {
    int[] at = locate(row);
    if (at == null) return -1;
    if (at[1] > 0) {
      split(at[0], at[1]);
      at[0]++;
    }
    split(at[0], 1);
    return at[0];
  }

  /** Indice del blocco che inizia alla riga {@code row} (0..size). */
  private int boundary(int row) {
    ensureBlocks();
    if (blocks.isEmpty()) return 0;
    int[] st = starts();
    int lo = 0, hi = blocks.size() - 1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      int begin = st[mid];
      int end = begin + blocks.get(mid).count;
      if (row < begin) hi = mid - 1;
      else if (row > end) lo = mid + 1;
      else if (row == end) {
        if (mid + 1 < blocks.size()) return mid + 1;
        return blocks.size();
      } else {
        int off = row - begin;
        if (off == 0) return mid;
        split(mid, off);
        return mid + 1;
      }
    }
    return blocks.size();
  }

  private int[] locate(int row) {
    ensureBlocks();
    if (row < 0 || row >= size) return null;
    int[] st = starts();
    int lo = 0, hi = blocks.size() - 1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      int begin = st[mid];
      int end = begin + blocks.get(mid).count;
      if (row < begin) hi = mid - 1;
      else if (row >= end) lo = mid + 1;
      else return new int[] {mid, row - begin};
    }
    return null;
  }

  private int[] starts() {
    int[] s = starts;
    if (s != null) return s;
    s = new int[blocks.size()];
    int n = 0;
    for (int i = 0; i < blocks.size(); i++) { s[i] = n; n += blocks.get(i).count; }
    starts = s;
    return s;
  }

  /** Divide il blocco {@code bi} dopo {@code off} righe (no-op sui confini). */
  private void split(int bi, int off) {
    Block b = blocks.get(bi);
    if (off <= 0 || off >= b.count) return;
    Block right;
    if (b instanceof SrcBlock) {
      SrcBlock s = (SrcBlock) b;
      right = new SrcBlock(s.srcRow + off, s.count - off);
      s.count = off;
    } else {
      TxtBlock t = (TxtBlock) b;
      TxtBlock r = new TxtBlock();
      r.cells.addAll(t.cells.subList(off, t.cells.size()));
      t.cells.subList(off, t.cells.size()).clear();
      t.count = off;
      r.count = r.cells.size();
      right = r;
    }
    blocks.add(bi + 1, right);
    starts = null;
  }

  /** Unisce i due blocchi adiacenti {@code idx} e {@code idx+1} se sono testo. */
  private void mergeAt(int idx) {
    if (idx < 0 || idx + 1 >= blocks.size()) return;
    Block a = blocks.get(idx), b = blocks.get(idx + 1);
    if (!(a instanceof TxtBlock) || !(b instanceof TxtBlock)) return;
    TxtBlock ta = (TxtBlock) a, tb = (TxtBlock) b;
    ta.cells.addAll(tb.cells);
    ta.count = ta.cells.size();
    blocks.remove(idx + 1);
    starts = null;
  }

  // ---- flag di sessione ----

  private boolean excludedId(long id) {
    if (id == Long.MIN_VALUE) return false;
    return isSrc(id) ? excludedSrc.get(srcOf(id)) : excludedNew.get((int) id);
  }

  private void excludedId(long id, boolean v) {
    if (id == Long.MIN_VALUE) return;
    if (isSrc(id)) excludedSrc.set(srcOf(id), v);
    else excludedNew.set((int) id, v);
  }

  public boolean isExcluded(int row) { return excludedId(idAt(row)); }
  public void setExcluded(int row, boolean v) { excludedId(idAt(row), v); }

  public int excludedRunEnd(int row) {
    if (row < 0 || row >= size() || !isExcluded(row)) return row;
    int k = row;
    while (k + 1 < size() && isExcluded(k + 1)) k++;
    return k;
  }

  public int excludedRunStart(int row) {
    if (row < 0 || row >= size() || !isExcluded(row)) return row;
    int k = row;
    while (k > 0 && isExcluded(k - 1)) k--;
    return k;
  }

  public boolean isRulerAbove(int row) { return ruler.contains(idAt(row)); }
  public void setRulerAbove(int row, boolean v) { put(ruler, row, v); }
  public boolean isBndsAbove(int row) { return bnds.contains(idAt(row)); }
  public void setBndsAbove(int row, boolean v) { put(bnds, row, v); }
  public boolean isTabsAbove(int row) { return tabs.contains(idAt(row)); }
  public void setTabsAbove(int row, boolean v) { put(tabs, row, v); }
  public boolean isMaskAbove(int row) { return mask.contains(idAt(row)); }
  public void setMaskAbove(int row, boolean v) { put(mask, row, v); }
  public boolean isHex(int row) { return hex.contains(idAt(row)); }
  public void setHex(int row, boolean v) { put(hex, row, v); }

  private void put(Set<Long> s, int row, boolean v) {
    long id = idAt(row);
    if (id == Long.MIN_VALUE) return;
    if (v) s.add(id); else s.remove(id);
  }

  public String label(int row) { return labels.get(idAt(row)); }
  public void setLabel(int row, String l) {
    long id = idAt(row);
    if (id == Long.MIN_VALUE) return;
    if (l == null || l.isEmpty()) labels.remove(id);
    else labels.put(id, l.toUpperCase());
  }

  public String changeFlag(int row) { return changeFlags.get(idAt(row)); }
  public void setChangeFlag(int row, String f) {
    long id = idAt(row);
    if (id == Long.MIN_VALUE) return;
    if (f == null) changeFlags.remove(id); else changeFlags.put(id, f);
  }

  // ---- righe pending (I/In, TE) ----

  public boolean isPendingInsert(int row) { return pendingInsert.contains(idAt(row)); }
  public void setPendingInsert(int row, boolean v) {
    long id = idAt(row);
    if (id == Long.MIN_VALUE) return;
    if (v) pendingInsert.add(id); else pendingInsert.remove(id);
    pendingDirty = true;
    Line.bumpPendingEpoch();
  }

  public boolean isPendingMulti(int row) { return pendingMulti.contains(idAt(row)); }
  public void setPendingMulti(int row, boolean v) {
    long id = idAt(row);
    if (id == Long.MIN_VALUE) return;
    if (v) pendingMulti.add(id); else pendingMulti.remove(id);
    pendingDirty = true;
    Line.bumpPendingEpoch();
  }

  /** Righe con pending-insert, in ordine crescente. */
  public int[] pendingRows() {
    ensureBlocks();
    if (pendingCache == null || pendingDirty) {
      pendingCache = rowsOf(pendingInsert);
      pendingMultiCache = rowsOf(pendingMulti);
      pendingDirty = false;
    }
    return pendingCache;
  }

  /** Righe di una pending multi (I[n]/TS), in ordine crescente. */
  public int[] pendingMultiRows() {
    pendingRows();
    return pendingMultiCache;
  }

  private int[] rowsOf(Set<Long> ids) {
    if (ids.isEmpty()) return new int[0];
    int[] out = new int[ids.size()];
    int k = 0;
    for (long id : ids) {
      int r = rowOfId(id);
      if (r >= 0) out[k++] = r;
    }
    if (k == 0) return new int[0];
    if (k < out.length) {
      int[] cut = new int[k];
      System.arraycopy(out, 0, cut, 0, k);
      out = cut;
    }
    java.util.Arrays.sort(out);
    return out;
  }

  // ---- salvataggio ----

  /** Righe in ordine, una alla volta: mai l'intero file in memoria. */
  public Iterable<String> rowsText() { return rowsText(SaveListener.NONE); }

  /** Come {@link #rowsText()} ma riporta ({@code done}, {@code total}) a ogni riga. */
  public Iterable<String> rowsText(final SaveListener listener) {
    final SaveListener l = listener == null ? SaveListener.NONE : listener;
    return () -> new Iterator<String>() {
      private int row = 0;
      private final int n = size();
      @Override public boolean hasNext() { return row < n; }
      @Override public String next() {
        if (!hasNext()) throw new NoSuchElementException();
        String s = text(row++);
        l.progress(row, n);
        return s;
      }
    };
  }

  /** Marca salvate tutte le righe modificate (dopo un salvataggio riuscito). */
  public void markAllSaved() {
    for (Cell c : changedRows) c.changed = false;
    changedRows.clear();
  }

  /** True quando almeno una riga e' stata modificata dall'ultimo salvataggio. */
  public boolean hasChangedRows() { return !changedRows.isEmpty(); }

  public boolean isChanged(int row) {
    Line l = line(row);
    return l != null && l.isChanged();
  }

  /**
   * Salva sul percorso (streaming, atomico). Se il rename non riesce perche' il
   * file e' aperto (Windows), si riscrive il temporaneo e si sposta a lettore
   * chiuso, poi si ricostruisce la baseline sui nuovi indici di riga.
   */
  public void save(Path target, Charset cs) throws IOException {
    save(target, cs, SaveListener.NONE);
  }

  /** Salvataggio con avanzamento (barra di stato), vedi {@link SaveListener}. */
  public void save(Path target, Charset cs, SaveListener listener) throws IOException {
    try {
      AtomicFile.writeText(target, cs, rowsText(listener));
      markAllSaved();
      return;
    } catch (IOException first) {
      saveClosed(target, cs, listener); // l'eccezione vera, se anche questo fallisce, e' first
      markAllSaved();
    }
  }

  private void saveClosed(Path target, Charset cs, SaveListener listener) throws IOException {
    Path abs = target.toAbsolutePath();
    Path tmp = abs.resolveSibling(abs.getFileName() + ".mvsedit-tmp");
    try {
      try (Writer w = new BufferedWriter(
          new OutputStreamWriter(Files.newOutputStream(tmp), cs), 1 << 16)) {
        for (String s : rowsText(listener)) { w.write(s); w.write('\n'); }
      }
      closeReader();
      try {
        Files.move(tmp, abs, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, abs, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException | RuntimeException e) {
      try { Files.deleteIfExists(tmp); } catch (IOException ignored) { /* best effort */ }
      throw e;
    }
    rebaseOn(abs, cs);
  }

  private void closeReader() {
    ViewSession r = reader;
    reader = null;
    if (r != null) r.close();
  }

  /** Ricostruisce la baseline sul file appena scritto (righe: stessi indici). */
  private void rebaseOn(Path target, Charset cs) throws IOException {
    reader = ViewSession.startSync(target, cs == null ? preferred : cs);
    blocks.clear();
    blocksReady = false;
    changedRows.clear();
    lru.clear();
    memTextBytes = 0;
    nextId = 1;
    ensureBlocks();
  }

  /**
   * Salva un buffer a <b>record fissi</b> (streaming, atomico): i record
   * originali non modificati vengono copiati byte per byte, quelli modificati
   * o inseriti sono codificati con il charset di lettura e completati a LRECL
   * con {@code 0x00} (mai un troncamento silenzioso).
   */
  public void saveFixed(Path target, SaveListener listener) throws IOException {
    SaveListener l = listener == null ? SaveListener.NONE : listener;
    try {
      AtomicFile.writeRecords(target, lrecl(), size(), fixedRecords(l));
    } catch (RecordFailure e) {
      throw e.io; // carattere non codificabile o riga troppo lunga
    } catch (IOException first) {
      // rename fallito (file ancora aperto, Windows): si riscrive e si ritenta
      saveFixedClosed(target, l);
    }
    markAllSaved();
  }

  private void saveFixedClosed(Path target, SaveListener listener) throws IOException {
    Path abs = target.toAbsolutePath();
    Path tmp = abs.resolveSibling(abs.getFileName() + ".mvsedit-tmp");
    int lrecl = lrecl();
    Charset cs = charset();
    long records = size();
    try {
      try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16)) {
        for (byte[] rec : fixedRecords(listener)) out.write(rec);
      }
      long expected = (long) lrecl * records;
      long onTmp = Files.size(tmp);
      if (onTmp != expected)
        throw new IOException("short write: " + onTmp + " of " + expected + " bytes");
      closeReader();
      try {
        Files.move(tmp, abs, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, abs, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (RecordFailure e) {
      try { Files.deleteIfExists(tmp); } catch (IOException ignored) { /* best effort */ }
      throw e.io;
    } catch (IOException | RuntimeException e) {
      try { Files.deleteIfExists(tmp); } catch (IOException ignored) { /* best effort */ }
      throw e;
    }
    rebaseOnFixed(abs, cs, lrecl);
  }

  /** Ricostruisce la baseline fixed sul file appena scritto. */
  private void rebaseOnFixed(Path target, Charset cs, int lrecl) throws IOException {
    reader = ViewSession.startFixed(target, cs == null ? preferred : cs, lrecl);
    blocks.clear();
    blocksReady = false;
    changedRows.clear();
    lru.clear();
    memTextBytes = 0;
    nextId = 1;
    ensureBlocks();
  }

  /** I record del salvataggio fixed, generati uno alla volta (memoria O(1)). */
  private Iterable<byte[]> fixedRecords(SaveListener listener) {
    final long total = size();
    final FixedRecordAdapter adapter = new FixedRecordAdapter(charset(), lrecl());
    return () -> new Iterator<byte[]>() {
      long i;
      @Override public boolean hasNext() { return i < total; }
      @Override public byte[] next() {
        if (i >= total) throw new NoSuchElementException();
        byte[] rec;
        try {
          rec = fixedRecord((int) i, adapter);
        } catch (IOException e) {
          throw new RecordFailure(e);
        }
        i++;
        listener.progress(i, total);
        return rec;
      }
    };
  }

  /**
   * Un record fixed: copia intatta se la riga e' ancora quella del file
   * originale (l'ultimo record corto viene completato a {@code 0x00}), altrimenti
   * codifica del testo logico. Non usa mai {@code rowRaw} per le righe
   * modificate: li' il padding e' sempre {@code 0x00}.
   */
  private byte[] fixedRecord(int row, FixedRecordAdapter adapter) throws IOException {
    int[] at = locate(row);
    if (at == null) throw new IOException("missing row " + row);
    Block b = blocks.get(at[0]);
    int lrecl = lrecl();
    if (b instanceof SrcBlock) {
      int srcRow = ((SrcBlock) b).srcRow + at[1];
      byte[] raw = reader == null ? null : reader.rowRaw(srcRow);
      if (raw != null && raw.length == lrecl) return raw;
      byte[] out = new byte[lrecl];
      if (raw != null) System.arraycopy(raw, 0, out, 0, Math.min(raw.length, lrecl));
      return out;
    }
    return adapter.record(cellText(((TxtBlock) b).cells.get(at[1])));
  }

  /** IOException sollevata dentro l'iteratore dei record (che non puo' lanciarla). */
  private static final class RecordFailure extends RuntimeException {
    final IOException io;
    RecordFailure(IOException io) { super(io); this.io = io; }
  }

  @Override public void close() {
    closeReader();
    journal.close();
  }

  // ---- riga materializzata ----

  /** {@link Line} collegata alla sessione: legge e scrive nello store su disco. */
  static final class DiskLine extends Line {
    private final DiskEditSession session;
    private final long id;
    private final Cell cell; // null per una riga del file originale
    private final int srcRow;

    DiskLine(DiskEditSession session, long id, Cell cell, int srcRow) {
      super("");
      this.session = session;
      this.id = id;
      this.cell = cell;
      this.srcRow = srcRow;
    }

    DiskEditSession session() { return session; }
    long id() { return id; }

    @Override public String getText() {
      if (cell != null) return session.cellTextOf(cell);
      // riga del file: se nel frattempo e' stata riscritta, il testo ora vive
      // in una cella con lo stesso id; altrimenti si legge dall'originale
      int r = session.rowOfId(id);
      if (r >= 0) return session.text(r);
      return session.srcTextOf(srcRow);
    }
    @Override public void setText(String t) { session.writeId(id, t, true); }
    @Override public void setTextSilent(String t) { session.writeId(id, t, false); }

    @Override public boolean isExcluded() { return session.excludedId(id); }
    @Override public void setExcluded(boolean e) { session.excludedId(id, e); }
    @Override public boolean isRulerAbove() { return session.ruler.contains(id); }
    @Override public void setRulerAbove(boolean v) { session.flag(session.ruler, id, v); }
    @Override public boolean isBndsAbove() { return session.bnds.contains(id); }
    @Override public void setBndsAbove(boolean v) { session.flag(session.bnds, id, v); }
    @Override public boolean isTabsAbove() { return session.tabs.contains(id); }
    @Override public void setTabsAbove(boolean v) { session.flag(session.tabs, id, v); }
    @Override public boolean isMaskAbove() { return session.mask.contains(id); }
    @Override public void setMaskAbove(boolean v) { session.flag(session.mask, id, v); }
    @Override public boolean isHex() { return session.hex.contains(id); }
    @Override public void setHex(boolean v) { session.flag(session.hex, id, v); }
    @Override public boolean isTextEntry() { return session.textEntry.contains(id); }
    @Override public void setTextEntry(boolean v) { session.flag(session.textEntry, id, v); }
    @Override public String getLabel() { return session.labels.get(id); }
    @Override public void setLabel(String l) {
      if (l == null || l.isEmpty()) session.labels.remove(id);
      else session.labels.put(id, l.toUpperCase());
    }
    @Override public String getChangeFlag() { return session.changeFlags.get(id); }
    @Override public void setChangeFlag(String f) {
      if (f == null) session.changeFlags.remove(id); else session.changeFlags.put(id, f);
    }
    @Override public boolean isChanged() { return cell != null && cell.changed; }
    @Override public void markSaved() {
      if (cell != null) { cell.changed = false; session.changedRows.remove(cell); }
    }
    @Override public boolean isPendingInsert() { return session.pendingInsert.contains(id); }
    @Override public void setPendingInsert(boolean p) {
      session.flag(session.pendingInsert, id, p);
      super.setPendingInsert(p); // epoch per i numeri di riga
    }
    @Override public boolean isPendingMulti() { return session.pendingMulti.contains(id); }
    @Override public void setPendingMulti(boolean p) {
      session.flag(session.pendingMulti, id, p);
      super.setPendingMulti(p);
    }

    @Override public Line clone() {
      Line c = new Line(getText());
      if (isExcluded()) c.setExcluded(true);
      if (isRulerAbove()) c.setRulerAbove(true);
      if (isBndsAbove()) c.setBndsAbove(true);
      if (isTabsAbove()) c.setTabsAbove(true);
      if (isMaskAbove()) c.setMaskAbove(true);
      if (isHex()) c.setHex(true);
      if (getLabel() != null) c.setLabel(getLabel());
      if (getChangeFlag() != null) c.setChangeFlag(getChangeFlag());
      if (isTextEntry()) c.setTextEntry(true);
      if (isPendingInsert()) c.setPendingInsert(true);
      if (isPendingMulti()) c.setPendingMulti(true);
      if (isChanged()) c.setText(c.getText()); // changed = true
      return c;
    }

    @Override public boolean equals(Object o) {
      return o instanceof DiskLine && ((DiskLine) o).session == session && ((DiskLine) o).id == id;
    }
    @Override public int hashCode() {
      return Long.hashCode(id) * 31 + System.identityHashCode(session);
    }
  }

  // ---- helper per DiskLine ----

  void writeId(long id, String t, boolean changed) {
    int row = rowOfId(id);
    if (row >= 0) setText(row, t, changed);
  }

  void flag(Set<Long> s, long id, boolean v) {
    if (v) s.add(id); else s.remove(id);
  }

  // ---- modello ----

  private abstract static class Block {
    int count;
  }

  private static final class SrcBlock extends Block {
    final int srcRow;
    SrcBlock(int srcRow, int count) { this.srcRow = srcRow; this.count = count; }
  }

  private static final class TxtBlock extends Block {
    final ArrayList<Cell> cells = new ArrayList<>();
  }

  private static final class Cell {
    String text;
    long journalOff = -1;
    int journalLen;
    long id;
    boolean changed;
  }

  private static long enc(int srcRow) { return -(long) srcRow - 1; }
  private static boolean isSrc(long id) { return id < 0; }
  private static int srcOf(long id) { return (int) (-id - 1); }
}
