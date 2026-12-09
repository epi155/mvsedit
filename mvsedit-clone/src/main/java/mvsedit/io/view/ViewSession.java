package mvsedit.io.view;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Sessione di sola lettura su un file grande (VIEW): tiene il {@link LineReader}
 * con l'indice sparso, una cache di righe decodificate e lo stato di riga che
 * in EDIT vive nella {@code Line} (esclusione, righelli, BNDS, HEX, etichette).
 *
 * <p>L'indice viene costruito <b>in background</b> ({@link #start}): la finestra
 * si apre subito, il terminale resta bloccato e la barra di stato mostra
 * l'avanzamento. {@link #startSync} costruisce l'indice nel thread chiamante
 * (test e aperti non interattivi). I listener sono chiamati sul thread che
 * costruisce l'indice: chi tocca la UI deve rimandare all'EDT.
 *
 * <p>Il testo di una riga e' limitato a {@link #MAX_TEXT_BYTES}: un record
 * patologico (JSON senza a capo) non materializza mai l'intero contenuto, ne'
 * nella cache ne' in memoria. I flag di riga stanno in {@link BitSet} (1 bit per
 * riga): un file da 50 milioni di righe costa 6 MB per flag, non 200 MB.
 */
public final class ViewSession implements Closeable {
  /**
   * Tetto per la materializzazione di una riga (byte di file). Un js/css
   * <b>minimizzato</b> e' una sola riga da qualche MB: 4 MB coprono i bundle
   * reali, e una riga patologica (un JSON senza a capo da centinaia di MB) non
   * materializza comunque l'intero contenuto. Oltre il tetto il testo mostrato
   * e cercabile e' tagliato: {@link #truncationNote} lo dice all'apertura.
   */
  public static final int MAX_TEXT_BYTES = 4 * 1024 * 1024;
  /** Budget di default della cache: min(64 MB, heap/16). */
  public static final long MAX_CACHE_BYTES = 64L * 1024 * 1024;

  /**
   * Nota di apertura quando almeno una riga supera {@link #MAX_TEXT_BYTES}:
   * il testo mostrato (e quello che FIND/CHANGE leggono) e' tagliato, quindi
   * le colonne oltre il tetto appaiono vuote e il resto della riga non si
   * trova. Stringa vuota quando nessuna riga e' troncata.
   */
  public static String truncationNote(int lrecl) {
    if (lrecl <= MAX_TEXT_BYTES) return "";
    return "VIEW: righe oltre " + (MAX_TEXT_BYTES / (1024 * 1024)) + " MB troncate (LRECL "
        + lrecl + ")";
  }

  /** Avanzamento dell'apertura. Chiamato sul thread che costruisce l'indice. */
  public interface Listener {
    /** @param bytesRead byte scanditi, {@code total} dimensione del file */
    void progress(long bytesRead, long total);
    /** Indice pronto: da qui in poi {@link ViewSession#size()} e' definitivo. */
    void ready();
    /** Apertura fallita (file illeggibile, fine memoria, ...). */
    void failed(Throwable error);
  }

  /** Abortisce la costruzione dell'indice quando la sessione viene chiusa. */
  private static final class Cancelled extends RuntimeException {
    Cancelled() { super("view session closed"); }
  }

  private final Path path;
  private final Charset preferred;
  private volatile Charset charset;
  private final RowCache cache;
  /** Larghezza dei record fissi ({@code --lrecl}); 0 = righe di testo. */
  private final int fixedLrecl;
  /** Record grezzi (solo fixed): il testo si decodifica da qui, e le righe
   *  esadecimali leggono i byte veri (un byte puo' non tornare dal carattere). */
  private final ByteRows rawRows;
  /** Byte di spazio del charset, calcolato una volta (e' nel percorso del paint). */
  private volatile int spaceByteCache = -1;
  private final BitSet excluded = new BitSet();
  private final BitSet rulerAbove = new BitSet();
  private final BitSet bndsAbove = new BitSet();
  private final BitSet tabsAbove = new BitSet();
  private final BitSet maskAbove = new BitSet();
  private final BitSet hexRows = new BitSet();
  private final Map<Integer, String> labels = new HashMap<>();
  private final List<Listener> listeners = new CopyOnWriteArrayList<>();
  private final Object flagLock = new Object();
  private volatile LineReader reader;
  private volatile boolean closed;
  private volatile boolean failed;
  private volatile Throwable error;
  private volatile long bytesRead;
  private volatile long total;
  /**
   * Prima lettura di una riga fallita ({@link IOException}). Lo stato e'
   * <b>appiccicoso</b>: una riga che non si riesce a leggere non torna, e
   * l'EDIT su disco non deve mai salvare un file con quella riga vuota al posto
   * del testo vero (vedi {@code DiskEditSession.canSave()}).
   */
  private volatile Throwable readFailure;
  /** Scansione completa in corso: {@link #text(int)} non usa la cache. */
  private volatile boolean scanning;
  private Thread worker;

