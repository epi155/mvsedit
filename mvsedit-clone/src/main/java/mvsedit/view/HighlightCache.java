package mvsedit.view;

import mvsedit.highlight.*;
import mvsedit.model.Buffer;

import java.util.*;

/**
 * Cache delle righe lessate, con lo stato dell'highlighter che segue ognuna di
 * esse.
 *
 * <p>Lo stato (un commento aperto su una riga sopra, per esempio) si porta
 * dalla riga 0: dipingere una finestra in mezzo a un file da 100k righe
 * ri-lessava ogni riga sopra di essa (24 ms per repaint, a ogni tasto). La
 * cache tiene lo stato dopo ogni riga lessata, quindi un repaint lessa solo le
 * righe che mostra.
 *
 * <p>Due politiche, perche' EDIT e VIEW hanno un modello di memoria diverso:
 *
 * <ul>
 *   <li><b>EDIT</b>: il file e' gia' tutto in memoria ({@code Line}), quindi la
 *       cache e' un <i>prefisso</i> (riga 0..ultima lessata) e il confronto per
 *       identita' del testo (immutabile in {@code Line}) individua la prima
 *       riga cambiata, che tronca la cache: una riga modificata cambia lo stato
 *       di tutte quelle sotto.</li>
 *   <li><b>VIEW</b> ({@code --lrecl} e file grandi): il file <b>non</b> e' in
 *       memoria e le righe si leggono su richiesta, quindi la cache deve essere
 *       <b>limitata</b>: una finestra scorrevole di {@link #VIEW_WINDOW} stati
 *       intorno a quella dipinta piu' dei <i>checkpoint</i> sparsi (uno ogni
 *       {@link #CHECKPOINT_STEP} righe). La memoria non dipende ne' dalla
 *       dimensione del file ne' da quanto si e' scrollato: il testo letto non
 *       viene mai trattenuto (in VIEW e' immutabile e non va confrontato). Un
 *       salto in una zona mai vista riparte dal checkpoint piu' vicino, e se
 *       questo e' troppo lontano da uno stato neutro: cosi' un {@code LOCATE}
 *       lontano non rilegge il file dall'inizio.</li>
 * </ul>
 *
 * <p>Puro e testabile headless.
 */
public final class HighlightCache {
  /** Righe di stato tenute intorno alla finestra dipinta in VIEW. */
  public static final int VIEW_WINDOW = 4096;
  /** Righe fra due checkpoint di stato in VIEW. */
  public static final int CHECKPOINT_STEP = 1024;
  /** Tetto ai checkpoint: oltre, vengono diradati e il passo raddoppia. */
  public static final int MAX_CHECKPOINTS = 32768;
  /**
   * Righe ri-lessate al massimo per raggiungere il checkpoint piu' vicino in
   * VIEW. Oltre (salto in una zona mai letta) la finestra parte da uno stato
   * neutro: nessuna lettura del file dall'inizio, nessun blocco del paint.
   */
  public static final int MAX_RESUME = 20000;

  private Language language;   // the language the cached state belongs to
  private Highlighter highlighter;

  // --- EDIT: prefisso 0..size-1 (il file e' in memoria comunque) ---
  private String[] lexed;      // the text lexed for each line
  private BlockState[] after;  // the state AFTER each line
  private int size;            // the number of valid entries (0..size-1)

  // --- VIEW: finestra scorrevole + checkpoint (memoria limitata) ---
  /** Stato DOPO la riga {@code winBase + k}: lo stato all'inizio della riga
   *  successiva (le istanze sono condivise quando lo stato non cambia). */
  private final BlockState[] winAfter;
  private int winBase;         // prima riga coperta dalla finestra
  private int winSize;         // righe coperte: [winBase, winBase+winSize)
  private BlockState winBefore; // stato all'inizio della riga winBase
  private final TreeMap<Integer, BlockState> checkpoints = new TreeMap<>();
  private int checkpointStep;
  private int viewRows = -1;   // righe del buffer dell'ultimo paint in VIEW
  private boolean viewMode;    // l'ultima chiamata era su una VIEW
  /** Testo dell'EDIT su disco a cui appartiene la finestra (0 = non disco). */
  private long diskGen = -1;
  private int lastLexed;       // righe lessate nell'ultima chiamata (test/diagnosi)
  private final int window;          // righe di finestra
  private final int baseStep;        // passo iniziale dei checkpoint
  private final int maxResume;       // righe ri-lessate al massimo per un recupero
  private final int maxCheckpoints;  // tetto ai checkpoint

  public HighlightCache() {
    this(VIEW_WINDOW, CHECKPOINT_STEP, MAX_CHECKPOINTS, MAX_RESUME);
  }

