package mvsedit.io.disk;

import mvsedit.io.AtomicFile;
import mvsedit.io.FileAttributes;
import mvsedit.io.FixedRecordAdapter;
import mvsedit.io.SaveListener;
import mvsedit.io.StrictTextWriter;
import mvsedit.io.TextRows;
import mvsedit.io.view.ViewSession;
import mvsedit.model.Line;
import mvsedit.primary.KeptRows;
import mvsedit.primary.RecordTransform;
import mvsedit.sort.Order;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;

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
 * cartella e rename atomico (vedi {@link mvsedit.io.AtomicFile}); il file non
 * viene mai tenuto tutto in memoria.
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
  /** Modalita' fissata all'apertura: il lettore puo' mancare, il formato no. */
  private final boolean fixedMode;
  private final int fixedLrecl;
  private final Path swapDir;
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

  /** Sposta il temporaneo sul target (seam per i test). */
  interface Mover {
    void move(Path tmp, Path target) throws IOException;
  }

  private Mover mover = DiskEditSession::moveDefault;

  /** Inizio (riga logica) di ogni blocco; null = da ricalcolare. */
  private int[] starts;

  /** Cache delle righe pending (si invalida su flag e modifiche strutturali). */
  private int[] pendingCache;
  private int[] pendingMultiCache;
  private boolean pendingDirty = true;

  /**
   * True quando una lettura del journal e' fallita (file di swap corrotto o
   * troncato): il testo di quella riga e' perso e il salvataggio va rifiutato,
   * perche' scrivere il file con una riga vuota al posto del testo vero lo
   * danneggerebbe. Lo stato e' appiccicoso: il contenuto non torna.
   */
  private boolean textLost;

  /**
   * Una riga del file originale non e' piu' leggibile (lettore chiuso o
   * {@link ViewSession#hasReadFailure()}). Appiccicoso come {@link #textLost}:
   * il salvataggio va rifiutato, altrimenti quella riga diventerebbe vuota.
   */
  private boolean readLost;

  /** Il lettore e' stato chiuso e non e' stato possibile riaprirlo. */
  private boolean readerLost;

  /**
   * Una pagina dell'ordine esterno di un SORT non e' piu' leggibile (file di
   * swap corrotto, tag GCM fallito): il testo delle righe ordinate non e'
   * affidabile. Appiccicoso, come {@link #textLost}: il salvataggio va
   * rifiutato, perche' scriverebbe righe sbagliate o vuote.
   */
  private boolean sortLost;

  /**
   * Il file e' stato scritto ma non riletto: il tab va riaperto prima di
   * continuare a lavorarci. Non si torna indietro da soli.
   */
  private boolean needsReload;

  private DiskEditSession(Path path, Charset preferred, int lrecl, ViewSession reader,
                          RowJournal journal, long textBudget, Path swapDir) {
    this.path = path;
    this.preferred = preferred;
    this.fixedMode = lrecl > 0;
    this.fixedLrecl = Math.max(0, lrecl);
    this.reader = reader;
    this.journal = journal;
    this.textBudget = Math.max(0, textBudget);
    this.swapDir = swapDir;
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

  /**
   * Solo test: sessione con un lettore gia' pronto fornito dal chiamante. La
   * usa {@code DiskEditSessionTest} per simulare un errore di lettura a meta'
   * file (l'IOException che la VIEW normalmente inghiotte).
   */
  static DiskEditSession forTest(Path file, Charset preferred, int lrecl, ViewSession reader,
                                 Path swapDir) throws IOException {
    RowJournal journal = RowJournal.create(swapDir, 1 << 20);
    return new DiskEditSession(file, preferred, lrecl, reader, journal, 0, swapDir);
  }

  private static DiskEditSession start(Path file, Charset preferred, int lrecl, Path swapDir,
                                       long journalCap, boolean sync) throws IOException {    ViewSession reader;
    if (lrecl > 0) {
      reader = ViewSession.startFixed(file, preferred, lrecl); // gia' pronta, nessun indice
    } else {
      reader = sync
          ? ViewSession.startSync(file, preferred)
          : ViewSession.start(file, preferred);
    }
    cleanStaleJournals(swapDir);
    mvsedit.sort.SortFiles.cleanStale(swapDir);
    Path legacy = SwapLocation.homeDir();
    try {
      if (swapDir != null && !legacy.toAbsolutePath().normalize()
          .equals(swapDir.toAbsolutePath().normalize())) {
        cleanStaleJournals(legacy);
        mvsedit.sort.SortFiles.cleanStale(legacy);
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
    return new DiskEditSession(file, preferred, lrecl, reader, journal, budget, swapDir);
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
  /** Cartella dei file temporanei (journal e merge esterno). */
  public Path swapDir() { return swapDir; }
  /** True per una sessione a record fissi ({@code --lrecl}). */
  public boolean isFixed() { return fixedMode; }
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
  public int lrecl() {
    return fixedMode ? Math.max(1, fixedLrecl)
                     : (reader == null ? 1 : Math.max(1, reader.lrecl()));
  }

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
    if (b instanceof SortBlock) return ((SortBlock) b).sortText(at[1]);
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
    if (b instanceof SortBlock) {
      SortBlock sb = (SortBlock) b;
      int out = sb.offset + at[1];
      long id = sb.source.baseId(sb.source.orderAt(out));
      return new SortLine(this, sb.source, out, id);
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
    if (b instanceof SortBlock) {
      SortBlock sb = (SortBlock) b;
      return sb.source.baseId(sb.source.orderAt(sb.offset + at[1]));
    }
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
      } else if (b instanceof SortBlock) {
        SortBlock sb = (SortBlock) b;
        if (sb.source.mightContain(id)) {
          int local = sb.source.localOfId(id);
          if (local >= 0 && !sb.source.isTaken(local)) {
            int out = sb.source.outputOf(local);
            if (out >= sb.offset && out < sb.offset + sb.count)
              return from + (out - sb.offset);
          }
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
    if (l instanceof SortLine && ((SortLine) l).session() == this) {
      SortLine sl = (SortLine) l;
      return rowOfSortLine(sl.source(), sl.out());
    }
    if (!(l instanceof DiskLine) || ((DiskLine) l).session() != this) return -1;
    return rowOfId(((DiskLine) l).id());
  }

  // ---- testo ----

  private String srcText(int srcRow) {
    ViewSession r = reader;
    if (r == null) {
      readLost = true;
      return "";
    }
    if (srcRow < 0 || srcRow >= r.size()) {
      readLost = true;
      return "";
    }
    // fixed: testo logico (byte veri, senza padding sintetico ne' 0x00 finali)
    String s = r.isFixed() ? r.logicalText(srcRow) : r.text(srcRow);
    if (r.hasReadFailure()) readLost = true;
    return s;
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
    if (b instanceof SortBlock) {
      SortBlock sb = (SortBlock) b;
      int out = sb.offset + at[1];
      if (sb.source.orderAt(out) != out) return null; // tratto spostato: niente byte grezzi
      int srcRow = sb.source.baseSrcRow(out);
      return srcRow < 0 ? null : reader.rowBytes(srcRow);
    }
    if (!(b instanceof SrcBlock)) return null;
    return reader.rowBytes(((SrcBlock) b).srcRow + at[1]);
  }

  private String cellText(Cell c) {
    if (c.text != null) { lru.get(c); return c.text; }
    String s = journal.read(c.journalOff, c.journalLen);
    if (s == null) {
      // lettura corrotta: il testo non c'e' piu'. Meglio una riga vuota in
      // memoria e un salvataggio rifiutato che scrivere un file mutilato.
      textLost = true;
      return "";
    }
    return s;
  }

  /** True quando una riga spillata non e' piu' leggibile dal journal. */
  boolean textLost() { return textLost; }

  /** True quando una riga del file originale non e' piu' leggibile. */
  boolean readLost() { return readLost; }

  /** True quando il file e' stato scritto ma non riletto (tab da riaprire). */
  public boolean needsReload() { return needsReload; }

  /**
   * True quando il buffer puo' essere salvato senza rischiare di perdere
   * testo. Fail-closed: qualunque lettura fallita (file originale, journal,
   * sort) o lettore perso blocca il salvataggio. Il target originale resta
   * intatto quando {@link #save(Path, Charset)} / {@link #saveFixed(Path,
   * SaveListener)} rifiutano.
   */
  public boolean canSave() { return saveBlockedReason() == null; }

  /**
   * Motivo (in inglese, per la barra di stato) per cui il salvataggio e'
   * bloccato, oppure null quando si puo' salvare.
   */
  public String saveBlockedReason() {
    if (needsReload || readerLost)
      return "the original file can no longer be read: reopen the tab";
    ViewSession r = reader;
    if (r == null) return "the original file is no longer open";
    if (r.isFailed()) return "the original file could not be read";
    if (r.hasReadFailure() || readLost)
      return "a row of the original file could not be read";
    if (textLost) return "a row of text is lost (journal read failed)";
    if (sortLost) return "a sorted row could not be read (the sort order is damaged)";
    if (!r.isReady()) return "the original file is still being indexed";
    return null;
  }

  /** Rifiuta il salvataggio prima di toccare il file temporaneo. */
  private void requireSavable() throws IOException {
    String why = saveBlockedReason();
    if (why != null) throw new IOException(why + ": the file was not written");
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
    if (b instanceof SortBlock) {
      materializeSortRow(bi, (SortBlock) b, text, changed);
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

  /**
   * Converte una riga di un {@link SortBlock} in una cella vera con lo stesso
   * id della riga sorgente: i flag (esclusione, etichetta, ...) vivono gia' in
   * mappe keyed by id, quindi seguono il testo senza copie. La riga sorgente
   * viene marcata "presa" perche' al rilascio del blocco i suo flag non vanno
   * cancellati.
   */
  private void materializeSortRow(int bi, SortBlock sb, String text, boolean changed) {
    int out = sb.offset;
    int src = sb.source.orderAt(out);
    Cell c = newCell(text == null ? "" : text, changed);
    if (src >= 0) {
      // la sorgente e' leggibile: la cella eredita il suo id, cosi' i flag
      // (esclusione, etichetta, ...) seguono il testo senza copie.
      long id = sb.source.baseId(src);
      c.id = id;
      // il vecchio id puo' essere positivo e piu' grande del contatore corrente?
      if (id > 0 && id >= nextId) nextId = id + 1;
      sb.source.take(src);
    }
    // con src < 0 (ordine danneggiato) resta l'id nuovo di newCell: il testo
    // non e' affidabile ma il buffer non usa un id inesistente.
    forget(sb); // solo unref: i flag della sorgente restano
    TxtBlock t = new TxtBlock();
    t.cells.add(c);
    t.count = 1;
    blocks.set(bi, t);
    generation++;
    starts = null;
    pendingDirty = true;
    mergeAt(bi - 1);
    mergeAt(bi);
    spillIfNeeded();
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
  public long memoryBytes() {
    long m = memTextBytes;
    Set<SortSource> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Block b : blocks) {
      if (b instanceof SortBlock) m += ((SortBlock) b).source.deepMemory(seen);
    }
    return m;
  }

  /** Budget del testo in memoria prima dello spill nel journal (test). */
  public void setTextBudget(long bytes) {
    textBudget = Math.max(0, bytes);
    spillIfNeeded();
  }

  /** Byte scritti nel journal (test/diagnostica). */
  public long journalBytes() { return journal.written(); }

  /** Solo per i test: simula un rename fallito (file aperto su Windows). */
  void setMoverForTest(Mover m) {
    mover = m == null ? DiskEditSession::moveDefault : m;
  }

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

  /**
   * Cancella in blocco l'intervallo {@code [from, from+count)}. Isola i due
   * confini (al piu' due split) e poi elimina i blocchi coperti: per un
   * intervallo di milioni di righe originali e' un solo {@link SrcBlock} tolto
   * dalla lista, non milioni di rimozioni.
   */
  public void removeRange(int from, int count) {
    ensureBlocks();
    if (count <= 0 || from < 0 || from >= size) return;
    if ((long) from + count > size) count = size - from;
    if (count <= 0) return;
    int first = boundary(from);
    int last = boundary(from + count);
    if (last <= first) return;
    for (int i = last - 1; i >= first; i--) forget(blocks.remove(i));
    size -= count;
    generation++;
    starts = null;
    pendingDirty = true;
    mergeAt(first - 1);
  }

  public void replace(int at, Line l) {
    int bi = isolate(at);
    if (bi < 0) return;
    // Copia testo e flag della riga in arrivo PRIMA di scartare la cella
    // vecchia: quando la riga e' la cella stessa (SORT su una riga che resta
    // al suo posto) i flag vivono nei set della sessione e forget() li
    // cancellerebbe prima che cellOf() possa leggerli.
    Cell next = cellOf(l);
    forget(blocks.get(bi));
    TxtBlock t = new TxtBlock();
    t.cells.add(next);
    t.count = 1;
    blocks.set(bi, t);
    generation++;
    starts = null;
    mergeAt(bi - 1);
    // Un SORT riscrive molte righe di fila: senza questo spill il testo di
    // tutte le celle nuove resterebbe in heap fino al primo setText (che con
    // BOUNDS pieni e' spesso un no-op).
    spillIfNeeded();
  }

  /** Rimuove la riga e la restituisce clonata (undo di {@code Buffer}). */
  public Line removeAndClone(int at) {
    Line l = line(at);
    if (l == null) return null;
    Line copy = l.clone();
    remove(at);
    return copy;
  }

  // ---- SORT esterno: blocco pigro sulla piece table ----

  /**
   * Installa l'ordine prodotto dal merge esterno sulle righe
   * {@code [from, toExclusive)}: le righe diventano un unico {@link SortBlock}
   * che applica la permutazione a ogni lettura.
   *
   * <p>Il testo non viene riscritto nel journal: per una riga di output
   * {@code o} si compone {@code prefisso(base[o]) + tratto(base[order[o]]) +
   * suffisso(base[o])}, esattamente come il SORT in memoria con i BOUNDS. Un
   * file da milioni di righe si ordina quindi senza allocare una copia del
   * testo ne' una pre-immagine undo per riga.
   *
   * @param from        prima riga del range (0-based)
   * @param toExclusive fine esclusiva del range
   * @param order       permutazione locale al range prodotta da
   *                    {@code ExternalSort}
   * @param left        prima colonna dei BOUNDS (1-based)
   * @param right       ultima colonna dei BOUNDS (1-based, inclusa)
   */
  public void installSort(int from, int toExclusive, Order order, int left, int right) {
    installSort(from, toExclusive, order, left, right, false, null, null);
  }

  /**
   * Installa il risultato del SORT esterno. Con {@code whole} la permutazione
   * e' compattata (filtro UNIQUE o duplicati): l'ordine contiene solo
   * le righe tenute, i BOUNDS coprono il record intero e la riga di output e'
   * direttamente quella tenuta; il range si accorcia di altrettante righe.
   */
  public void installSort(int from, int toExclusive, Order order, int left, int right,
                          boolean whole) {
    installSort(from, toExclusive, order, left, right, whole, null, null);
  }

  /**
   * Variante con le trasformazioni ridotte {@code INREC}/{@code OUTREC}: il
   * testo viene composto e trasformato pigramente a ogni lettura, senza
   * riscrivere il range nel journal.
   */
  public void installSort(int from, int toExclusive, Order order, int left, int right,
                          boolean whole, RecordTransform inrec, RecordTransform outrec) {
    installSort(from, toExclusive, order, left, right, whole, inrec, outrec, null);
  }

  /**
   * Variante con il filtro di condizione {@code INCLUDE}/{@code OMIT}: le
   * righe omesse non fanno parte dell'ordine e {@code INREC} numera le righe
   * tenute ({@link KeptRows#rank(int)}), non la posizione originale.
   */
  public void installSort(int from, int toExclusive, Order order, int left, int right,
                          boolean whole, RecordTransform inrec, RecordTransform outrec,
                          KeptRows kept) {
    ensureBlocks();
    if (order == null) throw new IllegalArgumentException("missing sort order");
    if (from < 0) from = 0;
    if (toExclusive > size) toExclusive = size;
    if (from >= toExclusive) return;
    int range = toExclusive - from;
    if (order.size() > range || (order.size() < range && !whole))
      throw new IllegalArgumentException("sort order size mismatch");
    if (order.size() == 0) {
      // Il filtro di condizione ha omesso ogni riga: il range sparisce, senza
      // un SortBlock vuoto (la piece table non ammette blocchi a lunghezza 0).
      removeRange(from, range);
      order.close();
      return;
    }
    int first = boundary(from);
    int last = boundary(toExclusive);
    if (last <= first) return;
    List<Block> captured = new ArrayList<>(blocks.subList(first, last));
    blocks.subList(first, last).clear();
    SortSource src = new SortSource(order, captured, left, right, whole, inrec, outrec, kept);
    blocks.add(first, new SortBlock(src, 0, order.size()));
    size -= range - order.size();
    generation++;
    starts = null;
    pendingDirty = true;
    mergeAt(first - 1); // un SortBlock non si fonde con il testo: no-op
  }

  /** Riga (fallback per le {@link SortLine}) di una riga di un SortBlock. */
  int rowOfSortLine(SortSource source, int out) {
    ensureBlocks();
    int from = 0;
    for (Block b : blocks) {
      if (b instanceof SortBlock) {
        SortBlock sb = (SortBlock) b;
        if (sb.source == source && out >= sb.offset && out < sb.offset + sb.count)
          return from + (out - sb.offset);
      }
      from += b.count;
    }
    return -1;
  }

  /** Scrive una riga di un SortBlock (materializzandola), se esiste ancora. */
  void writeSortLine(SortSource source, int out, long id, String t, boolean changed) {
    int row = rowOfSortLine(source, out);
    if (row < 0) row = rowOfId(id);
    if (row >= 0) setText(row, t, changed);
  }

  /** True quando la riga di output ha un testo diverso dall'originale. */
  boolean sortChanged(SortSource source, int out) { return source.changedAt(out); }

  /** Chiude gli ordini di tutti i SortBlock (salvataggio e chiusura). */
  private void closeSortOrders() {
    Set<SortSource> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Block b : blocks) {
      if (b instanceof SortBlock) ((SortBlock) b).source.closeDeep(seen);
    }
  }

  private void forget(Block b) {
    if (b instanceof SortBlock) {
      ((SortBlock) b).source.unref();
      return;
    }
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
    } else if (b instanceof SortBlock) {
      SortBlock s = (SortBlock) b;
      right = new SortBlock(s.source, s.offset + off, s.count - off);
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
   * Salva sul percorso (streaming, atomico): temporaneo nella stessa cartella,
   * dimensione verificata e solo alla fine rename sul target. Un errore di
   * codifica, una scrittura corta o un errore degli attributi non toccano il
   * file originale e <b>non</b> chiudono il lettore.
   *
   * <p>Solo un rename fallito puo' dipendere dal file ancora aperto (Windows):
   * in quel caso, e soltanto quando il target e' il file della sessione, il
   * lettore viene chiuso e lo <b>stesso</b> temporaneo spostato di nuovo. Se
   * anche il secondo tentativo fallisce il lettore viene riaperto, cosi' le
   * righe del file restano leggibili; un salvataggio riuscito con questo giro
   * ricostruisce poi la baseline sui nuovi indici ({@link #rebaseOn}).
   */
  public void save(Path target, Charset cs) throws IOException {
    save(target, cs, SaveListener.NONE);
  }

  /** Salvataggio con avanzamento (barra di stato), vedi {@link SaveListener}. */
  public void save(Path target, Charset cs, SaveListener listener) throws IOException {
    // Fail-closed: un lettore perso o una riga illeggibile non devono mai
    // produrre un file con quella riga vuota. Si rifiuta prima del temporaneo.
    requireSavable();
    SaveListener l = listener == null ? SaveListener.NONE : listener;
    Charset enc = cs == null ? preferred : cs;
    Path abs = AtomicFile.resolved(target);
    boolean same = sameTarget(abs);
    Path tmp = FileAttributes.tempFile(abs);
    boolean closed;
    try {
      CountingStream counter =
          new CountingStream(new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16));
      try (Writer w = new BufferedWriter(
          new StrictTextWriter(counter, enc), 1 << 16)) {
        long row = 0;
        for (String s : rowsText(l)) {
          String text = s == null ? "" : s;
          // stesso vincolo del salvataggio in memoria: nessuna riga puo'
          // contenere un terminatore, o la rilettura la spezzerebbe
          TextRows.check(text, ++row);
          w.write(text);
          w.write('\n');
        }
      }
      // Rilettura dei flag dopo il giro: una riga letta male durante il
      // salvataggio ha gia' riempito il temporaneo, che non va spostato.
      requireSavable();
      long written = counter.count();
      checkSize(tmp, written, "short write");
      FileAttributes.copy(abs, tmp); // sovrascrittura: il target tiene i suoi attributi
      FileAttributes.force(tmp);
      closed = moveOrRetryClosed(tmp, abs, same, false, enc, 0);
      checkSize(abs, written, "save incomplete");
      FileAttributes.forceDirectory(abs);
    } catch (java.nio.charset.CharacterCodingException ex) {
      if (same && reader == null) restoreReader(abs, false, enc, 0);
      FileAttributes.deleteQuietly(tmp);
      throw new IOException("character not representable in " + enc.name(), ex);
    } catch (IOException | RuntimeException ex) {
      if (same && reader == null) restoreReader(abs, false, enc, 0);
      FileAttributes.deleteQuietly(tmp);
      throw ex;
    }
    if (closed) rebaseOn(abs, enc); // lettore chiuso per il rename
    markAllSaved();
  }

  /**
   * Salva un buffer a <b>record fissi</b> (streaming, atomico): i record
   * originali non modificati vengono copiati byte per byte, quelli modificati
   * o inseriti sono codificati con il charset di lettura e completati a LRECL
   * con {@code 0x00} (mai un troncamento silenzioso). Stesse regole di
   * {@link #save(Path, Charset, SaveListener)} per rename e rebase.
   */
  public void saveFixed(Path target, SaveListener listener) throws IOException {
    requireSavable();
    SaveListener l = listener == null ? SaveListener.NONE : listener;
    int lrecl = lrecl();
    long records = size();
    long expected = (long) lrecl * records;
    Charset cs = charset();
    Path abs = AtomicFile.resolved(target);
    boolean same = sameTarget(abs);
    Path tmp = FileAttributes.tempFile(abs);
    boolean closed;
    try {
      CountingStream counter =
          new CountingStream(new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16));
      try (OutputStream out = counter) {
        for (byte[] rec : fixedRecords(l)) out.write(rec);
      }
      requireSavable();
      checkSize(tmp, expected, "short write");
      FileAttributes.copy(abs, tmp);
      FileAttributes.force(tmp);
      closed = moveOrRetryClosed(tmp, abs, same, true, cs, lrecl);
      checkSize(abs, expected, "save incomplete");
      FileAttributes.forceDirectory(abs);
    } catch (RecordFailure e) {
      if (same && reader == null) restoreReader(abs, true, cs, lrecl);
      FileAttributes.deleteQuietly(tmp);
      throw e.io; // carattere non codificabile, riga troppo lunga o record perso
    } catch (IOException | RuntimeException e) {
      if (same && reader == null) restoreReader(abs, true, cs, lrecl);
      FileAttributes.deleteQuietly(tmp);
      throw e;
    }
    if (closed) rebaseOnFixed(abs, cs, lrecl);
    markAllSaved();
  }

  /**
   * Sposta il temporaneo sul target. Se fallisce e il target e' il file della
   * sessione, chiude il lettore e ritenta lo <b>stesso</b> file (Windows: il
   * file aperto impedisce il rename). Se anche il secondo tentativo fallisce
   * il lettore viene riaperto e viene lanciata l'eccezione del secondo
   * tentativo, con la prima come soppressa. Restituisce true quando il lettore
   * e' stato chiuso (il chiamante deve ricostruire la baseline).
   */
  private boolean moveOrRetryClosed(Path tmp, Path target, boolean same, boolean fixed,
                                    Charset cs, int lrecl) throws IOException {
    try {
      mover.move(tmp, target);
      return false;
    } catch (IOException first) {
      if (!same) throw first; // un altro percorso non dipende dal nostro lettore
      closeReader();
      try {
        mover.move(tmp, target);
        return true;
      } catch (IOException retry) {
        restoreReader(target, fixed, cs, lrecl);
        retry.addSuppressed(first);
        throw retry;
      }
    }
  }

  /** Riapre il lettore sul file appena salvato (le righe restano leggibili). */
  private void restoreReader(Path target, boolean fixed, Charset cs, int lrecl) {
    if (reader != null) return;
    Charset enc = cs == null ? preferred : cs;
    try {
      ViewSession next = fixed ? ViewSession.startFixed(target, enc, lrecl)
                               : ViewSession.startSync(target, enc);
      if (!next.isReady()) {
        next.close();
        readerLost = true;
        needsReload = true;
        return;
      }
      reader = next;
      readerLost = false;
    } catch (RuntimeException e) {
      // il salvataggio e' gia' avvenuto: senza lettore le righe del file
      // originale apparirebbero vuote. Fail-closed: niente piu' salvataggi
      // finche' il tab non viene riaperto.
      readerLost = true;
      needsReload = true;
    }
  }

  private void closeReader() {
    ViewSession r = reader;
    reader = null;
    if (r != null) r.close();
  }

  /** True quando {@code abs} e' il file su cui la sessione legge (anche via link). */
  private boolean sameTarget(Path abs) {
    try {
      return Files.isSameFile(abs, path);
    } catch (IOException | RuntimeException e) {
      return abs.toAbsolutePath().normalize()
          .equals(path.toAbsolutePath().normalize());
    }
  }

  private static void checkSize(Path p, long expected, String what) throws IOException {
    long on = Files.size(p);
    if (on != expected)
      throw new IOException(what + ": " + on + " of " + expected + " bytes");
  }

  /** Spostamento atomico con fallback quando il filesystem non lo supporta. */
  private static void moveDefault(Path tmp, Path target) throws IOException {
    try {
      Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException e) {
      Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  /** Ricostruisce la baseline sul file appena scritto (righe: stessi indici). */
  private void rebaseOn(Path target, Charset cs) throws IOException {
    adoptReader(ViewSession.startSync(target, cs == null ? preferred : cs));
  }

  /** Ricostruisce la baseline fixed sul file appena scritto. */
  private void rebaseOnFixed(Path target, Charset cs, int lrecl) throws IOException {
    adoptReader(ViewSession.startFixed(target, cs == null ? preferred : cs, lrecl));
  }

  /**
   * Installa il nuovo lettore: migra prima lo stato di riga sui nuovi id (la
   * piece table deve essere ancora quella vecchia) e poi azzera blocchi e
   * contatori. L'ordine delle righe non cambia, quindi la riga {@code r}
   * diventa {@code enc(r)}.
   */
  private void adoptReader(ViewSession next) throws IOException {
    // Non si azzera la piece table su un lettore che non e' pronto: il
    // contenuto resterebbe senza origine e il prossimo salvataggio
    // scriverebbe righe vuote. Il vecchio stato resta com'e'.
    if (next == null || !next.isReady()) {
      if (next != null) next.close();
      readerLost = true;
      needsReload = true;
      throw new IOException("the saved file could not be re-read: reopen it");
    }
    remapState();
    closeSortOrders(); // gli ordini su disco non servono piu': il testo e' nel file
    ViewSession old = reader;
    reader = next;
    if (old != null && old != next) old.close();
    blocks.clear();
    blocksReady = false;
    changedRows.clear();
    lru.clear();
    memTextBytes = 0;
    nextId = 1;
    generation++;
    ensureBlocks();
    pendingDirty = true;
    readLost = false;
    readerLost = false;
    needsReload = false;
  }

  /**
   * Migra lo stato di riga dai vecchi id ai nuovi dopo un salvataggio. Le righe
   * restano nello stesso ordine, ma sono tutte righe del file: i flag seguono
   * il testo e gli id positivi delle celle inserite non devono riapparire su un
   * inserimento successivo. Va chiamata con la vecchia piece table ancora in
   * piedi.
   */
  private void remapState() {
    int n = size();
    long[] oldId = new long[n];
    boolean[] excluded = new boolean[n];
    for (int r = 0; r < n; r++) {
      oldId[r] = idAt(r);
      excluded[r] = excludedId(oldId[r]);
    }
    Set<Long> oldRuler = new HashSet<>(ruler);
    Set<Long> oldBnds = new HashSet<>(bnds);
    Set<Long> oldTabs = new HashSet<>(tabs);
    Set<Long> oldMask = new HashSet<>(mask);
    Set<Long> oldHex = new HashSet<>(hex);
    Set<Long> oldTextEntry = new HashSet<>(textEntry);
    Set<Long> oldPendingInsert = new HashSet<>(pendingInsert);
    Set<Long> oldPendingMulti = new HashSet<>(pendingMulti);
    Map<Long, String> oldLabels = new HashMap<>(labels);
    Map<Long, String> oldChanges = new HashMap<>(changeFlags);

    excludedSrc.clear();
    excludedNew.clear();
    ruler.clear();
    bnds.clear();
    tabs.clear();
    mask.clear();
    hex.clear();
    textEntry.clear();
    pendingInsert.clear();
    pendingMulti.clear();
    labels.clear();
    changeFlags.clear();

    for (int r = 0; r < n; r++) {
      long id = oldId[r];
      long nid = enc(r);
      if (excluded[r]) excludedSrc.set(r, true);
      if (oldRuler.contains(id)) ruler.add(nid);
      if (oldBnds.contains(id)) bnds.add(nid);
      if (oldTabs.contains(id)) tabs.add(nid);
      if (oldMask.contains(id)) mask.add(nid);
      if (oldHex.contains(id)) hex.add(nid);
      if (oldTextEntry.contains(id)) textEntry.add(nid);
      if (oldPendingInsert.contains(id)) pendingInsert.add(nid);
      if (oldPendingMulti.contains(id)) pendingMulti.add(nid);
      String label = oldLabels.get(id);
      if (label != null) labels.put(nid, label);
      String flag = oldChanges.get(id);
      if (flag != null) changeFlags.put(nid, flag);
    }
    pendingDirty = true;
    Line.bumpPendingEpoch();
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
    if (b instanceof SortBlock) {
      SortBlock sb = (SortBlock) b;
      int out = sb.offset + at[1];
      int pos = sb.source.orderAt(out);
      if (pos == out && !sb.source.baseChanged(pos)) {
        // riga non spostata e non modificata: il record originale si copia
        // byte per byte
        int srcRow = sb.source.baseSrcRow(pos);
        if (srcRow >= 0) return originalRecord(srcRow, lrecl);
      }
      return adapter.record(sb.sortText(at[1]));
    }
    if (b instanceof SrcBlock) {
      int srcRow = ((SrcBlock) b).srcRow + at[1];
      return originalRecord(srcRow, lrecl);
    }
    return adapter.record(cellText(((TxtBlock) b).cells.get(at[1])));
  }

  /**
   * Copia intatta di un record originale. Un record che non si riesce a
   * leggere e' un errore, mai un record di zeri: completare con {@code 0x00}
   * andrebbe bene solo per l'ultimo record corto, gia' gestito qui sotto.
   */
  private byte[] originalRecord(int srcRow, int lrecl) throws IOException {
    ViewSession r = reader;
    if (r == null) {
      readerLost = true;
      throw new IOException("the original file is no longer open: the file was not written");
    }
    byte[] raw = r.rowRaw(srcRow);
    if (raw == null) {
      readLost = true;
      throw new IOException("a record of the original file could not be read (row "
          + (srcRow + 1) + "): the file was not written");
    }
    if (raw.length > lrecl)
      throw new IOException("record " + (srcRow + 1) + " is longer than LRECL " + lrecl);
    if (raw.length == lrecl) return raw;
    byte[] out = new byte[lrecl];
    System.arraycopy(raw, 0, out, 0, raw.length); // ultimo record corto: zeri in coda
    return out;
  }

  /** IOException sollevata dentro l'iteratore dei record (che non puo' lanciarla). */
  private static final class RecordFailure extends RuntimeException {
    final IOException io;
    RecordFailure(IOException io) { super(io); this.io = io; }
  }

  /** Stream che conta i byte scritti (controllo di dimensione del temporaneo). */
  private static final class CountingStream extends FilterOutputStream {
    private long count;
    CountingStream(OutputStream out) { super(out); }
    long count() { return count; }
    @Override public void write(int b) throws IOException { out.write(b); count++; }
    @Override public void write(byte[] b, int off, int len) throws IOException {
      out.write(b, off, len);
      count += len;
    }
  }

  @Override public void close() {
    closeReader();
    closeSortOrders();
    journal.close();
  }

  // ---- riga materializzata ----

  /** {@link Line} collegata alla sessione: legge e scrive nello store su disco. */
  static class DiskLine extends Line {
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

  /**
   * {@link Line} di una riga ordinata: legge la riga composta dal
   * {@link SortBlock} e, al primo setText, materializza la riga in una cella
   * vera con l'id della riga sorgente (i flag seguono il testo).
   */
  static final class SortLine extends DiskLine {
    private final DiskEditSession session;
    private final DiskEditSession.SortSource source;
    private final int out;
    private final long id;

    SortLine(DiskEditSession session, DiskEditSession.SortSource source, int out, long id) {
      super(session, id, null, -1);
      this.session = session;
      this.source = source;
      this.out = out;
      this.id = id;
    }

    DiskEditSession session() { return session; }

    DiskEditSession.SortSource source() { return source; }

    int out() { return out; }

    @Override public String getText() {
      int row = session.rowOfSortLine(source, out);
      if (row < 0) row = session.rowOfId(id);
      return row < 0 ? source.textAt(out) : session.text(row);
    }

    @Override public void setText(String t) { session.writeSortLine(source, out, id, t, true); }

    @Override public void setTextSilent(String t) {
      session.writeSortLine(source, out, id, t, false);
    }

    @Override public boolean isChanged() { return source.changedAt(out); }

    @Override public void markSaved() { /* le celle sorgente sono in changedRows */ }

    @Override public boolean equals(Object o) {
      return o instanceof SortLine && ((SortLine) o).session == session
          && ((SortLine) o).source == source && ((SortLine) o).out == out;
    }

    @Override public int hashCode() {
      return (System.identityHashCode(source) * 31 + out) * 31
          + System.identityHashCode(session);
    }
  }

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

  /**
   * Un blocco ordinato: {@code count} righe di output a partire da
   * {@code offset} nella permutazione della sua {@link SortSource}.
   */
  private final class SortBlock extends Block {
    final SortSource source;
    final int offset;

    SortBlock(SortSource source, int offset, int count) {
      this.source = source;
      this.offset = offset;
      this.count = count;
      source.refs++;
    }

    String sortText(int i) { return source.textAt(offset + i); }
  }

  /**
   * Le righe di base di un SORT esterno e la permutazione del merge.
   *
   * <p>Possiede i blocchi che coprivano il range (rimossi dalla piece table ma
   * con lo stesso testo e gli stessi id) e l'{@link Order} con la permutazione.
   * Ogni {@link SortBlock} che lo usa ne tiene un riferimento; quando l'ultimo
   * blocco sparisce l'ordine viene chiuso (file temporaneo cancellato) e le
   * celle sorgente non materializzate liberano flag e memoria.
   *
   * <p>Un SortBlock puo' contenere un SortBlock (SORT su un range che ne
   * include uno gia' ordinato): la risoluzione di testo e id e' ricorsiva.
   */
  private final class SortSource {
    final Order order;
    final int left;
    final int right;
    final int size;
    /** True con un filtro dei duplicati: la riga di output e' la riga tenuta. */
    final boolean whole;
    final RecordTransform inrec;
    final RecordTransform outrec;
    /** Righe tenute dalla condizione: rango 1-based per INREC, null senza. */
    final KeptRows kept;
    final boolean hasTransform;
    private Block[] sblocks;
    private int[] sstarts;
    int refs;
    private boolean closed;
    private final BitSet taken = new BitSet();

    SortSource(Order order, List<Block> captured, int left, int right, boolean whole,
               RecordTransform inrec, RecordTransform outrec, KeptRows kept) {
      this.order = order;
      this.left = Math.max(1, left);
      this.right = Math.max(this.left, right);
      this.whole = whole;
      this.inrec = inrec;
      this.outrec = outrec;
      this.kept = kept;
      this.hasTransform = inrec != null || outrec != null;
      this.sblocks = captured.toArray(new Block[0]);
      this.sstarts = new int[sblocks.length];
      int n = 0;
      for (int i = 0; i < sblocks.length; i++) {
        sstarts[i] = n;
        n += sblocks[i].count;
      }
      this.size = n;
    }

    /** Testo della riga di output {@code o} (prefisso + medio + suffisso). */
    String textAt(int o) {
      if (sblocks == null) return "";
      int pos = orderAt(o);
      if (pos < 0) return "";
      String t;
      if (inrec != null) {
        // INREC ricostruisce il record: nessun prefisso/suffisso dei BOUNDS.
        // Con INCLUDE/OMIT la sequenza e' il rango fra le righe tenute, non
        // la posizione originale nel range.
        long seq = kept != null ? kept.rank(pos) : pos + 1L;
        t = inrec.apply(baseText(pos), seq);
      } else if (whole) {
        t = baseText(pos); // il record intero e' la riga tenuta
      } else {
        String base = baseText(o);
        int bl = base.length();
        String pref = base.substring(0, Math.min(left - 1, bl));
        String suff = bl > right ? base.substring(right) : "";
        t = pref + middle(pos) + suff;
      }
      if (outrec != null) t = outrec.apply(t, o + 1L);
      return t;
    }

    /**
     * Posizione di origine di una riga di output. Un valore fuori intervallo
     * (tipicamente -1 da una pagina corrotta dell'ordine) segna {@link #sortLost}
     * e restituisce -1: il testo letto non e' affidabile e il salvataggio verra'
     * rifiutato, mai scritto.
     */
    int orderAt(int o) {
      int pos = order.get(o);
      if (pos < 0 || pos >= size || (kept != null && !kept.kept(pos))) {
        sortLost = true;
        return -1;
      }
      return pos;
    }

    private String middle(int pos) {
      String src = baseText(pos);
      int sl = src.length();
      return src.substring(Math.min(left - 1, sl), Math.min(right, sl));
    }

    private String baseText(int pos) {
      int i = blockOf(pos);
      if (i < 0) return "";
      return blockText(sblocks[i], pos - sstarts[i]);
    }

    private String blockText(Block b, int off) {
      if (b instanceof SrcBlock) return srcText(((SrcBlock) b).srcRow + off);
      if (b instanceof SortBlock) return ((SortBlock) b).sortText(off);
      return cellText(((TxtBlock) b).cells.get(off));
    }

    long baseId(int pos) {
      int i = blockOf(pos);
      if (i < 0) return Long.MIN_VALUE;
      return blockId(sblocks[i], pos - sstarts[i]);
    }

    private long blockId(Block b, int off) {
      if (b instanceof SrcBlock) return enc(((SrcBlock) b).srcRow + off);
      if (b instanceof SortBlock) {
        SortBlock s = (SortBlock) b;
        return s.source.baseId(s.source.orderAt(s.offset + off));
      }
      return ((TxtBlock) b).cells.get(off).id;
    }

    boolean baseChanged(int pos) {
      if (hasTransform) return true;
      int i = blockOf(pos);
      if (i < 0) return false;
      Block b = sblocks[i];
      int off = pos - sstarts[i];
      if (b instanceof TxtBlock) return ((TxtBlock) b).cells.get(off).changed;
      if (b instanceof SortBlock) {
        SortBlock s = (SortBlock) b;
        return s.source.changedAt(s.offset + off);
      }
      return false;
    }

    /** True quando la riga di output differisce dall'originale. */
    boolean changedAt(int out) {
      if (sblocks == null) return false;
      if (hasTransform) {
        orderAt(out);
        return true;
      }
      int pos = orderAt(out);
      return pos != out || baseChanged(pos);
    }

    /** Riga del file originale che fornisce i byte grezzi, oppure -1. */
    int baseSrcRow(int pos) {
      if (hasTransform) return -1;
      int i = blockOf(pos);
      if (i < 0) return -1;
      Block b = sblocks[i];
      return b instanceof SrcBlock ? ((SrcBlock) b).srcRow + (pos - sstarts[i]) : -1;
    }

    private int blockOf(int pos) {
      if (sblocks == null) return -1;
      int lo = 0, hi = sstarts.length - 1;
      while (lo <= hi) {
        int mid = (lo + hi) >>> 1;
        int begin = sstarts[mid];
        int end = begin + sblocks[mid].count;
        if (pos < begin) hi = mid - 1;
        else if (pos >= end) lo = mid + 1;
        else return mid;
      }
      return -1;
    }

    boolean mightContain(long id) { return localOfId(id) >= 0; }

    /** Posizione di base dell'id, oppure -1. */
    int localOfId(long id) {
      if (sblocks == null) return -1;
      for (int i = 0; i < sblocks.length; i++) {
        Block b = sblocks[i];
        int base = sstarts[i];
        if (b instanceof SrcBlock) {
          SrcBlock s = (SrcBlock) b;
          if (isSrc(id)) {
            int r = srcOf(id);
            if (r >= s.srcRow && r < s.srcRow + s.count) return base + (r - s.srcRow);
          }
        } else if (b instanceof TxtBlock) {
          List<Cell> cells = ((TxtBlock) b).cells;
          for (int j = 0; j < cells.size(); j++) {
            if (cells.get(j).id == id) return base + j;
          }
        } else {
          SortBlock s = (SortBlock) b;
          int p = s.source.localOfId(id);
          if (p >= 0) {
            int o = s.source.outputOf(p);
            if (o >= s.offset && o < s.offset + s.count) return base + (o - s.offset);
          }
        }
      }
      return -1;
    }

    /** Posizione di output della riga di base {@code pos}. */
    int outputOf(int pos) { return order.indexOf(pos); }

    boolean isTaken(int pos) { return taken.get(pos); }

    void take(int pos) { taken.set(pos); }

    /** Rilascia un riferimento; all'ultimo libera ordine, celle e flag. */
    void unref() {
      if (refs > 0) refs--;
      if (refs == 0) release();
    }

    private void release() {
      if (closed) return;
      closed = true;
      Block[] bs = sblocks;
      int[] st = sstarts;
      sblocks = null;
      sstarts = null;
      if (bs != null) {
        for (int i = 0; i < bs.length; i++) {
          Block b = bs[i];
          if (b instanceof TxtBlock) {
            List<Cell> cells = ((TxtBlock) b).cells;
            for (int j = 0; j < cells.size(); j++) {
              Cell c = cells.get(j);
              changedRows.remove(c);
              lru.remove(c);
              if (c.text != null) memTextBytes -= memOf(c);
              // le celle mai materializzate non esistono piu': i loro flag
              // (esclusione, etichetta, ...) vanno rimossi con l'id
              if (!taken.get(st[i] + j)) cleared(c.id);
            }
          } else if (b instanceof SortBlock) {
            ((SortBlock) b).source.unref();
          }
        }
      }
      order.close();
    }

    /** Chiusura senza toccare i flag (salvataggio/chiusura della sessione). */
    void closeDeep(Set<SortSource> seen) {
      if (!seen.add(this)) return;
      Block[] bs = sblocks;
      sblocks = null;
      sstarts = null;
      closed = true;
      order.close();
      if (bs != null) {
        for (Block b : bs) {
          if (b instanceof SortBlock) ((SortBlock) b).source.closeDeep(seen);
        }
      }
    }

    long deepMemory(Set<SortSource> seen) {
      if (!seen.add(this)) return 0;
      long m = order.memoryBytes();
      Block[] bs = sblocks;
      if (bs != null) {
        for (Block b : bs) {
          if (b instanceof SortBlock) m += ((SortBlock) b).source.deepMemory(seen);
        }
      }
      return m;
    }
  }

  private static long enc(int srcRow) { return -(long) srcRow - 1; }
  private static boolean isSrc(long id) { return id < 0; }
  private static int srcOf(long id) { return (int) (-id - 1); }
}