  private ViewSession(Path path, Charset charset, long cacheBytes) {
    this(path, charset, cacheBytes, 0);
  }

  private ViewSession(Path path, Charset charset, long cacheBytes, int fixedLrecl) {
    this.path = path;
    this.preferred = charset;
    this.charset = charset;
    this.cache = new RowCache(cacheBytes);
    this.fixedLrecl = Math.max(0, fixedLrecl);
    this.rawRows = new ByteRows(cacheBytes);
    try {
      this.total = Files.size(path);
    } catch (IOException e) {
      this.total = 0;
    }
  }

  /**
   * Charset effettivo di lettura: quello preferito, tranne che per i byte non
   * validi UTF-8 (un file legacy Latin-1 si legge come ISO-8859-1 invece di
   * fallire). La validazione e' in streaming sul file, mai in un byte[] unico.
   *
   * <p>Nella sessione asincrona questo passo gira sul worker, prima dell'indice:
   * la finestra si apre comunque subito.
   */
  public static Charset resolveCharset(Path path, Charset preferred) {
    if (preferred == null || !StandardCharsets.UTF_8.equals(preferred)) return preferred;
    CharsetDecoder d = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT);
    char[] buf = new char[8192];
    try (Reader r = new InputStreamReader(Files.newInputStream(path), d)) {
      while (r.read(buf) >= 0) { /* drain: il decoder lancia al primo byte non valido */ }
      return preferred;
    } catch (CharacterCodingException e) {
      return StandardCharsets.ISO_8859_1;
    } catch (IOException e) {
      return preferred; // file mancante/illeggibile: l'errore lo riporta l'apertura
    }
  }

  /** Apre in background: torna subito, l'indice si costruisce su un worker. */
  public static ViewSession start(Path path, Charset charset) {
    return start(path, charset, defaultCacheBytes(), false);
  }

  /** Apre costruendo l'indice nel thread chiamante (test, aperti non interattivi). */
  public static ViewSession startSync(Path path, Charset charset) {
    return start(path, charset, defaultCacheBytes(), true);
  }

  /** Come {@link #start(Path, Charset)} ma con un budget di cache esplicito. */
  public static ViewSession start(Path path, Charset charset, long cacheBytes) {
    return start(path, charset, cacheBytes, false);
  }

  /** Come {@link #startSync(Path, Charset)} ma con un budget di cache esplicito. */
  public static ViewSession startSync(Path path, Charset charset, long cacheBytes) {
    return start(path, charset, cacheBytes, true);
  }

  /**
   * Apre un file a <b>record fissi</b> di {@code lrecl} byte ({@code --lrecl}):
   * niente indice, quindi la sessione e' pronta subito (costruzione sincrona).
   * Il charset non passa da {@link #resolveCharset}: e' esplicito, e un file
   * EBCDIC non deve certo "ripiegare" su ISO-8859-1.
   */
  public static ViewSession startFixed(Path path, Charset charset, int lrecl) {
    return startFixed(path, charset, lrecl, defaultCacheBytes());
  }

  /** Come {@link #startFixed(Path, Charset, int)} con un budget di cache esplicito. */
  public static ViewSession startFixed(Path path, Charset charset, int lrecl, long cacheBytes) {
    if (lrecl < 1) throw new IllegalArgumentException("lrecl non positivo: " + lrecl);
    ViewSession s = new ViewSession(path, charset, cacheBytes, lrecl);
    s.build();
    return s;
  }

  /**
   * Sessione gia' pronta su un {@link LineReader} fornito dal chiamante.
   * Serve ai test per simulare un errore di lettura a meta' file: la sessione
   * normale possiede il lettore e non lo espone.
   */
  public static ViewSession startWithReader(Path path, Charset charset, int fixedLrecl,
                                            LineReader reader) {
    if (reader == null) throw new IllegalArgumentException("reader null");
    ViewSession s = new ViewSession(path, charset, defaultCacheBytes(), fixedLrecl);
    s.charset = charset;
    s.reader = reader;
    s.bytesRead = reader.size();
    s.total = reader.size();
    return s;
  }

  static ViewSession start(Path path, Charset charset, long cacheBytes, boolean sync) {
    ViewSession s = new ViewSession(path, charset, cacheBytes);
    if (sync) {
      s.build();
    } else {
      s.worker = new Thread(s::build, "mvsedit-view-index");
      s.worker.setDaemon(true);
      s.worker.start();
    }
    return s;
  }

  /** Budget di cache in byte per l'heap disponibile. */
  public static long defaultCacheBytes() {
    long max = Runtime.getRuntime().maxMemory();
    if (max <= 0) return 16L * 1024 * 1024;
    return Math.max(4L * 1024 * 1024, Math.min(MAX_CACHE_BYTES, max / 16));
  }

  private void build() {
    try {
      if (fixedLrecl > 0) {
        // record fissi: nessuna scansione del file, nessun indice da costruire
        LineReader r = FixedLineReader.open(path, preferred, fixedLrecl);
        if (closed) {
          r.close();
          return;
        }
        charset = preferred;
        reader = r;
        bytesRead = total;
        fire(Listener::ready);
        return;
      }
      // charset effettivo (validazione UTF-8 in streaming) prima dell'indice
      charset = resolveCharset(path, preferred);
      LineReader r = FileLineReader.open(path, charset, this::onProgress);
      if (closed) {
        r.close();
        return;
      }
      reader = r;
      bytesRead = total;
      fire(Listener::ready);
    } catch (Cancelled c) {
      // chiusa durante l'indicizzazione: nessun errore da mostrare
    } catch (Throwable t) {
      failed = true;
      error = t;
      fire(l -> l.failed(t));
    }
  }

  private void onProgress(long read, long size, int lines) {
    if (closed) throw new Cancelled();
    bytesRead = read;
    if (size > 0) total = size;
    for (Listener l : listeners) l.progress(read, total);
  }

  private void fire(java.util.function.Consumer<Listener> call) {
    for (Listener l : listeners) call.accept(l);
  }

  /**
   * Aggiunge un listener e gli consegna subito lo stato corrente (pronto,
   * fallito o avanzamento), cosi' chi arriva dopo non perde l'evento.
   */
  public void addListener(Listener l) {
    if (l == null) return;
    listeners.add(l);
    if (reader != null) l.ready();
    else if (failed) l.failed(error);
    else l.progress(bytesRead, total);
  }

  public Path path() { return path; }
  /** Charset di lettura: il preferito finche' l'indice non e' pronto. */
  public Charset charset() { return charset; }

  /** True finche' l'indice non e' pronto (o e' fallito). */
  public boolean isIndexing() { return reader == null && !failed && !closed; }
  public boolean isReady() { return reader != null; }
  public boolean isFailed() { return failed; }
  public Throwable error() { return error; }

  /**
   * True quando almeno una lettura di riga e' fallita ({@link IOException}).
   * Lo stato non si azzera da solo: chi salva deve rifiutare il file, perche'
   * la riga non leggibile apparirebbe vuota.
   */
  public boolean hasReadFailure() { return readFailure != null; }
  public Throwable readFailure() { return readFailure; }

  /** Annota la prima lettura fallita; le successive non cambiano l'esito. */
  private void noteReadFailure(IOException e) {
    if (readFailure == null) readFailure = e;
  }

  /** Byte di file scanditi finora (per la barra di stato). */
  public long bytesRead() { return bytesRead; }
  public long totalBytes() { return total; }

  /** Percentuale 0..100 dell'indicizzazione. */
  public int percent() {
    if (reader != null || total <= 0) return 100;
    long read = Math.min(bytesRead, total);
    return (int) Math.max(0, Math.min(100, read * 100 / total));
  }

  /** Righe del file (0 finche' l'indice non e' pronto). */
  public int size() {
    LineReader r = reader;
    return r == null ? 0 : r.lineCount();
  }

  /** Lunghezza massima in byte (almeno 1), per il LRECL della VIEW. */
  public int maxLineBytes() {
    LineReader r = reader;
    return r == null ? 0 : r.maxLineBytes();
  }

  /** True per una sessione a record fissi ({@code --lrecl}). */
  public boolean isFixed() { return fixedLrecl > 0; }

  /**
   * Larghezza del record: quella fissata all'apertura ({@code --lrecl}), mai
   * ricalcolata dal contenuto, oppure - per le righe di testo - la riga piu'
   * lunga del file.
   */
  public int lrecl() { return fixedLrecl > 0 ? fixedLrecl : maxLineBytes(); }

  /**
   * Byte di spazio del charset di lettura: e' il padding dei record corti e il
   * byte mostrato dalle righe esadecimali oltre la fine del record.
   */
  public byte spaceByte() {
    int b = spaceByteCache;
    if (b < 0) {
      b = FixedLineReader.spaceByte(charset) & 0xFF;
      spaceByteCache = b;
    }
    return (byte) b;
  }

  /**
   * Il record grezzo {@code row} (solo sessioni a record fissi), padding
   * compreso, oppure null per le righe di testo. Le righe esadecimali leggono
   * questi byte e non il carattere decodificato: in EBCDIC 0x15 e 0x25
   * decodificano entrambi a U+000A e l'encoder ne restituisce uno solo, quindi
   * dal carattere non si torna sempre al byte originale.
   */
  public byte[] rowBytes(int row) {
    if (fixedLrecl <= 0) return null;
    LineReader r = reader;
    if (r == null || row < 0 || row >= r.lineCount()) return null;
    byte[] hit = rawRows.peek(row);
    if (hit != null) return hit;
    byte[] b = readRaw(r, row);
    rawRows.put(row, b);
    return b;
  }

  /**
   * I byte realmente presenti nel record {@code row} (solo sessioni a record
   * fissi), senza il padding sintetico di spazio aggiunto dalla VIEW: l'ultimo
   * record corto restituisce la sua lunghezza vera. Serve al salvataggio
   * dell'EDIT su disco, che copia intatti i record non modificati.
   */
  public byte[] rowRaw(int row) {
    if (fixedLrecl <= 0) return null;
    LineReader r = reader;
    if (r == null || row < 0 || row >= r.lineCount()) return null;
    long start = (long) row * fixedLrecl;
    long len = Math.min(fixedLrecl, Math.max(0, r.size() - start));
    if (len <= 0) return new byte[0];
    try {
      return r.readLinePrefix(row, (int) len);
    } catch (IOException e) {
      noteReadFailure(e);
      return null;
    }
  }

  /**
   * Testo <b>logico</b> di un record fisso: i byte veri decodificati, senza il
   * padding sintetico dell'ultimo record corto e senza i {@code 0x00} finali
   * (uno zero in mezzo resta dato), come {@code Adapters.loadFixedEdit}. Fuori
   * dai record fissi equivale a {@link #text(int)}.
   */
  public String logicalText(int row) {
    if (fixedLrecl <= 0) return text(row);
    byte[] raw = rowRaw(row);
    if (raw == null) return "";
    String s = new String(raw, charset);
    int end = s.length();
    while (end > 0 && s.charAt(end - 1) == '\u0000') end--;
    return s.substring(0, end);
  }

  private byte[] readRaw(LineReader r, int row) {
    if (row < 0 || row >= r.lineCount()) return null;
    try {
      return r.readLinePrefix(row, lrecl());
    } catch (IOException e) {
      noteReadFailure(e);
      return null;
    }
  }

  /**
   * Scansione completa in corso (FIND ALL, EXCLUDE ALL): le righe si leggono
   * senza passare dalla cache. Su un file da milioni di righe popolare la cache
   * LRU riga per riga non serve a niente (nessuna riga viene riletta) e costa un
   * nodo allocato e uno sfollato per riga: la cache dello schermo, intanto,
   * viene svuotata. Fuori dalla scansione la cache resta quella di sempre.
   */
  public void setScan(boolean on) { scanning = on; }
  public boolean isScan() { return scanning; }

  /** Testo della riga, al piu' {@link #MAX_TEXT_BYTES} byte decodificati. */
  public String text(int row) {
    LineReader r = reader;
    if (r == null) return ""; // indicizzazione o sessione chiusa: niente da leggere
    if (scanning) return load(r, row); // scansione: nessuna cache, nessuna copia
    if (fixedLrecl > 0) { // record fisso: il testo si decodifica dai byte veri
      // oltre il tetto il record non si materializza intero: si legge solo la
      // testa (le colonne oltre restano vuote, truncationNote lo dice)
      if (fixedLrecl > MAX_TEXT_BYTES) return load(r, row);
      byte[] b = rowBytes(row);
      return b == null ? "" : new String(b, charset);
    }
    String hit = cache.peek(row);
    if (hit != null) return hit;
    String s = load(r, row);
    cache.put(row, s);
    return s;
  }

  private String load(LineReader r, int row) {
    if (row < 0 || row >= r.lineCount()) return "";
    // il testo di una riga si ferma sempre al tetto della VIEW: vale anche per
    // i record fissi, dove una LRECL enorme (--lrecl) materializzerebbe un
    // record piu' lungo dell'heap. Le colonne oltre il tetto restano vuote e
    // l'apertura lo dice (truncationNote); i byte veri restano in rowBytes.
    try {
      return r.readText(row, MAX_TEXT_BYTES);
    } catch (IOException e) {
      noteReadFailure(e);
      return "";
    }
  }

  // ---- stato di riga (in EDIT vive nella Line, qui e' sparso) ----

  public boolean isExcluded(int row) { synchronized (flagLock) { return excluded.get(row); } }
  public void setExcluded(int row, boolean v) {
    if (row < 0) return;
    synchronized (flagLock) { excluded.set(row, v); }
  }

  /**
   * Last row of the excluded run that contains {@code row} ({@code row} when it
   * is not excluded). {@link BitSet#nextClearBit} walks whole words, so the run
   * is found in O(rows/64) instead of row by row: the paint cost stays
   * independent of how much of a huge file is collapsed into a placeholder.
   */
  public int excludedRunEnd(int row) {
    LineReader r = reader;
    int size = r == null ? 0 : r.lineCount();
    if (row < 0 || row >= size) return row;
    synchronized (flagLock) {
      if (!excluded.get(row)) return row;
      return Math.min(size, excluded.nextClearBit(row)) - 1;
    }
  }

  /** First row of the excluded run that contains {@code row}. */
  public int excludedRunStart(int row) {
    LineReader r = reader;
    int size = r == null ? 0 : r.lineCount();
    if (row < 0 || row >= size) return row;
    synchronized (flagLock) {
      if (!excluded.get(row)) return row;
      return excluded.previousClearBit(row) + 1;
    }
  }

  public boolean isRulerAbove(int row) { synchronized (flagLock) { return rulerAbove.get(row); } }
  public void setRulerAbove(int row, boolean v) {
    if (row < 0) return;
    synchronized (flagLock) { rulerAbove.set(row, v); }
  }

  public boolean isBndsAbove(int row) { synchronized (flagLock) { return bndsAbove.get(row); } }
  public void setBndsAbove(int row, boolean v) {
    if (row < 0) return;
    synchronized (flagLock) { bndsAbove.set(row, v); }
  }

  public boolean isTabsAbove(int row) { synchronized (flagLock) { return tabsAbove.get(row); } }
  public void setTabsAbove(int row, boolean v) {
    if (row < 0) return;
    synchronized (flagLock) { tabsAbove.set(row, v); }
  }

  public boolean isMaskAbove(int row) { synchronized (flagLock) { return maskAbove.get(row); } }
  public void setMaskAbove(int row, boolean v) {
    if (row < 0) return;
    synchronized (flagLock) { maskAbove.set(row, v); }
  }

  public boolean isHex(int row) { synchronized (flagLock) { return hexRows.get(row); } }  public void setHex(int row, boolean v) {
    if (row < 0) return;
    synchronized (flagLock) { hexRows.set(row, v); }
  }

  public String label(int row) { synchronized (flagLock) { return labels.get(row); } }
  public void setLabel(int row, String label) {
    if (row < 0) return;
    synchronized (flagLock) {
      if (label == null || label.isEmpty()) labels.remove(row); else labels.put(row, label);
    }
  }

  /** Quante righe sono escluse (contatore per "N lines excluded"). */
  public int excludedCount() { synchronized (flagLock) { return excluded.cardinality(); } }

  /** Cache delle righe decodificate (statistiche/`clear` per i test). */
  public RowCache cache() { return cache; }

  /**
   * Stima della memoria heap della sessione: i budget delle due cache (righe
   * decodificate e record grezzi). L'indice sparso e' trascurabile (pochi byte
   * per MiB) e i flag di riga sono {@link BitSet}. Usata da
   * {@code Buffer.memoryBytes()} per il budget dei tab.
   */
  public long memoryBytes() { return cache.maxBytes() + (fixedLrecl > 0 ? rawRows.maxBytes : 0); }

  @Override public void close() {
    closed = true;
    Thread t = worker;
    if (t != null) t.interrupt();
    LineReader r = reader;
    reader = null;
    if (r != null) {
      try { r.close(); } catch (IOException ignored) { /* best effort */ }
    }
    synchronized (flagLock) {
      labels.clear();
      excluded.clear();
      rulerAbove.clear();
      bndsAbove.clear();
      hexRows.clear();
    }
    cache.clear();
    rawRows.clear();
  }

  /** Elenco testuale per i messaggi ("1.234 righe"). */
  public List<String> describe() {
    List<String> out = new ArrayList<>();
    out.add(path.getFileName() == null ? path.toString() : path.getFileName().toString());
    out.add(size() + " lines");
    return out;
  }

  @Override public String toString() {
    return "ViewSession[" + path + " " + size() + " righe"
        + (fixedLrecl > 0 ? " fixed " + fixedLrecl : "")
        + (isIndexing() ? " indexing" : "") + "]";
  }

  /**
   * LRU dei record grezzi (solo sessioni a record fissi), con budget in byte
   * come {@link RowCache}: le righe esadecimali e il testo leggono da qui,
   * quindi una pagina di record costa una lettura, non una per riga.
   */
  private static final class ByteRows {
    private static final int OVERHEAD = 16; // header dell'array + chiave stimata
    private final long maxBytes;
    private final java.util.LinkedHashMap<Integer, byte[]> map =
        new java.util.LinkedHashMap<>(64, 0.75f, true);
    private long bytes;

    ByteRows(long maxBytes) { this.maxBytes = Math.max(0, maxBytes); }

    byte[] peek(int row) { return map.get(row); }

    void put(int row, byte[] b) {
      if (b == null) { remove(row); return; }
      long cost = b.length + OVERHEAD;
      if (cost > maxBytes) { remove(row); return; } // non svuota la cache per una riga
      byte[] old = map.put(row, b);
      if (old != null) bytes -= old.length + OVERHEAD;
      bytes += cost;
      java.util.Iterator<java.util.Map.Entry<Integer, byte[]>> it = map.entrySet().iterator();
      while (bytes > maxBytes && it.hasNext()) {
        java.util.Map.Entry<Integer, byte[]> e = it.next();
        bytes -= e.getValue().length + OVERHEAD;
        it.remove();
      }
    }

    void remove(int row) {
      byte[] old = map.remove(row);
      if (old != null) bytes -= old.length + OVERHEAD;
    }

    void clear() {
      map.clear();
      bytes = 0;
    }
  }
}
