package mvsedit.io.view;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Decide se un file va aperto in EDIT (tutto in memoria, con undo) o in VIEW
 * (lettura a accesso casuale). Regola concordata:
 *
 * <pre>
 *   stimato = 1.2 * dimensione + 1800 * righe_stimate + 64 MiB
 *   disponibile = 55% dell'heap massimo - memoria stimata degli ALTRI tab
 *   EDIT se stimato &lt;= disponibile  E  dimensione &lt;= 256 MiB
 * </pre>
 *
 * <p>Con i tab la frazione dell'heap non e' piu' per singolo file: ogni nuovo
 * EDIT deve stare nel 55% <b>complessivo</b>, tolta la memoria gia' occupata
 * dai buffer aperti (EDIT in memoria, cache delle VIEW, testo degli EDIT su
 * disco). Senza questo termine due file da 55% dell'heap verrebbero entrambi
 * accettati e il secondo manderebbe la JVM in OutOfMemory. La memoria dei tab
 * si stima con {@code Buffer.memoryBytes()} e viene passata dal controller
 * (0 per il primo file, aperto prima che la finestra esista).
 *
 * Il termine per riga copre la lista di {@code Line} (testo, terminatore,
 * overhead per riga); quello per byte copre testo e overhead. L'undo non entra
 * piu' nella formula: e' un log a delta (solo il testo modificato, budget
 * 64 MiB), non piu' 50 copie dell'intero buffer. Le righe
 * stimate vengono da un campione dei primi 256 KB: file larghi (10.000-20.000
 * byte per record) restano in EDIT molto più a lungo di un file stretto della
 * stessa dimensione, che è esattamente il comportamento voluto.
 *
 * <p>Puro e headless-testabile: nessun accesso all'heap reale se non quello
 * passato dal chiamante. Quando la decisione e' VIEW, l'apertura puo' ancora
 * offrire l'<b>EDIT su disco</b> ({@code mvsedit.io.disk}), che non entra in
 * questa formula: lo spazio richiesto e' valutato da {@code DiskSpace} e la
 * scelta a tre esiti e' in {@code mvsedit.control.OpenPrompt}.
 */
public final class OpenPolicy {
  /** Oltre questa dimensione si apre sempre in VIEW, qualunque sia l'heap. */
  public static final long MAX_EDIT_BYTES = 256L * 1024 * 1024;
  /** Frazione dell'heap massimo che l'EDIT può occupare. */
  public static final double EDIT_HEAP_FRACTION = 0.55;
  /** Byte stimati per riga: testo, terminatore e overhead della {@code Line}. */
  public static final long BYTES_PER_LINE = 1800;
  /** Overhead fisso (indice, cache, JVM, altro). */
  public static final long OVERHEAD_BYTES = 64L * 1024 * 1024;
  /** Margine di sicurezza sul testo. */
  public static final double TEXT_SAFETY = 1.2;
  /** Byte di campione per stimare le righe. */
  public static final int SAMPLE_BYTES = 256 * 1024;

  public enum Mode {
    EDIT("EDIT"), VIEW("VIEW");
    public final String label;
    Mode(String label) { this.label = label; }
  }

  private OpenPolicy() {}

  /** Stima delle righe di un file da dimensione, byte e righe del campione. */
  public static long estimatedLines(long size, long sampleBytes, long sampleLines) {
    if (size <= 0) return 0;
    if (sampleBytes <= 0 || sampleLines <= 0) return 1;
    long est = (long) Math.ceil(size * (double) sampleLines / sampleBytes);
    return Math.max(1, est);
  }

  /** Memoria stimata per aprire in EDIT (formula sopra). */
  public static long requiredBytes(long size, long estimatedLines) {
    double est = TEXT_SAFETY * Math.max(0, size)
        + (double) BYTES_PER_LINE * Math.max(0, estimatedLines)
        + OVERHEAD_BYTES;
    return est >= Long.MAX_VALUE ? Long.MAX_VALUE : (long) Math.ceil(est);
  }

  /** EDIT o VIEW secondo la regola; {@code maxHeap} da {@code Runtime.maxMemory()}. */
  public static Mode decide(long size, long estimatedLines, long maxHeap) {
    return decide(size, estimatedLines, maxHeap, 0);
  }

  /**
   * Come {@link #decide(long, long, long)} togliendo dal budget la memoria
   * gia' occupata dagli altri tab aperti ({@code usedBytes},
   * {@code Buffer.memoryBytes()}).
   */
  public static Mode decide(long size, long estimatedLines, long maxHeap, long usedBytes) {
    if (size > MAX_EDIT_BYTES) return Mode.VIEW;
    return requiredBytes(size, estimatedLines) <= editBudget(maxHeap, usedBytes)
        ? Mode.EDIT : Mode.VIEW;
  }