  /** Solo per i test: stessi algoritmi, limiti rimpiccioliti (finestra,
   *  passo dei checkpoint, tetto, recupero massimo). */
  HighlightCache(int window, int checkpointStep, int maxCheckpoints, int maxResume) {
    this.window = Math.max(2, window);
    this.baseStep = Math.max(1, checkpointStep);
    this.maxCheckpoints = Math.max(2, maxCheckpoints);
    this.maxResume = Math.max(0, maxResume);
    this.winAfter = new BlockState[this.window];
    clear();
  }

  /** Forget everything (new file, new language). */
  public void clear() {
    language = null;
    highlighter = null;
    lexed = new String[0];
    after = new BlockState[0];
    size = 0;
    forgetView();
    viewMode = false;
    diskGen = -1;
    lastLexed = 0;
  }

  private void forgetView() {
    Arrays.fill(winAfter, null);
    winBase = 0;
    winSize = 0;
    winBefore = null;
    checkpoints.clear();
    checkpointStep = baseStep;
    viewRows = -1;
  }

  /** Righe di stato attualmente tenute: prefisso in EDIT, finestra in VIEW. */
  public int cachedRows() { return viewMode ? winSize : size; }

  /** Righe lessate nell'ultima chiamata a {@link #tokens}. */
  public int lastLexed() { return lastLexed; }

  /** Checkpoint di stato tenuti in VIEW (limitati da {@link #MAX_CHECKPOINTS}). */
  public int checkpointCount() { return checkpoints.size(); }

  /**
   * The tokens of the wanted rows.
   *
   * @param buf  the buffer to lex
   * @param lang the language (NONE/AUTO mean "no highlighting")
   * @param need the buffer rows whose tokens are wanted (the visible data rows)
   * @param last the last row to carry the state to (the last wanted row)
   */
  public Map<Integer, List<Token>> tokens(Buffer buf, Language lang, Set<Integer> need, int last) {
    return tokens(buf, lang, need, last, null);
  }

  /**
   * Come {@link #tokens(Buffer, Language, Set, int)} ma con una sorgente di
   * testo esplicita: il paint la usa per leggere una sola volta la riga
   * dipinta (un EDIT su disco la decifra dal journal) invece di rileggerla
   * dopo l'highlighting. La sorgente viene chiamata solo per le righe che
   * servono; nessun testo fuori dalla finestra viene trattenuto.
   *
   * @param textOf testo della riga, oppure null per {@code buf.text}
   */
  public Map<Integer, List<Token>> tokens(Buffer buf, Language lang, Set<Integer> need, int last,
                                          java.util.function.IntFunction<String> textOf) {
    Map<Integer, List<Token>> out = new HashMap<>();
    if (buf == null || lang == null || lang == Language.NONE || lang == Language.AUTO) return out;
    if (need == null || need.isEmpty()) return out;
    java.util.function.IntFunction<String> text = textOf == null ? buf::text : textOf;
    if (language != lang) clear();              // the state belongs to the lexer
    language = lang;
    highlighter = Highlighters.forLanguage(lang);
    int bufSize = buf.size();
    int first = Integer.MAX_VALUE;
    for (Integer i : need) if (i != null && i < first) first = i;
    if (first > last || first >= bufSize) return out;
    int to = Math.min(last, bufSize - 1);
    lastLexed = 0;
    if (buf.isDiskEdit()) {
      // EDIT su disco: il testo cambia ma non e' tutto in memoria: stessa
      // finestra limitata della VIEW, invalidata a ogni modifica
      long gen = buf.textGeneration();
      if (gen != diskGen) { forgetView(); diskGen = gen; }
      viewMode = true;
    } else {
      viewMode = !buf.isEdit();
    }
    if (viewMode) {
      // in VIEW il testo non cambia (sola lettura): non c'e' niente da
      // invalidare. Se cambia il numero di righe la sessione e' un'altra.
      if (bufSize != viewRows) { forgetView(); viewRows = bufSize; }
      tokensView(need, first, to, out, text);
    } else {
      tokensEdit(buf, need, first, to, bufSize, out, text);
    }
    return out;
  }

