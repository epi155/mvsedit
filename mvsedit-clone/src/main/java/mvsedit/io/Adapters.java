package mvsedit.io;

import mvsedit.charset.CharsetSelection;
import mvsedit.io.disk.DiskEditSession;
import mvsedit.io.view.OpenPolicy;
import mvsedit.io.view.ViewSession;
import mvsedit.model.Buffer;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Loads text files: one record per line, the record width (LRECL) is the
 *  length of the longest line. The charset is the one set in Settings >
 *  Charset File, with a fallback to ISO-8859-1 for bytes that are not valid
 *  UTF-8. */
public class Adapters {
  public static Buffer load(Path p) throws IOException {
    return load(p, CharsetSelection.fileCharset());
  }

  /** Same, with an explicit preferred charset (tests / callers that already know it). */
  public static Buffer load(Path p, Charset preferred) throws IOException {
    return load(p, preferred, false);
  }

  /**
   * Apre un file decidendo EDIT o VIEW con {@link OpenPolicy}: sotto la soglia
   * di memoria stimata resta un buffer in memoria (modificabile); sopra si apre
   * in VIEW, leggendo il file a accesso casuale. Se anche l'apertura in EDIT
   * finisce la memoria, si riprova in VIEW invece di propagare l'errore.
   *
   * <p>L'indice della VIEW viene costruito nel thread chiamante: per la GUI
   * (finestra che si apre subito) c'e' {@link #loadAsync}.
   */
  public static Buffer load(Path p, Charset preferred, boolean forceView) throws IOException {
    return open(p, preferred, forceView, false, 0, ViewSession.defaultCacheBytes());
  }

  /** Come {@link #load(Path, Charset, boolean)} ma con l'indice in background. */
  public static Buffer loadAsync(Path p, boolean forceView) throws IOException {
    return open(p, CharsetSelection.fileCharset(), forceView, true, 0,
        ViewSession.defaultCacheBytes());
  }

  /**
   * Apre un file a <b>record fissi</b> di {@code lrecl} byte in VIEW
   * ({@code --lrecl}): la spezzatura e' per passo byte, non per terminatore di
   * riga, quindi un charset EBCDIC (non ASCII-compatibile) va bene. Non c'e'
   * indice e la sessione e' pronta subito, anche su file enormi.
   *
   * @param charset charset single-byte di decodifica (ISO-8859-1 se null)
   * @param lrecl   lunghezza del record in byte (&gt; 0)
   */
  public static Buffer loadFixed(Path p, Charset charset, int lrecl) throws IOException {
    return loadFixed(p, charset, lrecl, ViewSession.defaultCacheBytes());
  }

  /** Come {@link #loadFixed(Path, Charset, int)} con un budget di cache esplicito. */
  public static Buffer loadFixed(Path p, Charset charset, int lrecl, long cacheBytes)
      throws IOException {
    Charset use = charset == null ? StandardCharsets.ISO_8859_1 : charset;
    String name = p.getFileName() == null ? p.toString() : p.getFileName().toString();
    Buffer b = Buffer.view(ViewSession.startFixed(p, use, lrecl, cacheBytes), name);
    b.setReadCharset(use.name());
    b.setOpenNote("FIXED record " + lrecl + " byte, " + use.name());
    return b;
  }