  /** Byte ancora disponibili per un EDIT in memoria, tolti gli altri tab. */
  public static long editBudget(long maxHeap, long usedBytes) {
    if (maxHeap <= 0) return 0;
    long total = (long) (maxHeap * EDIT_HEAP_FRACTION);
    return Math.max(0, total - Math.max(0, usedBytes));
  }

  /**
   * Budget di cache di una nuova VIEW quando nella finestra ci sono
   * {@code openTabs} tab: il totale resta circa {@code min(64 MiB, heap/16)},
   * diviso fra i tab (minimo 4 MiB). Le sessioni gia' aperte non vengono
   * ridimensionate; il conto evita che dieci VIEW mettano in cache 64 MiB
   * ciascuna.
   */
  public static long viewCacheBytes(long maxHeap, int openTabs) {
    long base = maxHeap <= 0 ? 16L * 1024 * 1024
        : Math.max(4L * 1024 * 1024,
            Math.min(64L * 1024 * 1024, maxHeap / 16));
    int n = Math.max(1, openTabs);
    return Math.max(4L * 1024 * 1024, base / n);
  }

  /** Campione dei primi byte del file (per la stima delle righe). */
  public static final class Sample {
    public final long fileSize;
    public final int bytes;
    public final int lines;

    Sample(long fileSize, int bytes, int lines) {
      this.fileSize = fileSize;
      this.bytes = bytes;
      this.lines = lines;
    }

    public long estimatedLines() { return OpenPolicy.estimatedLines(fileSize, bytes, lines); }
  }

  /** Legge fino a {@code maxBytes} byte e conta i terminatori (CRLF = uno). */
  public static Sample sample(Path file, int maxBytes) throws IOException {
    try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
      long size = ch.size();
      int n = (int) Math.min(size, Math.max(1, maxBytes));
      byte[] b = new byte[n];
      ByteBuffer bb = ByteBuffer.wrap(b);
      int got = 0;
      while (got < n) {
        int r = ch.read(bb, got);
        if (r < 0 || r == 0) break;
        got += r;
      }
      int lines = 0;
      for (int i = 0; i < got; i++) {
        byte x = b[i];
        if (x == '\n') lines++;
        else if (x == '\r') {
          if (i + 1 < got && b[i + 1] == '\n') continue; // CRLF: conta il LF
          lines++;
        }
      }
      return new Sample(size, got, lines);
    }
  }

  /** Decisione completa (usata dalla VIEW per il messaggio e i test). */
  public static final class Decision {
    public final Mode mode;
    public final long fileSize;
    public final long estimatedLines;
    public final long requiredBytes;
    public final long maxHeap;

    Decision(Mode mode, long fileSize, long estimatedLines, long requiredBytes, long maxHeap) {
      this.mode = mode;
      this.fileSize = fileSize;
      this.estimatedLines = estimatedLines;
      this.requiredBytes = requiredBytes;
      this.maxHeap = maxHeap;
    }
  }

  public static Decision decideFor(Path file, long maxHeap) throws IOException {
    return decideFor(file, maxHeap, 0);
  }

  /** Come {@link #decideFor(Path, long)} con la memoria gia' usata dai tab. */
  public static Decision decideFor(Path file, long maxHeap, long usedBytes) throws IOException {
    Sample s = sample(file, SAMPLE_BYTES);
    long lines = s.estimatedLines();
    long req = requiredBytes(s.fileSize, lines);
    return new Decision(decide(s.fileSize, lines, maxHeap, usedBytes),
        s.fileSize, lines, req, maxHeap);
  }

  /**
   * Decisione EDIT/VIEW per un file a <b>record fissi</b>: le righe sono
   * esattamente {@code ceil(size / lrecl)} (zero per un file vuoto), quindi
   * non serve alcun campione. Il costo per riga include l'undo, come nel
   * percorso testuale.
   */
  public static Decision decideFixed(long size, int lrecl, long maxHeap) {
    return decideFixed(size, lrecl, maxHeap, 0);
  }

  /** Come {@link #decideFixed(long, int, long)} con la memoria gia' usata. */
  public static Decision decideFixed(long size, int lrecl, long maxHeap, long usedBytes) {
    long lines = size <= 0 || lrecl <= 0 ? 0 : (size + lrecl - 1) / lrecl;
    long req = requiredBytes(size, lines);
    return new Decision(decide(size, lines, maxHeap, usedBytes), size, lines, req, maxHeap);
  }

  /** Come {@link #decideFixed(long, int, long)} ma legge la dimensione dal file. */
  public static Decision decideFixedFor(Path file, int lrecl, long maxHeap) throws IOException {
    return decideFixed(Files.size(file), lrecl, maxHeap);
  }

  /** Come {@link #decideFixedFor(Path, int, long)} con la memoria gia' usata. */
  public static Decision decideFixedFor(Path file, int lrecl, long maxHeap, long usedBytes)
      throws IOException {
    return decideFixed(Files.size(file), lrecl, maxHeap, usedBytes);
  }
}