  // ---------------------------------------------------------------------
  // EDIT: prefisso, il testo e' immutabile e si confronta per identita'
  // ---------------------------------------------------------------------
  private void tokensEdit(Buffer buf, Set<Integer> need, int first, int last,
      int bufSize, Map<Integer, List<Token>> out,
      java.util.function.IntFunction<String> textOf) {
    if (size > bufSize) size = bufSize;         // the buffer shrank
    ensure(bufSize);
    // 1. the first changed line truncates the cache: the state after it changed
    for (int i = 0; i < first && i < size; i++) {
      if (lexed[i] != buf.text(i)) { size = i; break; }
    }
    // 2. resume with the cached state (or from the end of the cache)
    int start = Math.min(first, size);
    BlockState work = start > 0 ? after[start - 1].copy() : new BlockState();
    for (int i = start; i <= last && i < bufSize; i++) {
      String text = textOf.apply(i);
      List<Token> toks = highlighter.tokens(text, work);
      lexed[i] = text;
      BlockState prev = i > 0 ? after[i - 1] : null;
      // an unchanged state shares the instance: the memory follows the changes,
      // not the number of lines
      after[i] = (prev != null && prev.sameAs(work)) ? prev : work.copy();
      if (need.contains(i)) out.put(i, toks);
      if (i + 1 > size) size = i + 1;
      lastLexed++;
    }
  }

  private void ensure(int n) {
    if (lexed.length >= n) return;
    // a little slack, so growing the buffer does not reallocate every time
    int cap = Math.max(16, n + (n >> 3) + 16);
    lexed = Arrays.copyOf(lexed, cap);
    after = Arrays.copyOf(after, cap);
  }

  // ---------------------------------------------------------------------
  // VIEW: finestra limitata + checkpoint sparsi
  // ---------------------------------------------------------------------
  private void tokensView(Set<Integer> need, int first, int last,
      Map<Integer, List<Token>> out, java.util.function.IntFunction<String> textOf) {
    int start;
    BlockState work;
    boolean exact;   // lo stato di partenza e' quello vero del file
    BlockState cached = winStart(first);
    if (cached != null) {
      start = first;
      work = cached.copy();
      exact = true;
      // la finestra si tronca alla riga voluta: gli stati SOPRA restano (sono
      // quelli che servono allo scroll all'indietro) e si ri-lessa solo il
      // visibile, senza tornare a un checkpoint
      winSize = Math.max(0, first - winBase);
    } else {
      Integer key = checkpoints.floorKey(first);
      int from = key == null ? 0 : key;
      if (first - from <= maxResume) {
        // si riparte dal checkpoint: le righe fino al visibile restano in
        // finestra, cosi' i page-up successivi non rifanno il lavoro
        start = from;
        work = key == null ? new BlockState() : checkpoints.get(key).copy();
        exact = true;
      } else {
        // salto in una zona mai letta: si riparte dallo stato neutro invece di
        // rileggere (e ri-lessare) tutto il file fino alla riga voluta
        start = first;
        work = new BlockState();
        exact = false;
      }
      winBase = start;
      winSize = 0;
      winBefore = work.copy();
    }
    BlockState prev = winSize > 0 ? winAfter[winSize - 1] : winBefore;
    for (int i = start; i <= last; i++) {
      // il checkpoint i-esimo e' lo stato ALL'INIZIO della riga i
      if (exact && i > 0 && i % checkpointStep == 0) putCheckpoint(i, work.copy());
      String text = textOf.apply(i);
      List<Token> toks = highlighter.tokens(text, work);
      if (need.contains(i)) out.put(i, toks);
      BlockState afterI = prev.sameAs(work) ? prev : work.copy();
      appendWin(afterI);
      prev = afterI;
      lastLexed++;
    }
  }

  /** Stato all'inizio di {@code row}, se la finestra lo copre (anche la riga
   *  subito dopo l'ultima), altrimenti null. */
  private BlockState winStart(int row) {
    if (winSize == 0 || row < winBase || row > winBase + winSize) return null;
    if (row == winBase) return winBefore;
    return winAfter[row - winBase - 1];
  }

  /** Aggiunge lo stato dopo la riga {@code winBase+winSize} (contiguo). */
  private void appendWin(BlockState afterRow) {
    if (winSize == winAfter.length) {
      // piena: si buttano le righe piu' vecchie (meta' finestra)
      int keep = winAfter.length / 2;
      BlockState beforeNewBase = winAfter[winSize - keep - 1]; // stato all'inizio di winBase+keep
      System.arraycopy(winAfter, winSize - keep, winAfter, 0, keep);
      Arrays.fill(winAfter, keep, winAfter.length, null);
      winBase += winSize - keep;
      winBefore = beforeNewBase;
      winSize = keep;
    }
    winAfter[winSize++] = afterRow;
  }

  private void putCheckpoint(int row, BlockState state) {
    checkpoints.put(row, state);
    while (checkpoints.size() > maxCheckpoints) {
      // dirada i checkpoint (tiene i multipli del nuovo passo) e raddoppia il passo
      int step = checkpointStep * 2;
      checkpoints.keySet().removeIf(r -> r % step != 0);
      checkpointStep = step;
    }
  }
}