  /**
   * Apre un file a <b>record fissi</b> in <b>EDIT</b> ({@code --lrecl} con un
   * charset biunivoco): ogni record e' {@code lrecl} byte decodificati con il
   * charset effettivo; il testo in memoria e' logico, senza padding (gli
   * eventuali {@code 0x00} finali vengono tolti, uno in mezzo resta dato).
   * L'ultimo record puo' essere corto e resta corto in memoria; il padding a
   * LRECL lo rimette solo il salvataggio.
   *
   * <p>La lettura e' sincrona, come l'EDIT testuale: nessun indice, nessun
   * worker. Un file vuoto produce zero record.
   */
  public static Buffer loadFixedEdit(Path p, Charset charset, int lrecl) throws IOException {
    Charset use = charset == null ? StandardCharsets.ISO_8859_1 : charset;
    if (lrecl < 1) throw new IllegalArgumentException("lrecl non positivo: " + lrecl);
    if (use.newEncoder().maxBytesPerChar() > 1.0f)
      throw new IllegalArgumentException("charset non single-byte: " + use.name());
    String name = p.getFileName() == null ? p.toString() : p.getFileName().toString();
    Buffer b = new Buffer();
    b.setDatasetName(name);
    b.setFixedLrecl(lrecl);
    b.setReadCharset(use.name());
    b.getProfile().leftBound = 1;
    b.getProfile().rightBound = lrecl;
    try (java.io.InputStream in = Files.newInputStream(p)) {
      byte[] rec = new byte[lrecl];
      while (true) {
        int got = 0;
        while (got < lrecl) {
          int r = in.read(rec, got, lrecl - got);
          if (r < 0) break;
          got += r;
        }
        if (got == 0) break;
        String text = new String(rec, 0, got, use);
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == '\u0000') end--;
        b.getLines().add(new mvsedit.model.Line(text.substring(0, end)));
        if (got < lrecl) break;
      }
    }
    b.setDirty(false);
    return b;
  }

  /** Come {@link #loadAsync(Path, boolean)} ma con il charset di lettura esplicito. */
  public static Buffer loadAsync(Path p, Charset preferred, boolean forceView) throws IOException {
    return open(p, preferred, forceView, true, 0, ViewSession.defaultCacheBytes());
  }

  /**
   * Apre con l'indice in background togliendo dal budget EDIT la memoria gia'
   * occupata dagli altri tab ({@code usedBytes}) e usando {@code cacheBytes}
   * per la cache della VIEW (il controller la divide fra i tab aperti).
   */
  public static Buffer loadAsync(Path p, Charset preferred, boolean forceView,
                                 long usedBytes, long cacheBytes) throws IOException {
    Charset use = preferred == null ? CharsetSelection.fileCharset() : preferred;
    return open(p, use, forceView, true, usedBytes, cacheBytes);
  }

  /**
   * Apre un file <b>in EDIT su disco</b> (piece table + journal nella cartella
   * di swap): il file originale resta intatto e in memoria sta solo il testo
   * modificato. L'indice si costruisce in background come per la VIEW; il
   * buffer e' modificabile ({@link Buffer#isDiskEdit()}).
   *
   * @param swapDir    cartella del journal
   * @param journalCap byte massimi del journal (oltre, il testo resta in memoria)
   */
  public static Buffer loadDiskEdit(Path p, Charset preferred, Path swapDir, long journalCap)
      throws IOException {
    Charset use = preferred == null ? CharsetSelection.fileCharset() : preferred;
    String name = p.getFileName() == null ? p.toString() : p.getFileName().toString();
    DiskEditSession session = DiskEditSession.open(p, use, swapDir, journalCap);
    Buffer b = Buffer.disk(session, name);
    b.setOpenNote("EDIT on disk: FIND, CHANGE and SAVE are slower");
    b.setDirty(false);
    return b;
  }

  /**
   * Apre in <b>EDIT su disco</b> un file a record fissi ({@code --lrecl} con un
   * charset biunivoco): la lettura e' a record ({@link DiskEditSession#openFixed}),
   * il testo delle righe e' logico e il salvataggio riscrive record di LRECL
   * byte. Il file originale resta intatto.
   */
  public static Buffer loadDiskEditFixed(Path p, Charset preferred, int lrecl, Path swapDir,
                                         long journalCap) throws IOException {
    Charset use = preferred == null ? CharsetSelection.fileCharset() : preferred;
    String name = p.getFileName() == null ? p.toString() : p.getFileName().toString();
    DiskEditSession session = DiskEditSession.openFixed(p, use, lrecl, swapDir, journalCap);
    Buffer b = Buffer.disk(session, name);
    b.setOpenNote("EDIT on disk: FIXED " + lrecl
        + " - FIND, CHANGE and SAVE are slower");
    b.setDirty(false);
    return b;
  }

  private static Buffer open(Path p, Charset preferred, boolean forceView, boolean async,
                             long usedBytes, long cacheBytes) throws IOException {
    String name = p.getFileName() == null ? p.toString() : p.getFileName().toString();
    if (!forceView) {
      OpenPolicy.Decision d = OpenPolicy.decideFor(p, Runtime.getRuntime().maxMemory(),
          usedBytes);
      if (d.mode == OpenPolicy.Mode.EDIT) {
        Charset use = resolveCharset(p, preferred);
        try {
          return fromLines(Files.readAllLines(p, use), use, name);
        } catch (OutOfMemoryError oom) {
          // il file non ci sta davvero: si riapre in VIEW, senza perdere l'apertura
          return viewBuffer(p, preferred, name, "Opened in VIEW: out of memory", async,
              cacheBytes);
        }
      }
      return viewBuffer(p, preferred, name, "Opened in VIEW: file too large for EDIT", async,
          cacheBytes);
    }
    return viewBuffer(p, preferred, name, "", async, cacheBytes);
  }

  private static Buffer viewBuffer(Path p, Charset preferred, String name, String note,
                                   boolean async, long cacheBytes) {
    // il charset effettivo (validazione UTF-8) lo risolve la sessione: nella
    // variante asincrona gira sul worker, cosi' la finestra si apre subito
    ViewSession session = async
        ? ViewSession.start(p, preferred, cacheBytes)
        : ViewSession.startSync(p, preferred, cacheBytes);
    Buffer b = Buffer.view(session, name);
    b.setOpenNote(note);
    return b;
  }

  /**
   * Load from bytes already in memory (a file read once, or a resource).
   */
  public static Buffer loadBytes(byte[] data, Charset preferred, String name) throws IOException {
    Charset use = resolveCharset(data, preferred);
    return fromLines(linesOf(data, use), use, name);
  }

  /** The shared decision: every file is plain text, one record per line. */
  private static Buffer fromLines(List<String> raw, Charset use, String name) {
    return new FreeTextAdapter(use).loadLines(raw, name);
  }

  /**
   * Encoding actually used to read p: the preferred one, except that bytes which are
   * not valid UTF-8 fall back to ISO-8859-1 - a legacy Latin-1 file then reads
   * correctly instead of failing (an unreadable file used to become an empty buffer).
   * The caller tags the buffer with it (Buffer.getReadCharset), so the status bar can
   * show the mismatch with the menu setting.
   */
  public static Charset resolveCharset(Path p, Charset preferred) {
    // Validazione in streaming: il file non viene mai letto tutto in memoria
    // solo per decidere il charset (su un file da 1 GB erano 1 GB di byte[]).
    // Vive in ViewSession: li' gira anche sul worker della sessione VIEW.
    return ViewSession.resolveCharset(p, preferred);
  }

  /** Same fallback decision on bytes already in memory. */
  public static Charset resolveCharset(byte[] raw, Charset preferred) {
    if (preferred == null || !StandardCharsets.UTF_8.equals(preferred)) return preferred;
    try {
      CharsetDecoder d = StandardCharsets.UTF_8.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT);
      d.decode(ByteBuffer.wrap(raw)); // throws when the content is not valid UTF-8
      return preferred;
    } catch (CharacterCodingException e) {
      return StandardCharsets.ISO_8859_1;
    }
  }

  /** Split like Files.readAllLines (\n, \r\n and lone \r), without touching the disk again. */
  private static List<String> linesOf(byte[] data, Charset cs) throws IOException {
    try (BufferedReader r = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(data), cs))) {
      List<String> out = new ArrayList<>();
      String line;
      while ((line = r.readLine()) != null) out.add(line);
      return out;
    }
  }
}
