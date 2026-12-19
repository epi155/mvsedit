package mvsedit.control;

import mvsedit.charset.CharsetContext;
import mvsedit.charset.CharsetRules;
import mvsedit.charset.CharsetSelection;
import mvsedit.charset.FixedCharsets;
import mvsedit.cobol.CobolLayout;
import mvsedit.cobol.CobolTree;
import mvsedit.cobol.LayoutText;
import mvsedit.cobol.StructureSelect;
import mvsedit.diff.CompareSpec;
import mvsedit.diff.Diff;
import mvsedit.diff.DiffSource;
import mvsedit.edit.*;
import mvsedit.highlight.Language;
import mvsedit.highlight.LanguageDetect;
import mvsedit.highlight.LanguagePref;
import mvsedit.i18n.Messages;
import mvsedit.io.*;
import mvsedit.io.view.ViewSession;
import mvsedit.model.*;
import mvsedit.prefix.*;
import mvsedit.primary.*;
import mvsedit.scroll.ScrollEngine;
import mvsedit.scroll.WheelScroll;
import mvsedit.view.*;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

/** Keyboard-centric dispatcher: grid editing, Enter execution, PF-keys. */
public class EditController {
  /** Valore di ritorno interno: l'utente ha annullato il popup di apertura. */
  private static final String OPEN_CANCELLED = "\u0000cancelled";

  /**
   * Stato che vive per tab. In fase 3 ce n'e' uno solo, ma tutto cio' che
   * dipende dal file sta gia' qui: buffer, pannello, file, lock della tastiera,
   * motore FIND/CHANGE e charset. Gli alias del controller puntano al tab
   * attivo e vengono salvati/caricati da {@link #switchTab(Tab)}.
   */
  static final class Tab {
    Buffer buffer;
    Path file;
    EditPanel panel;
    /** Identita' canonica del file (null quando il tab non ha un file). */
    Path identity;
    /** Ultimo stato del file riconosciuto (apertura, salvataggio, reload). */
    FileStamp stamp;
    /** Stato che l'utente ha accettato con "Keep": non si torna a chiedere. */
    FileStamp ignoredStamp;
    /** Cambiamento gia' mostrato: evita un popup a ogni giro di polling. */
    FileStamp promptedStamp;
    /** Cambiamento rilevato e non ancora gestito. */
    FileStamp diskChanged;
    /** Posizione da ripristinare dopo un reload VIEW/disk (indice in background). */
    int restoreTop = -1;
    int restoreLeft;
    int restoreRow;
    int restoreCol;
    boolean busy;
    boolean viewAnnounced;
    boolean diskAnnounced;
    boolean disposed;
    KeyboardLock lock;
    boolean escArmed;
    boolean findHighlightOff;
    PrimaryEngine primaryEngine;
    String charsetFind = "ISO-8859-1";
    String charsetSave = "UTF-8";
    String charsetFindExtra;
    String charsetSaveExtra;
    String pendingMessage;
    boolean pendingError;
  }

  private final EditFrame frame;
  private final List<Tab> tabs = new ArrayList<>();
  /** Polling dei file aperti: avvisa quando cambiano fuori dall'editor. */
  private final FileMonitor fileMonitor;
  /** Registro dei file in EDIT delle altre finestre (null = non disponibile). */
  private final OpenFiles openFiles;
  private Tab active;
  /** Alias del tab attivo (salvati nel Tab quando si cambia tab). */
  private Buffer buf;
  private EditPanel panel;
  private PrimaryEngine primaryEngine;
  private KeyboardLock lock;
  private final PrefixEngine prefixEngine = new PrefixEngine();
  private final ScrollEngine scrollEngine = new ScrollEngine();
  private Path file;
  private List<String> rectClip = new ArrayList<>(); // rectangular clipboard (data cells)
  private String lastCommand = "";
  private String tabsFoldMessage = ""; // =TABS> line command consumed by the last Enter
  private String maskFoldMessage = ""; // =MASK> line command consumed by the last Enter
  private String rulerFoldMessage = ""; // =COLS> line command consumed by the last Enter
  private String bndsFoldMessage = ""; // =BNDS> line command consumed by the last Enter
  private final CommandHistory history = new CommandHistory(); // RETRIEVE / F12 stack
  /** File aperti di recente (File > Open Recent), condivisi dalle finestre. */
  private final RecentFiles recent;
  /** Voci mostrate nel sottomenu, nello stesso ordine degli indici del click. */
  private List<RecentFiles.Entry> recentShown = List.of();
  private boolean escArmed = false;
  /** RESET FIND turned the highlight off; a fresh FIND/CHANGE turns it on again. */
  private boolean findHighlightOff = false;
  private final CtrlTap ctrlTap = new CtrlTap();
  private KbdMode kbdMode = KbdMode.PC;
  private SelectionMode selectionMode = SelectionMode.BLOCK;
  private boolean kbdDirty = false; // save on exit only if switched here (no cross-window clobber)
  private Antialias antialias = Antialias.HRGB;
  private String charsetFind = "ISO-8859-1"; // Settings > Charset Hex (nome canonico)
  /** Voce temporanea (--charset / Open Special) fuori dalla lista Charset Hex, mai salvata. */
  private String charsetFindExtra;
  private String charsetSave = "UTF-8";      // Settings > Charset File (nome canonico)
  /** Voce temporanea di Open Special fuori dalla lista Charset File (mai salvata). */
  private String charsetSaveExtra;
  /** VIEW: indice in costruzione, terminale bloccato (progresso in barra di stato). */
  private boolean busy;
  /** VIEW: la finestra ha gia' annunciato "pronta" (i listener possono arrivare due volte). */
  private boolean viewAnnounced;
  /** True quando l'indice dell'EDIT su disco e' gia' stato annunciato. */
  private boolean diskAnnounced;
  /** La finestra e' stata chiusa: i callback del worker VIEW non devono toccarla. */
  private boolean disposed;
  /** Chiusura dell'intera finestra: i callback di ogni tab devono fermarsi. */
  private boolean shuttingDown;

  public EditController(Buffer buf, Path file) {
    this(buf, file, ScreenGeometry.load());
  }

  public EditController(Buffer buf, Path file, ScreenGeometry geom) {
    this(buf, file, geom, null, null);
  }

  /** Con i charset forzati dalla riga di comando (null = preferenze). */
  public EditController(Buffer buf, Path file, Charset openingFile, Charset openingHex) {
    this(buf, file, ScreenGeometry.load(), openingFile, openingHex);
  }

  public EditController(Buffer buf, Path file, ScreenGeometry geom, Charset openingFile,
                        Charset openingHex) {
    this.frame = new EditFrame(buf, geom);
    this.fileMonitor = new FileMonitor(this::onDiskChanged);
    this.openFiles = OpenFiles.get();
    this.recent = new RecentFiles();
    Tab first = newTab(buf, file, frame.getEditPanel());
    tabs.add(first);
    switchTab(first);
    trackTab(first);
    wire();
    Language start = buf.getLanguageOverride();
    if (start == null || start == Language.AUTO) start = LanguagePref.load();
    applyLanguage(start);
    kbdMode = KbdMode.load();
    frame.setKeymap(kbdMode);
    selectionMode = SelectionMode.load();
    frame.setSelectionMode(selectionMode);
    for (EditPanel p : frame.getPanels()) p.setSelectionMode(selectionMode);
    antialias = Antialias.load();
    frame.setAntialias(antialias);
    for (EditPanel p : frame.getPanels()) p.setAntialias(antialias);
    applyChromeAntialias(antialias);
    CharsetSelection hex = CharsetSelection.load(CharsetContext.HEX);
    charsetFind = hex.active();
    frame.setCharsetFind(charsetFind);
    primaryEngine.setCharset(hex.activeCharset());
    panel.setHexCharset(hex.activeCharset()); // HX/HXX rows use the same charset
    charsetSave = CharsetSelection.load(CharsetContext.FILE).active();
    frame.setCharsetSave(charsetSave);
    applyOpeningCharset(openingFile, openingHex);
    active.charsetFind = charsetFind;
    active.charsetSave = charsetSave;
    syncTabBar(); // la barra nasce con il primo tab (autorita' al controller)
    frame.setCmdRow("", ScrollPref.load());
    if (buf.isFixedLrecl()) {
      // un fixed resta sul charset di lettura: la status bar non diventa rossa
      // per un Charset File diverso (il modo e' fissato da --lrecl)
      if (!buf.getOpenNote().isEmpty()) say(buf.getOpenNote(), false);
    } else if (!buf.getOpenNote().isEmpty()) {
      say(buf.getOpenNote(), false);
    } else if (!buf.getReadCharset().equalsIgnoreCase(charsetSave)) {
      say("Read as " + buf.getReadCharset() + " (not valid " + charsetSave + ")", false);
    }
    if (buf.isView()) attachView();
    else if (buf.isDiskEdit()) attachDisk();
    recordRecent(file); // riga di comando: il file di avvio entra nella lista
  }

  /** Nuovo tab con il suo lock e il suo motore FIND/CHANGE gia' configurati. */
  private Tab newTab(Buffer b, Path f, EditPanel p) {
    Tab t = new Tab();
    t.buffer = b;
    t.file = f;
    t.panel = p;
    t.lock = new KeyboardLock();
    t.primaryEngine = new PrimaryEngine();
    t.primaryEngine.setProgress(msg -> {
      frame.setStatus(msg, false);
      frame.flushStatus();
    });
    t.primaryEngine.setPump(this::pumpScanEvents);
    // il "File modified" e' del tab, non della finestra: un tab in background
    // non deve scrivere il messaggio del tab attivo
    b.setOnBecameDirty(() -> { if (t == active) say("File modified", false); });
    attachPanel(t);
    return t;
  }

  /** Etichetta del tab: nome del dataset, {@code noname} quando non c'e' file. */
  private static String tabName(Buffer b) {
    String n = b == null ? null : b.getDatasetName();
    if (n == null || n.trim().isEmpty() || "UNNAMED".equals(n)) return TabLabel.NONAME;
    return TabLabel.of(n);
  }

  /** Voce della barra per un tab: etichetta gia' troncata, path e dirty. */
  private static TabModel.TabItem tabItem(Tab t) {
    String path = t.file == null ? null : t.file.toString();
    return new TabModel.TabItem(tabName(t.buffer), path,
        t.buffer != null && t.buffer.isDirty());
  }

  /** Riallinea struttura e tab attivo della barra all'elenco del controller. */
  private void syncTabBar() {
    List<TabModel.TabItem> items = new ArrayList<>();
    for (Tab t : tabs) items.add(tabItem(t));
    frame.syncTabs(items, tabs.indexOf(active));
  }

  /**
   * Registra il file del tab nel sensore delle modifiche esterne. L'impronta
   * iniziale e' lo stato appena aperto: nessun avviso finche' il disco non
   * cambia davvero.
   */
  private void trackTab(Tab t) {
    if (t == null || t.file == null || t.identity != null) return;
    t.identity = FileStamp.identity(t.file);
    t.stamp = FileStamp.capture(t.file);
    if (t.identity != null) fileMonitor.track(t.identity, t.stamp);
    if (openFiles != null && t.identity != null && t.buffer != null && !t.buffer.isView())
      openFiles.add(t.identity);
  }

  /**
   * Il tab ha cambiato file (Open/EDIT/Save As): lascia il vecchio path nel
   * sensore, adotta la nuova identita' e riparte con un'impronta pulita. Gli
   * stati di conflitto precedenti non hanno piu' senso sul nuovo file.
   */
  private void retrackTab(Tab t, Path oldIdentity) {
    if (t == null) return;
    if (oldIdentity != null) {
      fileMonitor.untrack(oldIdentity);
      if (openFiles != null) openFiles.remove(oldIdentity);
    }
    t.identity = t.file == null ? null : FileStamp.identity(t.file);
    t.stamp = t.file == null ? null : FileStamp.capture(t.file);
    t.ignoredStamp = null;
    t.promptedStamp = null;
    t.diskChanged = null;
    t.restoreTop = -1;
    if (t.identity != null) fileMonitor.track(t.identity, t.stamp);
    if (openFiles != null && t.identity != null && t.buffer != null && !t.buffer.isView())
      openFiles.add(t.identity);
  }

  /**
   * Tab che sta gia' modificando {@code p} (le VIEW non bloccano nulla): serve
   * a impedire due EDIT dello stesso file nella stessa finestra. Il confronto
   * usa il path canonico e, quando disponibile, il {@code fileKey} (hard link).
   *
   * @param except tab da ignorare (il tab che una Replace sta per sostituire)
   */
  private Tab editingTab(Path p, Tab except) {
    Path id = FileStamp.identity(p);
    FileStamp st = FileStamp.capture(p);
    for (Tab t : tabs) {
      if (t == except || t.disposed || t.file == null || t.buffer == null
          || t.buffer.isView()) continue;
      if (id != null && id.equals(t.identity)) return t;
      if (st.sameFileKey(t.stamp)) return t;
    }
    return null;
  }

  /**
   * Avviso per un file gia' aperto in EDIT in un'<b>altra finestra</b>: essendo
   * un'altra JVM non si puo' portarla davanti, quindi si prosegue solo dopo
   * conferma esplicita. Le richieste VIEW non vengono controllate (non
   * possono sovrascrivere nulla).
   *
   * @return true per aprire, false quando l'utente annulla
   */
  private boolean crossWindowOk(Path p, OpenSpecialOptions special) {
    if (openFiles == null || p == null) return true;
    if (special != null && special.view) return true;
    List<String> owners = openFiles.otherOwners(FileStamp.identity(p));
    if (owners.isEmpty()) return true;
    String name = p.getFileName() == null ? p.toString() : p.getFileName().toString();
    int choice = AppIcon.choose(frame, OpenElsewhere.title(), OpenElsewhere.message(name),
        JOptionPane.WARNING_MESSAGE, OpenElsewhere.labels());
    return OpenElsewhere.proceed(choice);
  }

  /**
   * Consegna del sensore (gia' sull'EDT): un file aperto e' cambiato fuori
   * dall'editor. Lo stato resta sul tab anche se non e' attivo; il popup
   * arriva solo per il tab in primo piano, per non interrompere il lavoro.
   *
   * @param event impronta al momento della cattura: un indizio, non la verita'
   *              (vedi {@link #freshDiskChange})
   */
  private void onDiskChanged(Path key, FileStamp event) {
    if (key == null || disposed || shuttingDown) return;
    for (Tab t : new ArrayList<>(tabs)) {
      if (t.disposed || t.file == null || !key.equals(t.identity)) continue;
      // L'impronta dell'evento e' stata catturata dal worker: nel frattempo un
      // SAVE puo' aver riallineato il tab al disco. La verita' e' lo stato
      // attuale del file, non quello vecchio dell'evento.
      FileStamp fresh = freshDiskChange(t.stamp, t.ignoredStamp, t.file);
      if (fresh == null) {
        t.diskChanged = null; // nessuna novita' (es. il nostro stesso salvataggio)
        continue;
      }
      t.diskChanged = fresh;
      if (t == active) {
        say("File changed on disk", true);
        maybePromptDiskChange(t);
        panel.repaint();
      }
    }
  }

  /**
   * Propone Reload / Keep / Save As / Cancel per il cambiamento gia' rilevato
   * sul tab attivo. "Keep" registra l'impronta accettata: al salvataggio si
   * sovrascrive senza chiedere di nuovo, ma una seconda modifica esterna torna
   * a far scattare il controllo. "Cancel" non accetta nulla: lo stato resta
   * pendente, il messaggio lo dice e il prossimo SAVE richiede di nuovo.
   */
  private void maybePromptDiskChange(Tab t) {
    if (t == null || t != active || t.disposed || shuttingDown || busy || t.file == null) return;
    FileStamp expected = t.ignoredStamp != null ? t.ignoredStamp : t.stamp;
    if (expected == null) return;
    FileStamp current = t.diskChanged != null ? t.diskChanged : FileStamp.capture(t.file);
    FileStamp.State state = FileStamp.compare(expected, current);
    if (state == FileStamp.State.UNCHANGED) {
      t.diskChanged = null;
      return;
    }
    if (t.promptedStamp != null && sameStamp(t.promptedStamp, current)) return;
    t.promptedStamp = current;
    switch (askConflictDecision(t, state)) {
      case RELOAD:
        switch (reloadTab(t)) {
          case CANCELLED:
            say("Reload cancelled - the disk change stays pending", false);
            break;
          case FAILED:
            break; // messaggio gia' dato da reloadTab
          case DONE:
            break;
        }
        break;
      case COMPARE:
        break; // gia' gestito dal ciclo (mai restituito)
      case KEEP:
        t.ignoredStamp = current;
        t.diskChanged = null;
        t.promptedStamp = null;
        say("Keeping the editor version (it will be saved over the file)", false);
        break;
      case SAVE_AS:
        reportSave(doSaveAs());
        break;
      default:
        // Cancel: lo stato resta, si riparla all'attivazione o al salvataggio
        say("Disk change left pending - SAVE will ask again", false);
        break;
    }
  }

  /** Popup del conflitto; l'indice del bottone diventa una {@link FileConflict.Action}. */
  private FileConflict.Action askConflict(Tab t, FileStamp.State state) {
    String name = t.file == null ? "noname"
        : (t.file.getFileName() == null ? t.file.toString() : t.file.getFileName().toString());
    List<FileConflict.Action> options =
        FileConflict.options(state, t.buffer.isDirty(), t.buffer.isReadOnly());
    int chosen = AppIcon.choose(frame, FileConflict.title(),
        FileConflict.message(name, state, t.buffer.isDirty()),
        JOptionPane.WARNING_MESSAGE, FileConflict.labels(options, t.buffer.isDirty()));
    return FileConflict.action(options, chosen);
  }

  /**
   * Chiede l'azione; <i>Compare</i> apre la finestra del diff e poi ripropone
   * la scelta (il diff non cambia nulla, quindi il conflitto resta aperto).
   */
  private FileConflict.Action askConflictDecision(Tab t, FileStamp.State state) {
    while (true) {
      FileConflict.Action a = askConflict(t, state);
      if (a != FileConflict.Action.COMPARE) return a;
      showCompare(t);
    }
  }

  /**
   * Confronto di sola lettura fra il contenuto del tab e il file su disco, con
   * lo stesso charset di lettura del tab e, per i record fissi, lo stesso
   * LRECL. Un file enorme o illeggibile produce un messaggio, mai un errore.
   */
  private void showCompare(Tab t) {
    if (t == null || t.file == null || t.buffer == null) return;
    java.nio.charset.Charset cs = charsetForName(t.buffer.getReadCharset(),
        java.nio.charset.StandardCharsets.ISO_8859_1);
    int lrecl = t.buffer.isFixedLrecl() ? t.buffer.getLrecl() : 0;
    DiffSource.Result disk = DiffSource.read(t.file, cs, lrecl);
    String name = fileName(t);
    if (disk.tooLarge) {
      say(Messages.get("diff.tooLarge"), true);
      return;
    }
    if (!disk.ok()) {
      String why = disk.error == null ? "" : disk.error;
      say(Messages.format("diff.unreadable", why), true);
      return;
    }
    List<String> mine = DiffSource.fromBuffer(t.buffer);
    if (mine == null) {
      say(Messages.get("diff.tooLarge"), true);
      return;
    }
    List<Diff.Row> diff = Diff.rows(mine, disk.lines);
    if (diff == null) {
      say(Messages.get("diff.tooLarge"), true);
      return;
    }
    if (Diff.identical(diff)) {
      say("No differences", false);
      return;
    }
    List<String> body = Diff.render(diff, Messages.format("diff.editor", name),
        Messages.format("diff.disk", name), 3);
    int[] sum = Diff.summary(diff);
    body = DiffWindow.cap(body, DiffWindow.MAX_BODY_LINES, DiffWindow.MAX_BODY_CHARS,
        Messages.get("diff.truncated"));
    DiffWindow.show(Messages.format("diff.title", name), body,
        Messages.format("diff.summary", sum[0], sum[1]), frame.getFontSpec());
  }

  /** Due impronte descrivono lo stesso stato (anche "cancellato"/"illeggibile"). */
  private static boolean sameStamp(FileStamp a, FileStamp b) {
    if (a == null || b == null) return false;
    if (a.exists() != b.exists() || a.readable() != b.readable()) return false;
    if (!a.exists()) return true;
    if (!a.readable() || !b.readable()) return true;
    return a.matches(b);
  }

  /**
   * Novita' da annunciare per un evento del sensore, oppure {@code null} quando
   * non c'e' nulla da chiedere. L'impronta dell'evento non e' la verita' (un
   * SAVE puo' essere avvenuto dopo la cattura): la decisione si prende sullo
   * stato <b>attuale</b> del file, ricatturato qui. Pura rispetto alla UI e
   * testabile.
   *
   * @param stamp   impronta nota del tab (o null)
   * @param ignored ultima impronta accettata con Keep (o null)
   * @param file    file del tab
   */
  static FileStamp freshDiskChange(FileStamp stamp, FileStamp ignored, Path file) {
    if (file == null || (stamp == null && ignored == null)) return null;
    FileStamp fresh = FileStamp.capture(file);
    if (stamp != null && sameStamp(stamp, fresh)) return null;
    if (ignored != null && sameStamp(ignored, fresh)) return null;
    return fresh;
  }

  /** Posizione salvata prima di un reload: riga superiore e cursore, clampati. */
  private void applyRestore(Tab t) {
    if (t == null || t.restoreTop < 0) return;
    int row = Math.max(0, Math.min(Math.max(0, t.buffer.size() - 1), t.restoreRow));
    t.buffer.setTopLine(Math.min(t.restoreTop, Math.max(0, t.buffer.size())));
    t.buffer.setLeftCol(Math.max(0, t.restoreLeft));
    t.panel.setGridRow(row);
    t.panel.setGridCol(Math.max(0, t.restoreCol));
    t.restoreTop = -1;
    t.panel.requestFocusInWindow();
    t.panel.repaint();
  }

  /** Il salvataggio e' riuscito: la copia in editor corrisponde al disco. */
  private void markSaved(Tab t) {
    if (t == null) return;
    t.stamp = t.file == null ? null : FileStamp.capture(t.file);
    t.ignoredStamp = null;
    t.promptedStamp = null;
    t.diskChanged = null;
  }

  /**
   * Ricarica il tab attivo dal disco conservando modalita' (text/fixed/VIEW), i
   * due charset del tab e la posizione. L'undo riparte da zero: il contenuto
   * letto e' la nuova base.
   *
   * @return esito esplicito: un Cancel nel popup non e' un reload riuscito
   */
  private Reload reloadTab(Tab t) {
    if (t == null || t != active || t.file == null || t.disposed) return Reload.CANCELLED;
    int top = buf.getTopLine();
    int left = buf.getLeftCol();
    int row = buf.getCursorRow();
    int col = buf.getCursorCol();
    boolean fixed = buf.isFixedLrecl();
    int lrecl = buf.getLrecl();
    boolean wasView = buf.isView();
    boolean wasLocked = buf.isLocked();
    java.nio.charset.Charset read =
        charsetForName(buf.getReadCharset(), java.nio.charset.StandardCharsets.ISO_8859_1);
    try {
      long used = memoryUsedByOtherTabs(active);
      int openTabs = Math.max(1, tabs.size());
      // editLarge = true: un reload non deve riproporre il popup del file grande
      Buffer nb = fixed
          ? OpenPrompt.openFixed(t.file, read, lrecl, wasView, true, frame, used, openTabs)
          : OpenPrompt.open(t.file, read, wasView, true, frame, used, openTabs);
      if (nb == null) return Reload.CANCELLED;
      buf.adopt(nb);
      if (wasLocked && !buf.isView()) buf.setLocked(true); // reload preserves LOCK
      t.restoreTop = top;
      t.restoreLeft = left;
      t.restoreRow = row;
      t.restoreCol = col;
      t.stamp = FileStamp.capture(t.file);
      t.ignoredStamp = null;
      t.promptedStamp = null;
      t.diskChanged = null;
      t.viewAnnounced = false;
      t.diskAnnounced = false;
      // un reload puo' ripiegare su VIEW (file grande): il registro segue il modo reale
      if (openFiles != null && t.identity != null) {
        if (buf.isView()) openFiles.remove(t.identity);
        else openFiles.add(t.identity);
      }
      applyLanguage(buf.getLanguageOverride());
      if (buf.isView()) { busy = false; attachView(); }        // indice in background
      else if (buf.isDiskEdit()) { busy = false; attachDisk(); } // idem
      else { applyRestore(t); panel.repaint(); }                // EDIT in memoria: subito
      frame.refreshHeader(buf);
      syncTabBar();
      String msg = "Reloaded " + t.file.getFileName() + (buf.isView() ? " in VIEW" : "");
      say(msg, false);
      return Reload.DONE;
    } catch (IOException | RuntimeException ex) {
      say("Reload failed: " + describeError(ex), true);
      return Reload.FAILED;
    }
  }

  /** Attiva il tab all'indice dato; nessun effetto se non esiste o e' gia' attivo. */
  private void activateTab(int index) {
    if (index < 0 || index >= tabs.size()) return;
    Tab t = tabs.get(index);
    if (t == active) return;
    switchTab(t);
    panel.requestFocusInWindow();
  }

  /** F9: tab successivo, ciclico. */
  private void tabNext() {
    if (tabs.size() < 2) return;
    int i = tabs.indexOf(active);
    activateTab((i + 1) % tabs.size());
  }

  /** Shift+F9: tab precedente, ciclico. */
  private void tabPrev() {
    if (tabs.size() < 2) return;
    int i = tabs.indexOf(active);
    activateTab((i - 1 + tabs.size()) % tabs.size());
  }


  /** Salva gli alias correnti nel tab che sta per essere lasciato. */
  private void saveActive() {
    if (active == null) return;
    active.buffer = buf;
    active.file = file;
    active.panel = panel;
    active.busy = busy;
    active.viewAnnounced = viewAnnounced;
    active.diskAnnounced = diskAnnounced;
    active.disposed = disposed;
    active.lock = lock;
    active.escArmed = escArmed;
    active.findHighlightOff = findHighlightOff;
    active.primaryEngine = primaryEngine;
    active.charsetFind = charsetFind;
    active.charsetSave = charsetSave;
    active.charsetFindExtra = charsetFindExtra;
    active.charsetSaveExtra = charsetSaveExtra;
  }

  /** Rende {@code t} il tab attivo: carica gli alias e mostra il suo pannello. */
  private void switchTab(Tab t) {
    if (t == null) return;
    if (active != null && active != t) saveActive();
    active = t;
    buf = t.buffer;
    file = t.file;
    panel = t.panel;
    primaryEngine = t.primaryEngine;
    lock = t.lock;
    busy = t.busy;
    viewAnnounced = t.viewAnnounced;
    diskAnnounced = t.diskAnnounced;
    disposed = t.disposed;
    escArmed = t.escArmed;
    findHighlightOff = t.findHighlightOff;
    charsetFind = t.charsetFind;
    charsetSave = t.charsetSave;
    charsetFindExtra = t.charsetFindExtra;
    charsetSaveExtra = t.charsetSaveExtra;
    int idx = tabs.indexOf(t);
    if (idx >= 0) frame.selectTab(idx);
    frame.showPanel(t.panel);
    // menu e barra di stato si riallineano ai charset del tab
    frame.setCharsetFind(charsetFind);
    frame.setCharsetSave(charsetSave);
    frame.setCharsetFindExtra(charsetFindExtra);
    frame.setCharsetSaveExtra(charsetSaveExtra);
    java.nio.charset.Charset hex = charsetForName(charsetFind, CharsetSelection.hexCharset());
    primaryEngine.setCharset(hex);
    panel.setHexCharset(hex);
    frame.refreshHeader(t.buffer);
    // un indice VIEW/disk finito mentre il tab era in background non ha
    // annunciato nulla (i callback ignorano i tab non attivi): completare qui.
    // Alla costruzione la barra non ha ancora i tab: ci pensa attachView/attachDisk.
    if (idx >= 0 && frame.getTabs().size() > idx) {
      if (t.buffer.isView() && !t.viewAnnounced) {
        ViewSession s = t.buffer.getView();
        if (s != null && s.isReady()) viewReady();
      } else if (t.buffer.isDiskEdit() && !t.diskAnnounced) {
        mvsedit.io.disk.DiskEditSession s = t.buffer.getDisk();
        if (s != null && s.isReady()) diskReady();
      }
    }
    // un cambiamento esterno gia' rilevato si ripropone quando il tab torna in primo piano
    t.promptedStamp = null;
    maybePromptDiskChange(t);
  }

  /** Charset dal nome salvato, con fallback esplicito se il nome non e' valido. */
  static java.nio.charset.Charset charsetForName(String name, java.nio.charset.Charset fallback) {
    try {
      return name == null || name.isEmpty() ? fallback : java.nio.charset.Charset.forName(name);
    } catch (RuntimeException e) {
      return fallback;
    }
  }

  /**
   * Charset File del tab attivo, usato dal salvataggio testo (mai la
   * preferenza globale: un tab puo' averne uno diverso). Nome non valido =
   * UTF-8, cosi' il salvataggio non si blocca su una preferenza rotta.
   */
  static java.nio.charset.Charset saveCharset(String name) {
    return charsetForName(name, java.nio.charset.StandardCharsets.UTF_8);
  }

  /** Key listener e callback del cursore legati a un pannello (uno per tab). */
  private void attachPanel(Tab t) {
    EditPanel p = t.panel;
    p.setOnCursorMoved(() -> {
      if (t == active) frame.refreshHeader(t.buffer);
    });
    p.setOnWheel(rotation -> { if (t == active) wheelScroll(rotation); });
    // tasto centrale: incolla gli appunti di sistema (PRIMARY, poi CLIPBOARD)
    p.setOnMiddlePaste(() -> { if (t == active && !checkLocked()) rectPaste(true); });
    // auto-copy X11: una nuova selezione attiva diventa PRIMARY
    p.setOnSelectionChanged(() -> { if (t == active) publishPrimarySelection(); });
    p.setSelectionMode(selectionMode);
    p.addKeyListener(new KeyAdapter() {
      @Override public void keyPressed(KeyEvent e) { if (t == active) onKeyPressed(e); }
      @Override public void keyTyped(KeyEvent e) { if (t == active) onKeyTyped(e); }
    });
    p.setFocusTraversalKeysEnabled(false);
  }

  /**
   * Charset di apertura ({@code --charset}): diventa il <i>Charset Hex</i> di
   * questa finestra <b>senza toccare le preferenze</b>. Se non e' fra quelli
   * scelti, il menu ne mostra una voce in piu' (temporanea, non salvata) con il
   * radio attivo; barra di stato, nibble delle righe hex e {@code FIND X'..'}
   * usano lo stesso charset.
   */
  /**
   * Applica i charset forzati dalla riga di comando al primo tab.
   *
   * <p>Testo: {@code openingFile} e' il charset di <i>Charset File</i> (lettura
   * e scrittura), {@code openingHex} e' null e Hex resta la preferenza. Fixed:
   * entrambi sono il charset effettivo dei record, quindi Hex viene allineato.
   * Se un nome non e' nella lista salvata diventa una voce temporanea
   * selezionata, mai persistita.
   */
  private void applyOpeningCharset(Charset openingFile, Charset openingHex) {
    if (openingFile != null) {
      charsetSave = openingFile.name();
      charsetSaveExtra = CharsetSelection.load(CharsetContext.FILE).contains(charsetSave)
          ? null : charsetSave;
      frame.setCharsetSave(charsetSave);
      frame.setCharsetSaveExtra(charsetSaveExtra);
      if (active != null) {
        active.charsetSave = charsetSave;
        active.charsetSaveExtra = charsetSaveExtra;
      }
    }
    if (openingHex != null) {
      charsetFind = openingHex.name();
      charsetFindExtra = CharsetSelection.load(CharsetContext.HEX).contains(charsetFind)
          ? null : charsetFind;
      frame.setCharsetFind(charsetFind);
      frame.setCharsetFindExtra(charsetFindExtra);
      primaryEngine.setCharset(openingHex);
      panel.setHexCharset(openingHex);
      if (active != null) {
        active.charsetFind = charsetFind;
        active.charsetFindExtra = charsetFindExtra;
      }
    }
  }

  /**
   * VIEW: aggancia il listener della sessione. Se l'indice e' gia' pronto si
   * annuncia subito, altrimenti il terminale resta bloccato e la barra di stato
   * mostra l'avanzamento (la finestra intanto e' gia' aperta).
   */
  private void attachView() {
    ViewSession session = buf.getView();
    if (session == null) return;
    final Tab t = active;
    viewAnnounced = false;
    if (session.isReady()) { viewReady(); return; }
    busy = true;
    frame.setStatus("VIEW: indexing 0%", false);
    session.addListener(new ViewSession.Listener() {
      @Override public void progress(long read, long total) {
        SwingUtilities.invokeLater(() -> {
          if (t.disposed || shuttingDown || t != active || !t.buffer.isView()) return;
          int pct = total <= 0 ? 99 : (int) Math.min(99, read * 100 / total);
          frame.setStatus("VIEW: indexing " + pct + "%", false);
        });
      }
      @Override public void ready() {
        // dal worker: il resto della UI vive sull'EDT
        SwingUtilities.invokeLater(() -> {
          if (!t.disposed && !shuttingDown && t == active) viewReady();
        });
      }
      @Override public void failed(Throwable error) {
        SwingUtilities.invokeLater(() -> {
          if (t.disposed || shuttingDown || t != active) return;
          busy = false;
          String msg = "VIEW open failed: " + describeError(error);
          say(msg, true);
          frame.setStatus(msg, true);
          panel.requestFocusInWindow();
        });
      }
    });
  }

  /**
   * EDIT su disco: come {@link #attachView()}, con l'indice in background.
   * Finche' non e' pronto il terminale resta bloccato.
   */
  private void attachDisk() {
    mvsedit.io.disk.DiskEditSession session = buf.getDisk();
    if (session == null) return;
    final Tab t = active;
    diskAnnounced = false;
    if (session.isReady()) { diskReady(); return; }
    busy = true;
    frame.setStatus("EDIT: indexing 0%", false);
    session.addListener(new ViewSession.Listener() {
      @Override public void progress(long read, long total) {
        SwingUtilities.invokeLater(() -> {
          if (t.disposed || shuttingDown || t != active || !t.buffer.isDiskEdit()) return;
          int pct = total <= 0 ? 99 : (int) Math.min(99, read * 100 / total);
          frame.setStatus("EDIT: indexing " + pct + "%", false);
        });
      }
      @Override public void ready() {
        SwingUtilities.invokeLater(() -> {
          if (!t.disposed && !shuttingDown && t == active) diskReady();
        });
      }
      @Override public void failed(Throwable error) {
        SwingUtilities.invokeLater(() -> {
          if (t.disposed || shuttingDown || !tabs.contains(t)) return;
          String msg = "EDIT open failed: " + describeError(error);
          if (t == active) {
            busy = false;
            say(msg, true);
            frame.setStatus(msg, true);
          }
          // Mai lasciare un tab scrivibile legato al path quando la sessione
          // non e' leggibile: un SAVE scriverebbe righe vuote. Si chiude il
          // tab (se era l'unico si sostituisce con un tab vuoto).
          discardFailedDiskTab(t);
        });
      }
    });
  }

  /**
   * Chiude un tab EDIT su disco la cui sessione non e' leggibile. Se era
   * l'unico tab non si chiude l'applicazione: lo si sostituisce con un tab
   * vuoto, cosi' non resta nessun buffer scrivibile legato al file fallito.
   */
  private void discardFailedDiskTab(Tab t) {
    if (t == null || t.disposed || !tabs.contains(t)) return;
    if (tabs.size() > 1) {
      int index = tabs.indexOf(t);
      closeTab(index, active == t ? null : active);
      return;
    }
    // unico tab: via il pannello, dentro un buffer nuovo (nessun path)
    active = null;
    t.disposed = true;
    if (t.identity != null) {
      fileMonitor.untrack(t.identity);
      if (openFiles != null) openFiles.remove(t.identity);
    }
    try { t.buffer.closeView(); } catch (Exception ignored) { /* best effort */ }
    t.panel.stopBlink();
    tabs.clear();
    frame.removeTabItem(0);
    frame.removePanel(t.panel);
    Buffer nb = new Buffer();
    nb.setDatasetName("");
    addTab(nb, null);
    applyLanguage(LanguagePref.load());
    frame.refreshHeader(buf);
    focusCommandStart();
  }

  /** Indice dell'EDIT su disco pronto: LRECL, lingua, header, messaggio. */
  private void diskReady() {
    if (diskAnnounced || disposed) return;
    diskAnnounced = true;
    busy = false;
    mvsedit.io.disk.DiskEditSession s = buf.getDisk();
    if (s != null && s.tooWide()) { // una riga oltre il tetto: niente EDIT sicuro
      String note = "Opened in VIEW: rows over " + (s.MAX_EDIT_LINE_BYTES / (1024 * 1024))
          + " MB are not editable on disk";
      try {
        Buffer vb = buf.isFixedLrecl()
            ? Adapters.loadFixed(file, s.charset(), buf.getLrecl())
            : Adapters.loadAsync(file, true);
        buf.adopt(vb);
        attachView();
        attachViewNote(note);
      } catch (IOException | RuntimeException ex) {
        say("Open failed: " + describeError(ex), true);
      }
      return;
    }
    buf.refreshDiskMeta();
    applyLanguage(buf.getLanguageOverride());
    panel.setGridRow(0);
    panel.setGridCol(0);
    frame.refreshHeader(buf);
    panel.repaint();
    String msg = "EDIT (disk): " + buf.size()
        + (buf.isFixedLrecl() ? " records" : " lines") + " - FIND, CHANGE and SAVE are slower";
    String note = buf.getOpenNote();
    if (note != null && !note.isEmpty()) msg = note + " - " + msg;
    say(msg, false);
    frame.setStatus(msg, false);
    caretToCommand();
    applyRestore(active);       // reload: torna dove era il cursore
    maybePromptDiskChange(active);
  }

  /** Nota in piu' dopo un ripiego da EDIT su disco a VIEW. */
  private void attachViewNote(String note) {
    viewAnnounced = false;
    buf.setOpenNote(note);
    attachView();
  }

  /** Indice VIEW pronto: LRECL/charset, lingua, header, messaggio di apertura. */
  private void viewReady() {
    if (viewAnnounced || disposed) return;
    viewAnnounced = true;
    busy = false;
    buf.refreshViewMeta();
    applyLanguage(buf.getLanguageOverride());
    panel.setGridRow(0);
    panel.setGridCol(0);
    frame.refreshHeader(buf);
    panel.repaint();
    String note = buf.getOpenNote();
    String msg = "VIEW (read-only): " + buf.size() + " lines";
    if (note != null && !note.isEmpty()) msg = note + " - " + msg;
    String trunc = ViewSession.truncationNote(buf.getLrecl());
    if (!trunc.isEmpty()) msg = trunc + " - " + msg; // riga lunghissima tagliata
    say(msg, false);
    frame.setStatus(msg, false);
    caretToCommand(); // stessa posizione di apertura (HOME), anche se l'indice arriva dopo
    applyRestore(active);       // reload: torna dove era il cursore
    maybePromptDiskChange(active);
  }

  private static String describeError(Throwable t) {
    if (t == null) return "unknown error";
    String m = t.getMessage();
    return (m == null || m.isEmpty()) ? t.getClass().getSimpleName() : m;
  }

  /** True mentre la VIEW sta indicizzando: ogni input e' rifiutato. */
  private boolean isBusy() { return busy; }

  /** Blocca un input durante l'indicizzazione VIEW (messaggio in rosso). */
  private boolean busyGate() {
    if (!busy) return false;
    ViewSession s = buf.getView();
    int pct = s == null ? 0 : s.percent();
    say("VIEW: indexing " + pct + "% - keyboard locked", true);
    frame.setStatus("VIEW: indexing " + pct + "%", false);
    return true;
  }

  /** (Re)resolve effective language: override > extension > content. */
  public Language applyLanguage(Language override) {
    if (override == null) override = LanguagePref.load();
    buf.setLanguageOverride(override);
    String name = file == null ? buf.getDatasetName() : file.getFileName().toString();
    Language eff = LanguageDetect.resolve(override, name, buf);
    panel.setLanguage(eff);
    frame.setLanguage(override);
    return eff;
  }

  /** HILITE command (ISPF-like). @return message or null when not a HILITE command. */
  String tryHiLite(String raw) {
    if (raw == null) return null;
    String t = raw.trim();
    if (t.isEmpty()) return null;
    String up = t.toUpperCase();
    if (!up.equals("HILITE") && !up.startsWith("HILITE ") && !up.equals("HI") && !up.startsWith("HI ")) return null;
    String[] parts = t.split("\\s+");
    Language lang = parts.length < 2 ? Language.AUTO : Language.fromLabel(parts[1]);
    if (parts.length >= 2 && (parts[1].equalsIgnoreCase("OFF") || parts[1].equalsIgnoreCase("NONE"))) lang = Language.NONE;
    LanguagePref.save(lang);
    Language eff = applyLanguage(lang);
    frame.refreshHeader(buf);
    panel.repaint();
    return "HILITE " + lang.label() + (eff == Language.NONE ? "" : " (" + eff.label() + ")");
  }

  public void show() {
    placeFrame(frame, WindowPlace.loadWin());
    frame.setVisible(true);
    focusInitialCursor();
  }

  /** Show at an explicit spot (Open... cascade): point kept when
   *  on a live screen, centered otherwise. Never throws. */
  public void showAt(int x, int y) {
    placeFrame(frame, new WindowPlace.Saved(x, y, ""));
    frame.setVisible(true);
    focusInitialCursor();
  }

  /**
   * Cursore iniziale: sempre sulla command line, come HOME (la finestra si apre
   * pronta a ricevere un comando; Enter con la riga vuota porta poi nel testo,
   * come sempre). In VIEW l'indice puo' arrivare dopo: {@link #viewReady()}
   * ripete la stessa posizione.
   */
  private void focusInitialCursor() {
    if (buf.isView()) {
      // VIEW: niente marker "type I"; il caret va sulla prima riga quando l'indice e' pronto
      if (buf.size() > 0) { panel.setGridRow(0); panel.setGridCol(0); }
      focusCommandStart(); // VIEW vuota: parcheggia il marker, come un tab nuovo
      SwingUtilities.invokeLater(() -> frame.refreshHeader(buf));
      return;
    }
    if (buf.size() == 0) {
      // resta il marker Top of Data selezionato: Enter porta li' e I crea la prima riga
      say("New file - type I on Top of Data to insert a line", false);
    }
    focusCommandStart();
    // readout: refresh once the command row owns the focus (not the stale grid cell)
    SwingUtilities.invokeLater(() -> frame.refreshHeader(buf));
  }

  /** Restore saved window position/screen (validated against current setup). */
  private void restorePlacement() {
    placeFrame(frame, WindowPlace.loadWin());
  }

  private static void placeFrame(java.awt.Frame f, WindowPlace.Saved s) {
    try {
      java.awt.GraphicsDevice[] devs =
          java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
      String[] ids = new String[devs.length];
      java.awt.Rectangle[] bounds = new java.awt.Rectangle[devs.length];
      for (int i = 0; i < devs.length; i++) {
        try { ids[i] = devs[i].getIDstring(); } catch (Exception e) { ids[i] = ""; }
        try { bounds[i] = devs[i].getDefaultConfiguration().getBounds(); }
        catch (Exception e) { bounds[i] = new java.awt.Rectangle(); }
      }
      java.awt.Dimension sz = f.getSize();
      f.setLocation(WindowPlace.placeFor(ids, bounds, s, sz.width, sz.height));
    } catch (Exception ignored) { /* keep default placement */ }
  }
  public EditFrame getFrame() { return frame; }
  public Buffer getBuffer() { return buf; }

  /** Headless-testable exit rule: END/F3 asks to save only when the file was modified. */
  public static boolean endNeedsConfirm(boolean dirty) { return dirty; }

  /** Headless-testable: CANCEL (Ctrl+W) asks for confirmation only when there are unsaved changes. */
  public static boolean cancelNeedsConfirm(boolean dirty) { return dirty; }

  /** Headless-testable: Ctrl+Q (quit and save) saves only when there are unsaved changes. */
  public static boolean quitNeedsSave(boolean dirty) { return dirty; }

  /** Title of the CANCEL confirmation popup (localized). */
  public static String cancelDialogTitle() { return Messages.get("dialog.cancel.title"); }
  /** Title of the CANCEL confirmation popup, for an explicit locale (tests). */
  public static String cancelDialogTitle(Locale locale) {
    return Messages.get("dialog.cancel.title", locale);
  }
  /** Message of the CANCEL confirmation popup (two lines, localized). */
  public static String cancelDialogMessage() { return Messages.get("dialog.cancel.message"); }
  /** Message of the CANCEL confirmation popup, for an explicit locale (tests). */
  public static String cancelDialogMessage(Locale locale) {
    return Messages.get("dialog.cancel.message", locale);
  }
  /** Status message when the CANCEL confirmation is refused (status bar: English). */
  public static final String CANCEL_DECLINED_MESSAGE = "Cancel cancelled";

  /** Title of the END/F3 save confirmation popup (localized). */
  public static String endDialogTitle() { return Messages.get("dialog.end.title"); }
  /** Title of the END/F3 popup, for an explicit locale (tests). */
  public static String endDialogTitle(Locale locale) {
    return Messages.get("dialog.end.title", locale);
  }
  /** Message of the END/F3 save confirmation popup (two lines, localized). */
  public static String endDialogMessage() { return Messages.get("dialog.end.message"); }
  /** Message of the END/F3 popup, for an explicit locale (tests). */
  public static String endDialogMessage(Locale locale) {
    return Messages.get("dialog.end.message", locale);
  }

  /** Title of the Ctrl+Q (quit) confirmation popup (localized). */
  public static String quitDialogTitle() { return Messages.get("dialog.quit.title"); }
  /** Title of the Ctrl+Q popup, for an explicit locale (tests). */
  public static String quitDialogTitle(Locale locale) {
    return Messages.get("dialog.quit.title", locale);
  }

  /** What Ctrl+Q does: save and exit, exit discarding, or stay in the editor. */
  public enum QuitChoice { SAVE, DISCARD, CANCEL }

  /**
   * Headless-testable: the Ctrl+Q prompt, with the file name in it. The text is
   * localized (English base bundle, Italian translation) and uses
   * {@link java.text.MessageFormat} for the file name.
   */
  public static String quitMessage(String name) {
    return quitMessage(name, Locale.getDefault());
  }

  /** The Ctrl+Q prompt for an explicit locale (tests). */
  public static String quitMessage(String name, Locale locale) {
    String n = name == null || name.trim().isEmpty() ? TabLabel.NONAME : name;
    return Messages.format("dialog.quit.message", locale, n);
  }

  /** The three answers of the Ctrl+Q popup, in button order (localized). */
  public static String quitSave() { return quitSave(Locale.getDefault()); }
  public static String quitSave(Locale locale) { return Messages.get("dialog.quit.save", locale); }
  public static String quitDiscard() { return quitDiscard(Locale.getDefault()); }
  public static String quitDiscard(Locale locale) { return Messages.get("dialog.quit.discard", locale); }
  public static String quitCancel() { return quitCancel(Locale.getDefault()); }
  public static String quitCancel(Locale locale) { return Messages.get("dialog.quit.cancel", locale); }

  /**
   * Headless-testable: the answer of the Ctrl+Q popup by button index. The
   * first button saves and exits, the second exits discarding the changes,
   * everything else (Annulla, Esc, closed dialog) keeps the editor open.
   */
  public static QuitChoice quitChoice(int option) {
    if (option == 0) return QuitChoice.SAVE;
    if (option == 1) return QuitChoice.DISCARD;
    return QuitChoice.CANCEL;
  }

  /** Central shutdown: persist screen+font+language+scroll+window, stop timers, dispose, terminate the JVM. */
  private void shutdown() {
    shuttingDown = true;
    try { fileMonitor.close(); } catch (Exception ignored) { /* best effort */ }
    try { if (openFiles != null) openFiles.close(); } catch (Exception ignored) { /* best effort */ }
    for (Tab t : tabs) {
      t.disposed = true;
      try { t.buffer.closeView(); } catch (Exception ignored) { /* best effort */ }
    }
    disposed = true;
    try { frame.getGeometry().save(); } catch (Exception ignored) { /* prefs best-effort */ }
    try { frame.getFontSpec().save(); } catch (Exception ignored) { /* prefs best-effort */ }
    try { LanguagePref.save(frame.getLanguage()); } catch (Exception ignored) { /* prefs best-effort */ }
    if (kbdDirty) { try { KbdMode.save(frame.getKeymap()); } catch (Exception ignored) { /* prefs best-effort */ } }
    try { ScrollPref.save(frame.getScrollText()); } catch (Exception ignored) { /* prefs best-effort */ }
    try {
      String id = "";
      try { id = frame.getGraphicsConfiguration().getDevice().getIDstring(); } catch (Exception e2) { /* headless */ }
      java.awt.Point p = frame.getLocation();
      WindowPlace.saveWin(p.x, p.y, id);
    } catch (Exception ignored) { /* prefs best-effort */ }
    for (EditPanel p : frame.getPanels()) p.stopBlink();
    frame.dispose();
    System.exit(0);
  }
  /** Result of a command the controller runs itself (not the primary engine). */
  private static final class Handled {
    final boolean ok;
    final String message;
    Handled(boolean ok, String message) { this.ok = ok; this.message = message; }
  }

  /**
   * TREE / JTREE: the PERFORM call tree of the COBOL program, in a new window.
   * Without an argument the tree starts from the first label of the
   * PROCEDURE DIVISION.
   *
   * @return null when the command is not a TREE/JTREE one
   */
  private Handled tryTree(String raw) {
    PrimaryParser.Cmd c = PrimaryParser.parse(raw);
    boolean interactive = c.verb.equals("JTREE");
    if (!interactive && !c.verb.equals("TREE")) return null;
    String refuse = TreeLimit.refusal(c.verb, buf.isView() || buf.isDiskEdit(), buf.size(), buf.getLrecl());
    if (refuse != null) return new Handled(false, refuse);
    if (panel.getLanguage() != Language.COBOL)
      return new Handled(false, c.verb + " needs a COBOL program (HILITE COBOL to set it)");
    List<String> src = new ArrayList<>();
    for (int i = 0; i < buf.size(); i++) src.add(buf.text(i));
    CobolTree.Program p = CobolTree.parse(src);
    if (!p.hasDivision) return new Handled(false, "No PROCEDURE DIVISION in this file");
    String label = c.args.isEmpty() ? "" : PrimaryParser.unquote(c.args.get(0)).trim();
    String root = label.isEmpty() ? p.firstLabel : label;
    if (root.isEmpty()) return new Handled(false, "No label in the PROCEDURE DIVISION");
    CobolTree.Node node = CobolTree.build(p, root);
    if (node == null)
      return new Handled(false, "Label '" + root + "' not found in the PROCEDURE DIVISION");
    String title = label.isEmpty() ? programTitle(p) : label;
    TreeWindow.show(node, title, interactive, this::gotoSourceLine, panel.getFontSpec());
    return new Handled(true, c.verb + " " + title);
  }

  /**
   * STRUCT / STRUCTURE: the record layout of a COBOL copybook, in a new
   * window. Only a level-01 record is accepted; an optional label range limits
   * the search, and without a name the range must contain exactly one record.
   * A level-01 entry that REDEFINES a previous one is another view of the same
   * memory area: it does not count as a second record and its layout is shown
   * after the base record. The structure runs from the selected level 01 to the
   * next level 01 (one that does not redefine the area), the next level 77, a
   * SECTION/DIVISION header or the end of the file.
   *
   * @return null when the command is not a STRUCT/STRUCTURE one
   */
  private Handled tryStructure(String raw) {
    PrimaryParser.Cmd c = PrimaryParser.parse(raw);
    if (!c.verb.equals("STRUCT") && !c.verb.equals("STRUCTURE")) return null;
    StructureSpec spec = StructureSpec.parse(c.args);
    if (spec.error != null) return new Handled(false, spec.error);
    String refuse = TreeLimit.refusal(c.verb, buf.isView() || buf.isDiskEdit(), buf.size(), buf.getLrecl());
    if (refuse != null) return new Handled(false, refuse);
    int from = 0, to = Math.max(0, buf.size() - 1);
    if (spec.posa != null) {
      int a = Positions.row(buf, spec.posa);
      if (a < 0 || a >= buf.size()) return new Handled(false, Positions.error(spec.posa));
      int b = -1;
      if (spec.posb != null) {
        b = Positions.row(buf, spec.posb);
        if (b < 0 || b >= buf.size()) return new Handled(false, Positions.error(spec.posb));
        if (b < a) return new Handled(false, "STRUCT: label range is reversed");
      }
      from = a;
      to = b < 0 ? Math.max(0, buf.size() - 1) : b;
    }
    List<String> src = new ArrayList<>();
    for (int i = 0; i < buf.size(); i++) src.add(buf.text(i));
    StructureSelect.Result sel = StructureSelect.find(src, from, to, spec.name);
    if (!sel.found()) return new Handled(false, sel.error);
    CobolLayout layout = CobolLayout.parseRange(src, sel.start, sel.stop);
    if (layout.copyLine >= 0) {
      return new Handled(false,
          "STRUCT: COPY statement not expanded (line " + (layout.copyLine + 1) + ")");
    }
    CobolLayout.Field record = null;
    for (CobolLayout.Field f : layout.roots) {
      if (f.level == 1 && f.line == sel.start) { record = f; break; }
    }
    if (record == null && !layout.roots.isEmpty()) record = layout.roots.get(0);
    if (record == null) return new Handled(false, "STRUCT: '" + sel.name + "' not found");
    List<CobolLayout.Field> records = new ArrayList<>();
    if (sel.area) {
      // La zona di memoria: il record base e i suoi REDEFINES di livello 01.
      for (CobolLayout.Field f : layout.roots) {
        if (f.level == 1) records.add(f);
      }
    }
    if (records.isEmpty()) records.add(record);
    String table = LayoutText.renderAll(layout, records);
    int length = 0;
    int fields = 0;
    for (CobolLayout.Field r : records) {
      length = Math.max(length, r.totalLength);
      fields += layout.fieldCount(r);
    }
    String title = "STRUCTURE " + record.name;
    StructureWindow.show(table, title, panel.getFontSpec());
    return new Handled(true, title + " (" + length + " bytes, " + fields + " fields)");
  }

  /**
   * GOTO of the JTREE context menu: the LOCATE command on the line of the
   * clicked label ({@code L n}, the same command as the command line), then the
   * cursor on that line and the editor raised. The pending line commands are
   * not executed: opening a popup on the tree is not an Enter on the command row.
   *
   * @param row0 0-based line of the label in the buffer
   */
  public void gotoSourceLine(int row0) {
    if (buf.size() == 0) return;
    int row = Math.max(0, Math.min(buf.size() - 1, row0));
    String cmd = "L " + (row + 1); // LOCATE counts lines from 1
    frame.setCmdRow(cmd, frame.getScrollText());
    execPrimary(cmd);
    frame.setCmdRow("", frame.getScrollText());
    syncGridCursor(row, 0);
    frame.toFront();
    panel.requestFocusInWindow();
  }

  /** Title of the tree window without an argument: the program name. */
  private String programTitle(CobolTree.Program p) {
    if (p != null && !p.programId.isEmpty()) return p.programId;
    String n = buf.getDatasetName();
    return n == null || n.isEmpty() ? "TREE" : n;
  }

  /** Execute primary command programmatically (tests / scripting). */
  public String execPrimary(String cmd) {
    clearPendingMarksIfReset(cmd);
    String clipVerb = PrimaryParser.parse(cmd).verb;
    if (clipVerb.equals("CUT") || clipVerb.equals("PASTE")) {
      String gapErr = foldGaps(); // message-row marks become regular prefix marks
      if (!gapErr.isEmpty()) { say(gapErr, true); frame.setStatus(gapErr, true); return gapErr; }
      if (clipVerb.equals("PASTE")) foldMarkers();
      ClipResult res = runClip(cmd, clipVerb);
      if (res.ok) panel.getPrefixEdits().clear();
      repositionFindMark();
      frame.refreshHeader(buf);
      panel.repaint();
      say(res.message, !res.ok);
      frame.setStatus(res.message, !res.ok); // keep the error colour (say would be reset)
      return res.message;
    }
    // ISPF: in MOVE/COPY pending mode FIND and LOCATE still run, CHANGE may
    // not change data until the copy/move completes
    if (isChangeVerb(PrimaryParser.parse(cmd).verb)
        && PendingCopyMove.blocksChange(panel.getPrefixEdits())) {
      say(PendingCopyMove.MESSAGE, true);
      frame.setStatus(PendingCopyMove.MESSAGE, true);
      return PendingCopyMove.MESSAGE;
    }
    String hi = tryHiLite(cmd);
    if (hi != null) {
      say(hi, false);
      frame.setStatus(hi);
      return hi;
    }
    Handled tr = tryTree(cmd);
    if (tr != null) {
      say(tr.message, !tr.ok);
      frame.setStatus(tr.message, !tr.ok);
      return tr.message;
    }
    Handled st = tryStructure(cmd);
    if (st != null) {
      say(st.message, !st.ok);
      frame.setStatus(st.message, !st.ok);
      return st.message;
    }
    int oldTop = buf.getTopLine(), oldLeft = buf.getLeftCol();
    int execWidth = panel.getWidth() > 0 ? panel.visibleCols() : 72;
    // the scroll commands (LEFT/RIGHT) align to the cursor only on a data cell
    buf.setCursorOnData(panel.isCursorOnData());
    PrimaryEngine.Outcome o = primaryEngine.exec(buf, cmd, pageLines(), execWidth);
    applyOutcomeHighlight(o);
    // END is the same command as F3: it owns its save-before-exit popup (and
    // may keep the editor open), so it is not announced like a normal outcome
    if (o.requestExit) { end(); return ""; }
    if (isSaveCmd(cmd)) { SaveResult r = doSave(); o.ok = r.ok; o.message = r.msg; }
    if (isScrollVerb(cmd) && !skipKeepPos(cmd, oldTop, oldLeft, pageLines(), execWidth)) keepScreenPos(oldTop, oldLeft);
    if (o.cancelExit) { if (!cancel()) o.message = CANCEL_DECLINED_MESSAGE; }
    frame.refreshHeader(buf);
    panel.repaint();
    say(o.message, !o.ok);
    frame.setStatus(o.message, !o.ok); // Outcome errors stay red in the status bar
    if (o.locked) { // VIEW: comando rifiutato, tastiera bloccata (messaggio specifico)
      lock.lock(readOnlyReason());
      panel.setKeyboardLocked(true);
      say(o.message, true);
    }
    return o.message;
  }

  /** Execute pending prefix map programmatically. */
  public String execPrefixes(Map<Integer, String> m) {
    PrefixEngine.Result r = prefixEngine.apply(buf, m, splitRow(), panel.getGridCol(),
        teAreaRows());
    panel.getPrefixEdits().clear();
    panel.getPrefixEdits().putAll(r.pending); // marks still waiting for target/partner stay
    panel.setPrefixTyping(false);
    panel.setPlaceTyping(false);
    panel.setMarkerTyping(false);
    panel.setRulerTyping(false);
    panel.setBndsTyping(false);
    panel.setTabsTyping(false);
    panel.setMaskTyping(false);
    resyncHiddenCursor();
    if (r.cursorRow >= 0) {
      if (r.caretOnBnds) caretOnBndsRow(r.cursorRow, r.cursorCol);
      else syncGridCursor(r.cursorRow, r.cursorCol);
    }
    repositionFindMark();
    frame.refreshHeader(buf);
    panel.repaint();
    say(r.message, !r.ok);
    if (r.locked) {
      lock.lock(readOnlyReason());
      panel.setKeyboardLocked(true);
      say(r.message, true);
    }
    return r.message;
  }

  /**
   * RESET/RES toglie i comandi di riga in sospeso solo quando l'operando
   * COMMAND e' selezionato (esplicito, ALL o RESET senza operandi). Un RESET
   * CHANGE/HIDE/EXCLUDED non deve buttare via i comandi digitati.
   */
  private void clearPendingMarksIfReset(String cmd) {
    PrimaryParser.Cmd pc = PrimaryParser.parse(cmd);
    if (!pc.verb.equals("RESET") && !pc.verb.equals("RES")) return;
    ResetSpec r = ResetSpec.parse(pc.args).resolve(buf);
    if (r.error != null) return; // operando non valido: le marche restano per correggerle
    if (r.command) {
      clearPrefixInRange(r);
      panel.setPrefixTyping(false);
      panel.setPlaceTyping(false);
      panel.setMarkerTyping(false);
      panel.setRulerTyping(false);
      panel.setBndsTyping(false);
      panel.setTabsTyping(false);
      panel.setMaskTyping(false);
      panel.repaint();
    }
    if (r.excluded) clearInRange(panel.getPlaceEdits(), r); // le righe escluse tornano visibili
    if (r.special) { clearInRange(panel.getTabsEdits(), r); clearInRange(panel.getMaskEdits(), r); }
  }

  /** Pulisce i comandi di riga in sospeso dentro il range del RESET. */
  private void clearPrefixInRange(ResetSpec r) {
    int from = Math.max(0, r.from);
    int to = Math.min(buf.size() - 1, r.to);
    panel.getPrefixEdits().keySet().removeIf(k -> k >= from && k <= to);
    panel.getPlaceEdits().keySet().removeIf(k -> k >= from && k <= to);
    panel.getTabsEdits().keySet().removeIf(k -> k >= from && k <= to);
    panel.getMaskEdits().keySet().removeIf(k -> k >= from && k <= to);
    if (from <= 0) panel.setTopMarkEdit("");
    if (to >= buf.size() - 1) panel.setBotMarkEdit("");
  }

  /** Toglie le bozze di riga di una mappa dentro il range del RESET. */
  private void clearInRange(Map<Integer, String> edits, ResetSpec r) {
    int from = Math.max(0, r.from);
    int to = Math.min(buf.size() - 1, r.to);
    edits.keySet().removeIf(k -> k >= from && k <= to);
  }

  /**
   * Stores a pending line command on {@code row}. A blank cell (empty or only
   * spaces) is not a command: it is dropped automatically, so it can never halt
   * the valid commands typed on the other rows.
   */
  private void setPrefixEdit(int row, String cmd) {
    if (cmd == null || cmd.trim().isEmpty()) panel.getPrefixEdits().remove(row);
    else panel.getPrefixEdits().put(row, cmd);
  }

  /**
   * Expand line commands typed on excluded-lines messages into row-level ops
   * (GapCommands) and merge them into the prefix map, consuming the message
   * marks. Any invalid/unsupported command halts the batch exactly like a bad
   * prefix cell: the marks stay where they are and nothing runs.
   *
   * @return "" when everything is fine, else the red error message.
   */
  /** Fold the line commands typed on the virtual =TABS> rows (D/DELETE removes
   *  the row, never the line below it). Returns an error message, "" when ok. */
  private String foldTabs() {
    Map<Integer, String> edits = panel.getTabsEdits();
    panel.setTabsTyping(false);
    tabsFoldMessage = "";
    if (edits.isEmpty()) return "";
    // validate every mark first: an invalid command keeps all of them
    for (Map.Entry<Integer, String> e : edits.entrySet()) {
      String cmd = e.getValue() == null ? "" : e.getValue().trim().toUpperCase();
      if (cmd.isEmpty() || cmd.equals("D") || cmd.equals("DELETE") || cmd.equals("DEL")) continue;
      return "Invalid TABS line command '" + e.getValue().trim() + "'";
    }
    for (Map.Entry<Integer, String> e : new ArrayList<>(edits.entrySet())) {
      int row = e.getKey();
      String cmd = e.getValue() == null ? "" : e.getValue().trim().toUpperCase();
      edits.remove(row);
      if (cmd.isEmpty() || row < 0 || row >= buf.size() || !buf.isTabsAbove(row)) continue;
      buf.setTabsAbove(row, false);
      tabsFoldMessage = "TABS line removed";
      if (panel.isOnTabs() && panel.getTabsRow() == row) {
        panel.clearMarkers();
        panel.setInPrefix(false);
        panel.setGridRow(row);
        panel.setGridCol(0);
      }
    }
    return "";
  }

  /** Fold the line commands typed on the virtual =MASK> rows (D/DELETE removes
   *  the row, never the line below it). The mask definition stays in the
   *  profile; removing the row without Enter discards the pending draft.
   *  Returns an error message, "" when ok. */
  private String foldMask() {
    Map<Integer, String> edits = panel.getMaskEdits();
    panel.setMaskTyping(false);
    maskFoldMessage = "";
    if (edits.isEmpty()) return "";
    for (Map.Entry<Integer, String> e : edits.entrySet()) {
      String cmd = e.getValue() == null ? "" : e.getValue().trim().toUpperCase();
      if (cmd.isEmpty() || cmd.equals("D") || cmd.equals("DELETE") || cmd.equals("DEL")) continue;
      return "Invalid MASK line command '" + e.getValue().trim() + "'";
    }
    for (Map.Entry<Integer, String> e : new ArrayList<>(edits.entrySet())) {
      int row = e.getKey();
      String cmd = e.getValue() == null ? "" : e.getValue().trim().toUpperCase();
      edits.remove(row);
      if (cmd.isEmpty() || row < 0 || row >= buf.size() || !buf.isMaskAbove(row)) continue;
      buf.setMaskAbove(row, false);
      buf.getProfile().mask.resetDraft(); // no Enter: the previous definition wins
      maskFoldMessage = "MASK line removed";
      if (panel.isOnMask() && panel.getMaskRow() == row) {
        panel.clearMarkers();
        panel.setInPrefix(false);
        panel.setGridRow(row);
        panel.setGridCol(0);
      }
    }
    return "";
  }

  /** Fold the line commands typed on the virtual =COLS> rows (D/DELETE removes
   *  the row, never the line below it). Returns an error message, "" when ok. */
  private String foldRuler() {
    Map<Integer, String> edits = panel.getRulerEdits();
    panel.setRulerTyping(false);
    rulerFoldMessage = "";
    if (edits.isEmpty()) return "";
    for (Map.Entry<Integer, String> e : edits.entrySet()) {
      String cmd = e.getValue() == null ? "" : e.getValue().trim().toUpperCase();
      if (cmd.isEmpty() || cmd.equals("D") || cmd.equals("DELETE") || cmd.equals("DEL")) continue;
      return "Invalid COLS line command '" + e.getValue().trim() + "'";
    }
    for (Map.Entry<Integer, String> e : new ArrayList<>(edits.entrySet())) {
      int row = e.getKey();
      String cmd = e.getValue() == null ? "" : e.getValue().trim().toUpperCase();
      edits.remove(row);
      if (cmd.isEmpty() || row < 0 || row >= buf.size() || !buf.isRulerAbove(row)) continue;
      buf.setRulerAbove(row, false);
      rulerFoldMessage = "COLS line removed";
      if (panel.isOnRuler() && panel.getRulerRow() == row) {
        panel.clearMarkers();
        panel.setInPrefix(false);
        panel.setGridRow(row);
        panel.setGridCol(0);
      }
    }
    return "";
  }

  /** Fold the line commands typed on the virtual =BNDS> rows (D/DELETE removes
   *  the row, never the line below it). The bounds definition stays in the
   *  profile. Returns an error message, "" when ok. */
  private String foldBnds() {
    Map<Integer, String> edits = panel.getBndsEdits();
    panel.setBndsTyping(false);
    bndsFoldMessage = "";
    if (edits.isEmpty()) return "";
    for (Map.Entry<Integer, String> e : edits.entrySet()) {
      String cmd = e.getValue() == null ? "" : e.getValue().trim().toUpperCase();
      if (cmd.isEmpty() || cmd.equals("D") || cmd.equals("DELETE") || cmd.equals("DEL")) continue;
      return "Invalid BNDS line command '" + e.getValue().trim() + "'";
    }
    for (Map.Entry<Integer, String> e : new ArrayList<>(edits.entrySet())) {
      int row = e.getKey();
      String cmd = e.getValue() == null ? "" : e.getValue().trim().toUpperCase();
      edits.remove(row);
      if (cmd.isEmpty() || row < 0 || row >= buf.size() || !buf.isBndsAbove(row)) continue;
      buf.setBndsAbove(row, false);
      bndsFoldMessage = "BNDS line removed";
      if (panel.isOnBnds() && panel.getBndsRow() == row) {
        panel.clearMarkers();
        panel.setInPrefix(false);
        panel.setGridRow(row);
        panel.setGridCol(0);
      }
    }
    return "";
  }

  private String serviceFoldMessage() {
    if (!maskFoldMessage.isEmpty()) return maskFoldMessage;
    if (!bndsFoldMessage.isEmpty()) return bndsFoldMessage;
    if (!rulerFoldMessage.isEmpty()) return rulerFoldMessage;
    return tabsFoldMessage;
  }

  private String foldGaps() {    Map<Integer, String> edits = panel.getPlaceEdits();
    panel.setPlaceTyping(false); // Enter ends the typing phase everywhere
    if (edits.isEmpty()) return "";
    RowFlags ex = RowFlags.of(buf);
    Map<Integer, String> add = new HashMap<>();
    for (Map.Entry<Integer, String> e : edits.entrySet()) {
      int first = e.getKey();
      if (first < 0 || first >= buf.size() || !ex.excluded(first)) continue; // run gone (undo/RESET): stale
      int last = VisibleLines.runEnd(ex, first, buf.size());
      GapCommands.Expansion x = GapCommands.expand(first, last, e.getValue());
      if (!x.ok) return x.message; // keep every mark, run nothing
      add.putAll(x.ops);
    }
    edits.clear(); // consumed: the expansion takes over as normal prefix marks
    panel.getPrefixEdits().putAll(add);
    return "";
  }

  /** Marks that wait on hidden rows move back to their placeholder field: the
   *  message row is where they stay visible and fixable. */
  private void rerouteHiddenPending() {
    Map<Integer, String> pend = panel.getPrefixEdits();
    if (pend.isEmpty()) return;
    RowFlags ex = RowFlags.of(buf);
    Map<Integer, String> all = new HashMap<>(pend);
    for (Map.Entry<Integer, String> e : all.entrySet()) {
      int k = e.getKey();
      if (k < 0 || k >= buf.size() || !ex.excluded(k)) continue; // visible row: stays a prefix mark
      int s = VisibleLines.runStart(ex, k, buf.size());
      if (s < 0) continue;
      pend.remove(k);
      panel.getPlaceEdits().putIfAbsent(s, e.getValue()); // one field per block
    }
  }

  /** Enter anywhere on the command row: pending prefixes first, then the primary commands. */
  private void doCommandEnter() {
    completeScrollField(); // P/H/C/... -> full value on Enter
    String line = frame.getCommandText();
    if (line.equals("=") && !lastCommand.isEmpty()) line = lastCommand;
    String verb = PrimaryParser.parse(line).verb;
    // RETRIEVE proposes (never runs) an earlier command and is not itself recorded
    if (verb.equals("RETRIEVE") || verb.equals("RETR")) { doRetrieve(line); return; }
    if (!line.isEmpty()) { lastCommand = line; history.add(line); }
    try { ScrollPref.save(frame.getScrollText()); } catch (Exception ignored) { /* prefs best-effort */ }
    // a bare Enter on the command row also ends an open TE text entry area
    // (ISPF: "To end text entry mode: Press Enter")
    if (line.trim().isEmpty() && buf.isEditable() && TextEntry.area(buf) != null) {
      TextEntry.Enter te = TextEntry.enter(buf, -1, buf.getProfile().leftBound,
          buf.getProfile().rightBound);
      if (te != null) {
        frame.refreshHeader(buf);
        syncGridCursor(te.row, te.col);
        repositionFindMark();
        say(te.message, false);
        panel.repaint();
        return;
      }
    }
    // Several primary commands on one line, separated by ';' (clone extension):
    // they run left to right on the same buffer, in the order typed. The history
    // keeps the whole line, so RETRIEVE and '=' give it back as it was typed.
    List<String> parts = PrimaryParser.splitCommands(line);
    if (parts.isEmpty()) { execCommandPart("", true); return; } // pending marks only
    // A RESET anywhere on the line drops the waiting line commands before they
    // run, exactly like a RESET typed alone.
    for (String p : parts) clearPendingMarksIfReset(p);
    boolean first = true;
    for (String p : parts) {
      if (!execCommandPart(p, first)) break;
      first = false;
    }
  }

  /**
   * One primary command of the command line: one segment of a {@code ;}
   * sequence, or the whole line when there is no separator.
   *
   * @param c     the command text (already trimmed)
   * @param first true for the first segment: the pending line commands and the
   *              virtual-row/mask edits run once, before it
   * @return true when the next segment of the sequence may run
   */
  private boolean execCommandPart(String c, boolean first) {
    String verb = PrimaryParser.parse(c).verb;
    // CUT/PASTE consume the pending C/CC/M/MM (or A/B/O/OO) marks themselves:
    // intercept before the normal prefix execution runs them in place.
    if (verb.equals("CUT") || verb.equals("PASTE")) return handleClipCommand(c, verb);
    // COPY [path] [AFTER|BEFORE label] [CHARSET nome]: copia un file DENTRO il
    // buffer, alla label o alle marche A/B (come ISPF, non e' un salvataggio).
    if (verb.equals("COPY")) return handleCopyCommand(c);
    // CREATE/REPLACE [path] [labela labelb] [CHARSET nome]: scrivono le righe
    // selezionate (C/M o range) in un file; CREATE non sovrascrive.
    if (verb.equals("CREATE") || verb.equals("REPLACE"))
      return handleCreateCommand(c, verb.equals("REPLACE"));
    // pending prefixes run once, before the first primary command of the line
    String waitMsg = "";
    if (first) {
      // marker A/B copy-move targets fold into the row map (sentinel rows -1/size);
      // I[n] inserts run in applyMarkers below
      foldMarkers();
      panel.setPrefixTyping(false); // Enter ends the typing phase: line commands right-align
      panel.setMarkerTyping(false); // Top/Bottom commands right-align too
      // line commands typed on excluded-lines messages expand to the whole block;
      // a bad one halts the batch right here, keeping every mark for fixing
      String gapErr = foldGaps();
      if (!gapErr.isEmpty()) {
        say(gapErr, true);
        panel.requestFocusInWindow();
        return false;
      }
      // =TABS> line commands (D/DELETE) typed on the virtual rows
      String tabsErr = foldTabs();
      if (!tabsErr.isEmpty()) {
        say(tabsErr, true);
        panel.requestFocusInWindow();
        return false;
      }
      // =COLS> line commands (D/DELETE) typed on the virtual rows
      String rulerErr = foldRuler();
      if (!rulerErr.isEmpty()) {
        say(rulerErr, true);
        panel.requestFocusInWindow();
        return false;
      }
      // =BNDS> line commands (D/DELETE) typed on the virtual rows
      String bndsErr = foldBnds();
      if (!bndsErr.isEmpty()) {
        say(bndsErr, true);
        panel.requestFocusInWindow();
        return false;
      }
      // =MASK> line commands (D/DELETE) typed on the virtual row
      String maskErr = foldMask();
      if (!maskErr.isEmpty()) {
        say(maskErr, true);
        panel.requestFocusInWindow();
        return false;
      }
      // Enter confirms the mask text (draft -> defined), like ISPF
      buf.getProfile().mask.commit();
      // pending prefixes are executed first (ISPF order), then primary; marks still
      // waiting for a target (or a partner mark) stay in the prefix area
      if (!panel.getPrefixEdits().isEmpty()) {
        PrefixEngine.Result r = prefixEngine.apply(buf, new HashMap<>(panel.getPrefixEdits()),
            splitRow(), panel.getGridCol(), teAreaRows());
        panel.getPrefixEdits().clear();
        panel.getPrefixEdits().putAll(r.pending);
        rerouteHiddenPending(); // waiting marks on hidden rows go back to their message row
        resyncHiddenCursor();
        frame.refreshHeader(buf);
        panel.repaint();
        if (r.halted) { // bad cell: nothing ran, every mark stays for fixing
          if (r.locked) {
            lock.lock(readOnlyReason());
            panel.setKeyboardLocked(true);
          }
          say(r.message, true);
          panel.requestFocusInWindow();
          return false;
        }
        if (!r.pending.isEmpty()) waitMsg = r.message;
        if (r.cursorRow >= 0) {
          if (r.caretOnMask) caretOnMaskRow(r.cursorRow, r.cursorCol);
          else if (r.caretOnTabs) caretOnTabsRow(r.cursorRow, r.cursorCol);
          else if (r.caretOnBnds) caretOnBndsRow(r.cursorRow, r.cursorCol);
          else syncGridCursor(r.cursorRow, r.cursorCol);
        }
        repositionFindMark(); // line commands may have inserted/deleted rows
      }
      // marker prefix edits (Top/Bottom of Data) execute on the same Enter
      if (!panel.getTopMarkEdit().isEmpty() || !panel.getBotMarkEdit().isEmpty()) {
        PrefixEngine.Result mr = prefixEngine.applyMarkers(buf, panel.getTopMarkEdit(), panel.getBotMarkEdit(), teAreaRows());
        if (mr.locked) { // VIEW: rifiutato, la marca resta per la correzione
          lock.lock(readOnlyReason());
          panel.setKeyboardLocked(true);
          say(mr.message, true);
          frame.refreshHeader(buf);
          panel.repaint();
          panel.requestFocusInWindow();
          return false;
        }
        if (!mr.ok) { say(mr.message, true); frame.refreshHeader(buf); panel.repaint(); panel.requestFocusInWindow(); return false; }
        panel.setTopMarkEdit(""); panel.setBotMarkEdit("");
        syncMarkerCursor();
        repositionFindMark(); // I[n] at Top/Bottom shifts the rows
      }
    }
    String hi = tryHiLite(c);
    if (hi != null) {
      frame.setCmdRow("", frame.getScrollText());
      say(hi, false);
      frame.setStatus(hi);
      caretToCommand();
      return true;
    }
    // TREE / JTREE open a window with the PERFORM call tree
    Handled tr = tryTree(c);
    if (tr != null) {
      frame.setCmdRow("", frame.getScrollText());
      say(tr.message, !tr.ok);
      frame.setStatus(tr.message, !tr.ok);
      caretToCommand();
      return false; // a window command ends the sequence
    }
    // STRUCT / STRUCTURE show the record layout of a COBOL copybook
    Handled st = tryStructure(c);
    if (st != null) {
      frame.setCmdRow("", frame.getScrollText());
      say(st.message, !st.ok);
      frame.setStatus(st.message, !st.ok);
      caretToCommand();
      return false; // a window command ends the sequence
    }
    // HELP/? shows the key-help popup (same as F1) instead of a long status message
    if (verb.equals("HELP") || verb.equals("?")) {
      frame.setCmdRow("", frame.getScrollText());
      caretToCommand();
      help();
      return false; // a modal command ends the sequence
    }
    // MODEL [n|CxR] changes the terminal size after startup, exactly like
    // --model but live; the Screen menu follows and the chosen size persists.
    if (verb.equals("MODEL")) {
      applyModelCommand(PrimaryParser.parse(c));
      return false;
    }
    // START [FB [n]] [charset]: un nuovo tab vuoto in questa finestra, che
    // eredita formato, LRECL e charset dal tab attivo (comando di finestra
    // come MODEL, non del buffer).
    if (verb.equals("START")) {
      startCommand(PrimaryParser.parse(c));
      return false; // a new tab: the remaining commands would hit another buffer
    }
    // EDIT/VIEW [path] [V|VB|F|FB][n] [CHARSET nome]: un altro file in un tab,
    // come la sessione annidata di ISPF (qui la pila e' la barra dei tab).
    if (verb.equals("EDIT") || verb.equals("VIEW")) {
      editViewCommand(PrimaryParser.parse(c), verb.equals("VIEW"));
      return false; // the active buffer changes: stop here
    }
    // COMPARE [path]: diff di sola lettura fra il tab attivo e un file, con il
    // formato (testo/fixed), l'LRECL e il charset di lettura del tab.
    if (verb.equals("COMPARE")) {
      compareCommand(PrimaryParser.parse(c));
      return false; // a modal window ends the sequence
    }
    // REDO (estensione del clone, ISPF non lo ha): stesso percorso di Ctrl+Y,
    // con denyIfReadOnly e afterUndoRedo. Il motore lo riconosce comunque come
    // fallback testabile, ma qui serve il refresh della griglia e del titolo.
    if (verb.equals("REDO")) {
      frame.setCmdRow("", frame.getScrollText());
      boolean editable = buf.isEditable();
      doRedo();
      caretToCommand();
      return editable; // VIEW: REDO is denied and the keyboard is locked
    }
    int oldTop = buf.getTopLine(), oldLeft = buf.getLeftCol();
    int execWidth = Math.max(10, panel.visibleCols());
    // the scroll commands (LEFT/RIGHT) align to the cursor only on a data cell
    buf.setCursorOnData(panel.isCursorOnData());
    PrimaryEngine.Outcome o = primaryEngine.exec(buf, c, pageLines(), execWidth);
    if (isScrollVerb(c) && !skipKeepPos(c, oldTop, oldLeft, pageLines(), execWidth)) keepScreenPos(oldTop, oldLeft);
    handleOutcome(c, o);
    // a D typed on a service row reports the removal even with an empty command
    String foldMsg = c.trim().isEmpty() ? serviceFoldMessage() : "";
    if (!foldMsg.isEmpty()) say(foldMsg, false);
    // empty command line: the still-waiting warning is the message that matters
    if (!waitMsg.isEmpty() && (o.message == null || o.message.trim().isEmpty())) say(waitMsg, true);
    frame.setCmdRow("", frame.getScrollText());
    if (c.isEmpty()) panel.requestFocusInWindow(); // nothing typed: only the pending marks ran
    else caretToCommand();                        // the command is consumed: cursor on the command row
    // a failed segment (invalid command/operand), END/CANCEL and a VIEW denial
    // stop the sequence: the next command would run on a half-done state
    return o.ok && !o.requestExit && !o.cancelExit && !o.locked;
  }

  /**
   * MODEL [n|CxR]: no operand reports the current size, a 3270 model number
   * (2..5) or a CxR size inside the supported range applies it at once. The
   * selected geometry is stored, so the custom size survives a restart and is
   * replaced by (or disappears in favour of) a standard model. Invalid values
   * keep the screen as it is and report a red message.
   */
  private void applyModelCommand(PrimaryParser.Cmd p) {
    String msg;
    boolean ok = true;
    if (p.args.size() > 1) {
      ok = false;
      msg = "Invalid MODEL (one value)";
    } else if (p.args.isEmpty()) {
      msg = "MODEL " + frame.getGeometry().label();
    } else {
      ScreenGeometry g = ScreenGeometry.parse(p.args.get(0));
      if (g == null) {
        ok = false;
        msg = "Invalid MODEL '" + p.args.get(0) + "' (2..5 or CxR, "
            + ScreenGeometry.MIN_COLS + ".." + ScreenGeometry.MAX_COLS + " x "
            + ScreenGeometry.MIN_ROWS + ".." + ScreenGeometry.MAX_ROWS + ")";
      } else {
        g.save(); // the chosen size is the one restored at the next start
        frame.applyGeometry(g);
        panel.requestFocusInWindow();
        msg = "MODEL " + g.label();
      }
    }
    frame.setCmdRow("", frame.getScrollText());
    say(msg, !ok);
    frame.setStatus(msg, !ok);
    caretToCommand();
  }

  /**
   * START [FB [n]] [charset]: apre un tab vuoto nella finestra corrente.
   *
   * <p>Senza argomenti eredita formato, LRECL e charset dal tab attivo;
   * {@code V}/{@code VB} forza il testo e {@code F}/{@code FB} i record fissi
   * (attributo del file, non modificabile), con LRECL 80 se il numero manca.
   * Il charset esplicito segue le regole del formato, quello ereditato viene
   * rivalidato: un valore non ammesso e' un errore in status bar e nessun tab
   * viene creato.
   */
  private void startCommand(PrimaryParser.Cmd p) {
    boolean currentFixed = buf.isFixedLrecl();
    String inheritedCharset = currentFixed ? buf.getReadCharset() : charsetSave;
    StartSpec.Resolved r = StartSpec.parse(p.args)
        .resolve(currentFixed, buf.getLrecl(), inheritedCharset);
    frame.setCmdRow("", frame.getScrollText());
    if (!r.ok()) {
      say(r.error, true);
      caretToCommand();
      return;
    }
    Buffer nb = new Buffer();
    nb.setDatasetName("");
    nb.setReadCharset(r.charset.name());
    if (r.fixed) nb.setFixedLrecl(r.lrecl); // attributo del file: non cambia piu'
    else nb.setLrecl(r.lrecl);
    nb.getProfile().leftBound = 1;
    nb.getProfile().rightBound = r.lrecl;
    addTab(nb, null);
    // sempre, non solo con un charset esplicito: addTab parte dalle preferenze
    // globali e non erediterebbe i charset del tab di partenza (per i fixed
    // allinea anche Charset Hex, FIND X'..' e i nibble del pannello).
    applyOpeningCharset(r.charset, r.fixed ? r.charset : null);
    applyLanguage(LanguagePref.load());
    frame.refreshHeader(buf);
    say("Started " + TabLabel.NONAME + " (" + r.describe() + ")", false);
    focusCommandStart();
  }

  /**
   * CUT/PASTE from the command row: their marks are consumed here, not run in
   * place. @return true when the command succeeded (a sequence may continue)
   */
  private boolean handleClipCommand(String cmd, String verb) {
    if (verb.equals("PASTE") && denyIfReadOnly("PASTE")) {
      frame.setCmdRow("", frame.getScrollText());
      caretToCommand();
      return false;
    }
    String gapErr = foldGaps(); // message-row marks become regular prefix marks
    if (!gapErr.isEmpty()) {
      say(gapErr, true);
      frame.setStatus(gapErr, true);
      panel.requestFocusInWindow();
      return false;
    }
    // A/B targets on Top/Bottom of Data are folded inside runClip, after the
    // pending block has been closed: the marker edits stay put when PASTE fails.
    ClipResult res = runClip(cmd, verb);
    if (res.ok) {
      // solo un comando riuscito consuma le marche: su errore restano per la correzione
      panel.getPrefixEdits().clear();
      panel.getPlaceEdits().clear(); // CUT/PASTE consume every pending line command
      panel.setTopMarkEdit(""); panel.setBotMarkEdit("");
    }
    resyncHiddenCursor();
    frame.setCmdRow("", frame.getScrollText());
    if (res.ok && res.cursorRow >= 0) syncGridCursor(res.cursorRow, 0);
    else caretToCommand();
    repositionFindMark();
    frame.refreshHeader(buf);
    panel.repaint();
    say(res.message, !res.ok);
    frame.setStatus(res.message, !res.ok); // keep the error colour (say would be reset)
    return res.ok;
  }

  private static final class ClipResult { boolean ok; String message = ""; int cursorRow = -1; }

  /** Core CUT/PASTE: reads the pending marks from the panel and mutates the buffer. */
  private ClipResult runClip(String cmd, String verb) {
    ClipResult res = new ClipResult();
    if (verb.equals("PASTE") && !buf.isEditable()) {
      // VIEW o bloccato: incollare riscriverebbe il file
      denyIfReadOnly("PASTE");
      res.ok = false;
      res.message = readOnlyDenied("PASTE");
      return res;
    }
    PrimaryParser.Cmd p = PrimaryParser.parse(cmd);
    // Un blocco pendente (I[n]/TS/TE) va chiuso prima: le righe si spostano,
    // quindi le marche vengono riancorate alle Line e solo dopo riconvertite.
    Map<Integer, String> marks = PrefixEngine.closePendingAndRemap(
        buf, new HashMap<>(panel.getPrefixEdits()));
    // A on Top of Data / B on Bottom of Data are paste targets too: fold them
    // only now, on the consolidated buffer, so their sentinel index is right.
    if (verb.equals("PASTE"))
      PrefixEngine.foldMarkerTargets(marks, panel.getTopMarkEdit(), panel.getBotMarkEdit(), buf.size());
    panel.getPrefixEdits().clear();
    // i sentinelli di bordo non sono righe: restano fuori dal campo di prefisso
    for (Map.Entry<Integer, String> e : marks.entrySet())
      if (e.getKey() != null && e.getKey() >= 0 && e.getKey() < buf.size())
        panel.getPrefixEdits().put(e.getKey(), e.getValue());
    try {
      ClipStore store = ClipStore.defaultStore();
      ClipService.Result sr = verb.equals("CUT")
          ? ClipService.cut(buf, CutSpec.parse(p.args), marks, store)
          : ClipService.paste(buf, PasteSpec.parse(p.args), marks, store);
      res.ok = sr.ok;
      res.message = sr.message;
      res.cursorRow = sr.cursorRow;
      if (res.ok && res.cursorRow >= 0) buf.setCursorRow(res.cursorRow);
    } catch (RuntimeException ex) {
      res.ok = false;
      res.message = "Clipboard error: " + ex.getMessage();
    }
    return res;
  }

  /**
   * COPY dalla command row: le marche A/B vengono consumate qui, non eseguite
   * in place. Come PASTE, un errore lascia le marche per la correzione.
   */
  private boolean handleCopyCommand(String cmd) {
    if (denyIfReadOnly("COPY")) {
      frame.setCmdRow("", frame.getScrollText());
      caretToCommand();
      return false;
    }
    String gapErr = foldGaps();
    if (!gapErr.isEmpty()) {
      say(gapErr, true);
      frame.setStatus(gapErr, true);
      panel.requestFocusInWindow();
      return false;
    }
    CopyResult res = runCopy(cmd);
    if (res.cancelled) {
      frame.setCmdRow("", frame.getScrollText());
      caretToCommand();
      return false;
    }
    if (res.ok) {
      panel.getPrefixEdits().clear();
      panel.getPlaceEdits().clear();
      panel.setTopMarkEdit(""); panel.setBotMarkEdit("");
    }
    resyncHiddenCursor();
    frame.setCmdRow("", frame.getScrollText());
    if (res.ok && res.cursorRow >= 0) syncGridCursor(res.cursorRow, 0);
    else caretToCommand();
    repositionFindMark();
    frame.refreshHeader(buf);
    panel.repaint();
    say(res.message, !res.ok);
    frame.setStatus(res.message, !res.ok);
    return res.ok;
  }

  private static final class CopyResult {
    boolean ok; boolean cancelled; String message = ""; int cursorRow = -1;
  }

  /**
   * Core COPY: legge il file di origine (testo, con il charset del tab o quello
   * esplicito), chiude l'eventuale blocco pendente e delega l'inserimento a
   * {@link CopyService}, che valida tutto prima di modificare il buffer.
   */
  private CopyResult runCopy(String cmd) {
    CopyResult res = new CopyResult();
    CopySpec spec = CopySpec.parse(PrimaryParser.parse(cmd).args);
    if (!spec.ok()) {
      res.message = spec.error;
      return res;
    }
    Path target;
    if (spec.path == null) {
      target = chooseCopyFile();
      if (target == null) { res.cancelled = true; return res; }
    } else {
      target = PathRef.resolve(spec.path, PathRef.baseFor(file));
      if (target == null) {
        res.message = "Invalid path '" + spec.path + "'";
        return res;
      }
      if (!Files.exists(target)) {
        res.message = "File not found: " + target;
        return res;
      }
      if (!Files.isRegularFile(target)) {
        res.message = "Not a file: " + target;
        return res;
      }
    }
    Charset cs = spec.charset != null ? spec.charset
        : charsetForName(buf.getReadCharset(), java.nio.charset.StandardCharsets.ISO_8859_1);
    DiffSource.Result src = DiffSource.read(target, cs, 0);
    if (src.tooLarge) {
      res.message = "File too large to copy";
      return res;
    }
    if (!src.ok()) {
      res.message = "Cannot read file: " + (src.error == null ? "" : src.error);
      return res;
    }
    // un blocco pendente (I[n]/TS/TE) va chiuso prima: le righe si spostano,
    // quindi le marche vengono riancorate alle Line e solo dopo riconvertite.
    Map<Integer, String> marks = PrefixEngine.closePendingAndRemap(
        buf, new HashMap<>(panel.getPrefixEdits()));
    panel.getPrefixEdits().clear();
    for (Map.Entry<Integer, String> e : marks.entrySet())
      if (e.getKey() != null && e.getKey() >= 0 && e.getKey() < buf.size())
        panel.getPrefixEdits().put(e.getKey(), e.getValue());
    String name = target.getFileName() == null ? target.toString()
        : target.getFileName().toString();
    CopyService.Result cr = CopyService.copy(buf, src.lines, spec, marks, name);
    res.ok = cr.ok;
    res.message = cr.message;
    res.cursorRow = cr.cursorRow;
    if (res.ok && cr.cursorRow >= 0) buf.setCursorRow(cr.cursorRow);
    return res;
  }

  /** File chooser di COPY: null su Cancel (nessuna riga copiata). */
  private Path chooseCopyFile() {
    FileDialog d = new FileDialog(frame, Messages.get("file.dialog.copy"), FileDialog.LOAD);
    d.setDirectory(startDir());
    placeOnCallerScreen(d);
    d.setVisible(true);
    if (d.getFile() == null) return null;
    return Path.of(d.getDirectory(), d.getFile());
  }

  /**
   * CREATE/REPLACE dalla command row: le marche C/CC/M/MM vengono consumate
   * qui. Un errore lascia le marche per la correzione, un successo le toglie.
   */
  private boolean handleCreateCommand(String cmd, boolean replace) {
    String gapErr = foldGaps();
    if (!gapErr.isEmpty()) {
      say(gapErr, true);
      frame.setStatus(gapErr, true);
      panel.requestFocusInWindow();
      return false;
    }
    CreateResult res = runCreate(cmd, replace);
    if (res.cancelled) {
      frame.setCmdRow("", frame.getScrollText());
      caretToCommand();
      return false;
    }
    if (res.ok) {
      panel.getPrefixEdits().clear();
      panel.getPlaceEdits().clear();
      panel.setTopMarkEdit(""); panel.setBotMarkEdit("");
    }
    resyncHiddenCursor();
    frame.setCmdRow("", frame.getScrollText());
    if (res.ok && res.cursorRow >= 0) syncGridCursor(res.cursorRow, 0);
    else caretToCommand();
    repositionFindMark();
    frame.refreshHeader(buf);
    panel.repaint();
    say(res.message, !res.ok);
    frame.setStatus(res.message, !res.ok);
    return res.ok;
  }

  private static final class CreateResult {
    boolean ok; boolean cancelled; String message = ""; int cursorRow = -1;
  }

  /**
   * Core CREATE/REPLACE: valida il target (non il file corrente, non aperto in
   * EDIT altrove), risolve la selezione e scrive il nuovo file in modo atomico.
   * Con le marche M/MM le righe vengono tolte dal buffer solo dopo una
   * scrittura riuscita.
   */
  private CreateResult runCreate(String cmd, boolean replace) {
    CreateResult res = new CreateResult();
    String verb = replace ? "REPLACE" : "CREATE";
    CreateSpec spec = CreateSpec.parse(PrimaryParser.parse(cmd).args);
    if (!spec.ok()) {
      res.message = spec.error;
      return res;
    }
    Path target;
    if (spec.path == null) {
      target = chooseCreateFile(replace);
      if (target == null) { res.cancelled = true; return res; }
    } else {
      target = PathRef.resolve(spec.path, PathRef.baseFor(file));
      if (target == null) {
        res.message = "Invalid path '" + spec.path + "'";
        return res;
      }
    }
    String name = CreateService.datasetName(target);
    if (Files.isDirectory(target)) {
      res.message = "Not a file: " + target;
      return res;
    }
    Path id = FileStamp.identity(target);
    Path mine = active != null && active.identity != null
        ? active.identity : (file == null ? null : FileStamp.identity(file));
    if (id != null && mine != null && id.equals(mine)) {
      res.message = name + " is the current file - use SAVE";
      return res;
    }
    if (!replace && Files.exists(target)) {
      res.message = "CREATE: " + name + " already exists (use REPLACE)";
      return res;
    }
    Tab other = editingTab(target, active);
    if (other != null) {
      res.message = "Target is open for EDIT in another tab: " + name;
      return res;
    }
    if (openFiles != null && id != null && !openFiles.otherOwners(id).isEmpty()) {
      res.message = "Target is open for EDIT in another window: " + name;
      return res;
    }

    // un blocco pendente (I[n]/TS/TE) va chiuso prima: le righe si spostano,
    // quindi le marche vengono riancorate alle Line e solo dopo riconvertite.
    Map<Integer, String> marks = PrefixEngine.closePendingAndRemap(
        buf, new HashMap<>(panel.getPrefixEdits()));
    panel.getPrefixEdits().clear();
    for (Map.Entry<Integer, String> e : marks.entrySet())
      if (e.getKey() != null && e.getKey() >= 0 && e.getKey() < buf.size())
        panel.getPrefixEdits().put(e.getKey(), e.getValue());

    CreateService.Selection sel = CreateService.select(buf, spec, marks, verb);
    if (!sel.ok) {
      res.message = sel.error;
      return res;
    }
    if (sel.move && !buf.isEditable()) {
      res.message = verb + ": M marks are not available "
          + (buf.isLocked() ? "while locked (read-only)" : "in VIEW (read-only)");
      return res;
    }

    boolean fixed = buf.isFixedLrecl();
    Charset textCs = spec.charset != null ? spec.charset : saveCharset(charsetSave);
    Charset fixedCs = null;
    if (fixed) {
      if (spec.charset != null) {
        fixedCs = FixedCharsets.fixedValue(spec.charsetName);
        if (fixedCs == null) {
          res.message = "Charset " + spec.charset.name()
              + " cannot be used for fixed records";
          return res;
        }
      } else {
        fixedCs = charsetForName(buf.getReadCharset(),
            java.nio.charset.StandardCharsets.ISO_8859_1);
      }
    } else if (spec.charset != null
        && !CharsetRules.selectable(CharsetContext.FILE, spec.charset)) {
      res.message = "Charset " + spec.charset.name() + " cannot be used for a text file";
      return res;
    }

    final List<Integer> rows = sel.rows;
    final int first = sel.firstRow();
    Iterable<String> texts = () -> new java.util.Iterator<String>() {
      private int i;
      @Override public boolean hasNext() { return i < rows.size(); }
      @Override public String next() { return buf.text(rows.get(i++)); }
    };
    try {
      CreateService.write(target, replace, texts, rows.size(), textCs, fixedCs,
          fixed ? buf.getLrecl() : 0);
    } catch (java.nio.file.FileAlreadyExistsException e) {
      res.message = "CREATE: " + name + " already exists (use REPLACE)";
      return res;
    } catch (IOException e) {
      res.message = verb + " failed: " + (e.getMessage() == null ? e.toString() : e.getMessage());
      return res;
    }

    int cursor = -1;
    if (sel.move && !rows.isEmpty()) {
      removeSelectedRows(rows);
      cursor = Math.max(0, Math.min(first, buf.size() - 1));
    }
    // un tab senza file che ha scritto l'intero buffer diventa il file creato
    // (nome, titolo, sensore, charset e stato pulito): SAVE non chiede piu'
    // Save As. Un tab gia' legato a un file resta com'era.
    if (CreateService.bindsTab(file, sel)) bindCreatedTab(target, name, textCs, fixedCs);
    res.ok = true;
    int n = rows.size();
    res.cursorRow = cursor;
    res.message = n + (n == 1 ? " line" : " lines")
        + (sel.move ? " moved to " : " written to ") + name;
    return res;
  }

  /**
   * Un CREATE/REPLACE che ha scritto l'intero buffer di un tab senza file lega
   * il tab al target: nome e titolo, sensore delle modifiche esterne, registro
   * delle finestre, charset usato e stato pulito (il disco contiene esattamente
   * il buffer, come dopo un SAVE; l'undo resta). Un tab gia' legato a un file
   * non passa di qui, quindi il suo nome e il Save As non cambiano.
   */
  private void bindCreatedTab(Path target, String name, Charset textCs, Charset fixedCs) {
    Path oldIdentity = active == null ? null : active.identity;
    file = target;
    buf.setDatasetName(name);
    if (active != null) active.file = file;
    Charset cs = fixedCs != null ? fixedCs : textCs;
    if (cs != null) buf.setReadCharset(cs.name());
    for (Line l : buf.getLines()) l.markSaved();
    buf.setDirty(false);
    retrackTab(active, oldIdentity); // identita', impronta, FileMonitor, OpenFiles
    applyOpeningCharset(textCs, fixedCs); // Ctrl+S riscrive con la stessa codifica
    syncTabBar(); // etichetta e tooltip del tab (il titolo lo aggiorna refreshHeader)
  }

  /** Toglie le righe selezionate (contigue o no) come un solo passo di undo. */
  private void removeSelectedRows(List<Integer> rows) {
    if (rows.isEmpty()) return;
    List<Integer> sorted = new ArrayList<>(rows);
    sorted.sort((x, y) -> Integer.compare(y, x));
    buf.snapshot();
    int end = -1, start = -1;
    for (int row : sorted) {
      if (row < 0 || row >= buf.size()) continue;
      if (end < 0) { end = row; start = row; }
      else if (row == start - 1) start = row;
      else { buf.removeRows(start, end - start + 1); end = row; start = row; }
    }
    if (end >= 0) buf.removeRows(start, end - start + 1);
    buf.touch();
    buf.clamp();
  }

  /** Dialog di salvataggio per CREATE/REPLACE: null su Cancel. */
  private Path chooseCreateFile(boolean replace) {
    FileDialog d = new FileDialog(frame,
        Messages.get(replace ? "file.dialog.replaceTarget" : "file.dialog.create"),
        FileDialog.SAVE);
    d.setDirectory(startDir());
    placeOnCallerScreen(d);
    d.setVisible(true);
    if (d.getFile() == null || d.getFile().isEmpty()) return null;
    return Path.of(d.getDirectory(), d.getFile());
  }

  private void wire() {
    JTextField cmdRow = frame.getCmdRowField();
    frame.setOnCmdViolation(() -> keyboardLock("protected field"));
    frame.setOnCmdFull(() -> keyboardLock("command field full"));

    // Enter anywhere on the command row executes (via bindChrome below).
    // 3270 chrome keys: arrows move the cursor, never the text. Enter on the
    // command row executes; Enter on title executes pending prefixes; typing
    // on protected spans locks the keyboard (filter/title guard).
    bindChrome(cmdRow, () -> doCommandEnter());
    // leaving the command row (click on the data area, menu, another window)
    // also confirms a partial Scroll value
    frame.getCmdRowField().addFocusListener(new java.awt.event.FocusAdapter() {
      @Override public void focusLost(java.awt.event.FocusEvent e) { completeScrollField(); }
    });

    // PF-keys global (on frame root)
    bindPF(frame.getRootPane(), KeyEvent.VK_F1, () -> help());
    bindPF(frame.getRootPane(), KeyEvent.VK_F3, () -> end());
    bindPF(frame.getRootPane(), KeyEvent.VK_F5, () -> rfind());
    bindPF(frame.getRootPane(), KeyEvent.VK_F6, () -> rchange());
    bindPF(frame.getRootPane(), KeyEvent.VK_F7, () -> pfScroll(true, false));
    bindPF(frame.getRootPane(), KeyEvent.VK_F8, () -> pfScroll(false, false));
    bindPF(frame.getRootPane(), KeyEvent.VK_F9, () -> tabNext());
    bindPF(frame.getRootPane(), KeyEvent.VK_F9, java.awt.event.InputEvent.SHIFT_DOWN_MASK,
        () -> tabPrev());
    bindPF(frame.getRootPane(), KeyEvent.VK_F10, () -> pfScroll(true, true));
    bindPF(frame.getRootPane(), KeyEvent.VK_F11, () -> pfScroll(false, true));
    bindPF(frame.getRootPane(), KeyEvent.VK_F12, () -> retrieve());

    // menubar + window-close wiring (menu input is inhibited while locked; window X stays available)
    frame.setOnSave(() -> { if (!checkLocked()) reportSave(doSave()); });
    frame.setOnNewWindow(() -> { if (!checkLocked()) doNewWindow(); });
    frame.setOnNewTab(this::doNewTab);
    frame.setOnOpenOther(() -> { if (!checkLocked()) doOpenOther(); });
    frame.setOnOpenSpecial(() -> { if (!checkLocked()) doOpenSpecial(); });
    frame.setOnOpenRecent(i -> { if (!checkLocked()) openRecent(i); });
    frame.setOnClearRecent(() -> { if (!checkLocked()) clearRecent(); });
    frame.setOnFileMenuShowing(this::refreshRecentMenu);
    // a file dropped from the file manager opens like "Open...": here when the
    // buffer is empty, in a new tab when a file is already open
    frame.setOnFileDrop(p -> { if (!checkLocked()) openPath(p); });
    frame.setOnSaveAs(() -> { if (!checkLocked()) reportSave(doSaveAs()); });
    frame.setOnEnd(() -> { if (!checkLocked()) end(); });
    frame.setOnCancel(() -> { if (!checkLocked()) cancel(); });
    frame.setOnHelp(() -> { if (!checkLocked()) help(); });
    frame.setOnHelpPrefix(() -> { if (!checkLocked()) helpPrefix(); });
    frame.setOnHelpPrimary(() -> { if (!checkLocked()) helpPrimary(); });
    frame.setOnHelpExtensions(() -> { if (!checkLocked()) helpExtensions(); });
    frame.setOnHelpAbout(() -> { if (!checkLocked()) helpAbout(); });
    // the menu Quit closes saving the work (like Ctrl+Q); the window X keeps the
    // F3/END rule (never loses the changes)
    frame.setOnQuit(() -> { if (!checkLocked()) quitAndSave(); });
    // Ctrl shortcuts: the very same actions of the menu entries
    bindCtrl(KeyEvent.VK_W, () -> cancel());             // = File > Cancel
    bindCtrl(KeyEvent.VK_S, () -> reportSave(doSave())); // = File > Save
    bindCtrl(KeyEvent.VK_N, () -> doNewWindow());         // = File > New Window
    bindCtrl(KeyEvent.VK_T, () -> doNewTab());            // = File > New Tab
    bindCtrl(KeyEvent.VK_O, () -> doOpenOther());         // = File > Open
    bindCtrl(KeyEvent.VK_Q, () -> quitAndSave());         // = File > Quit
    // barra tab: click, x di chiusura e cella + passano dalle stesse guardie
    mvsedit.view.TabBar tb = frame.getTabBar();
    tb.setOnSelect(i -> { if (!checkLocked()) activateTab(i); });
    tb.setOnClose(i -> { if (!checkLocked()) closeTabWithSave(i); });
    tb.setOnNew(this::doNewTab);
    // Edit menu: same actions as the Ctrl shortcuts
    frame.setOnUndo(() -> { if (!checkLocked()) doUndo(); panel.requestFocusInWindow(); });
    frame.setOnRedo(() -> { if (!checkLocked()) doRedo(); panel.requestFocusInWindow(); });
    frame.setOnCut(() -> { if (!checkLocked()) rectCut(); panel.requestFocusInWindow(); });
    frame.setOnCopy(() -> { if (!checkLocked()) rectCopy(); panel.requestFocusInWindow(); });
    frame.setOnPaste(() -> { if (!checkLocked()) rectPaste(); panel.requestFocusInWindow(); });
    frame.setOnSelectAll(() -> { if (!checkLocked()) selectAll(); panel.requestFocusInWindow(); });
    frame.setOnCloseRequest(() -> attemptClose());
    frame.setOnGeometry(g -> { if (checkLocked()) return; frame.applyGeometry(g); panel.requestFocusInWindow(); });
    frame.setOnLanguage(l -> {
      if (checkLocked()) return;
      LanguagePref.save(l);
      applyLanguage(l);
      frame.refreshHeader(buf);
      panel.repaint();
      panel.requestFocusInWindow();
    });
    frame.setOnFont(f -> { if (checkLocked()) return; f.save(); frame.applyFont(f); panel.requestFocusInWindow(); });
    frame.setOnKeymap(k -> {
      KbdMode.save(k);
      setKbdMode(k);
      kbdDirty = true;
      panel.requestFocusInWindow();
    });
    frame.setOnSelectionMode(m -> {
      SelectionMode.save(m);
      setSelectionMode(m);
      panel.requestFocusInWindow();
    });
    frame.setOnAntialias(a -> {
      Antialias.save(a);
      antialias = a;
      frame.setAntialias(a);
      for (EditPanel p : frame.getPanels()) p.setAntialias(a);
      applyChromeAntialias(a);
      panel.requestFocusInWindow();
    });
    frame.setOnCharsetFind(c -> {
      CharsetSelection.saveActive(CharsetContext.HEX, c); // flushed at once: across windows the last change wins
      charsetFind = c;
      if (active != null) active.charsetFind = c;
      frame.setCharsetFind(c);
      java.nio.charset.Charset cs = java.nio.charset.Charset.forName(c);
      primaryEngine.setCharset(cs);          // the next FIND/RFIND decodes X'..' with it
      panel.setHexCharset(cs);               // HX/HXX nibbles are the bytes of this charset
      // a multibyte charset has no one-byte-per-character nibble rows: HEX RW off
      // (la lista Hex offre solo single-byte: resta come difesa)
      if (buf.getProfile().hexEdit == HexEdit.RW && HexView.isMultibyte(cs)) {
        buf.getProfile().hexEdit = HexEdit.RO;
        say(HexView.MSG_MULTIBYTE, true);
      } else if (buf.isFixedLrecl()) {
        // record fissi: il Charset Hex decide la mappatura dei nibble; quando e'
        // quello con cui il file e' stato letto restano i byte veri del file
        say("Charset Hex " + c + (mvsedit.view.HexView.sameCharset(buf.viewCharset(), cs)
            ? " (fixed records: the file bytes)"
            : " (fixed records: bytes mapped from the text)"), false);
      } else {
        say("Charset Hex " + c, false);
      }
      panel.requestFocusInWindow();
    });
    frame.setOnCharsetSave(c -> {
      CharsetSelection.saveActive(CharsetContext.FILE, c); // never reloads the open file (as agreed)
      charsetSave = c;
      if (active != null) active.charsetSave = c;
      frame.setCharsetSave(c);
      frame.refreshHeader(buf);             // recolours the read-charset tag
      if (buf.isFixedLrecl()) {
        // opzione A: la preferenza vale per i prossimi open/save di testo, ma
        // questo buffer fixed continua a leggere/scrivere col charset di lettura
        say("Charset File " + c + ": fixed records keep " + buf.getReadCharset(), false);
      } else {
        say("Charset File " + c + " (from the next open/save)", false);
      }
      panel.requestFocusInWindow();
    });

    // HOST keymap: lone RightCtrl = Enter (always), LeftCtrl = Reset only when
    // the terminal is locked; with a free keyboard the press is not consumed,
    // so LeftCtrl keeps working as the modifier of the composite events.
    java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
      if (kbdMode != KbdMode.HOST) return false;
      if (e.getKeyCode() != KeyEvent.VK_CONTROL) return false;
      java.awt.Component o = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
      if (o != frame.getCmdRowField() && o != panel) return false;
      if (e.getID() == KeyEvent.KEY_PRESSED) {
        CtrlTap.Out out = ctrlTap.press(CtrlTap.sideOf(e), lock.isLocked());
        if (out == CtrlTap.Out.RESET_NOW) { handleEscape(); return true; }
        if (out == CtrlTap.Out.ENTER_NOW) { hostEnter(); return true; }
        return false;
      }
      if (e.getID() == KeyEvent.KEY_RELEASED) ctrlTap.release(CtrlTap.sideOf(e));
      return false;
    });

  }

  /** Apply the AA mode to the Swing chrome: client property on content pane + menu bar
   *  (Swing honors KEY_TEXT_ANTIALIASING as a client property; the grid is handled by EditPanel). */
  private void applyChromeAntialias(Antialias aa) {
    Object hint = aa.hint();
    applyAntialiasHint(frame.getContentPane(), hint);
    if (frame.getJMenuBar() != null) applyAntialiasHint(frame.getJMenuBar(), hint);
  }

  private static void applyAntialiasHint(java.awt.Component c, Object hint) {
    if (c == null) return;
    if (c instanceof JComponent) ((JComponent) c).putClientProperty(RenderingHints.KEY_TEXT_ANTIALIASING, hint);
    if (c instanceof JMenu) {
      JMenu m = (JMenu) c;
      for (int i = 0; i < m.getItemCount(); i++) applyAntialiasHint(m.getItem(i), hint);
    }
    if (c instanceof java.awt.Container) {
      for (java.awt.Component ch : ((java.awt.Container) c).getComponents()) applyAntialiasHint(ch, hint);
    }
  }

  private void bindPF(JComponent c, int vk, Runnable r) {
    bindPF(c, vk, 0, r);
  }

  /** PF key with an extra modifier mask (Shift+F9 = previous tab). */
  private void bindPF(JComponent c, int vk, int modifiers, Runnable r) {
    c.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
        .put(KeyStroke.getKeyStroke(vk, modifiers), "pf" + vk + "_" + modifiers);
    c.getActionMap().put("pf" + vk + "_" + modifiers, new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) {
        if (checkLocked()) return;
        // A PF key confirms the chrome fields too: a partial Scroll value is
        // completed (P -> PAGE, ...) exactly like on Enter.
        completeScrollField();
        // A PF key closes the prefix typing phase exactly like Enter: the line
        // commands typed so far right-align (arrows/TAB/click never do).
        if (panel.isPrefixTyping()) {
          panel.setPrefixTyping(false);
          panel.repaint();
        }
        panel.setPlaceTyping(false);   // a PF key closes every prefix typing phase
        panel.setMarkerTyping(false);
        panel.setRulerTyping(false);
        panel.setBndsTyping(false);
        panel.setTabsTyping(false);
        panel.setMaskTyping(false);
        r.run();
      }
    });
  }

  /**
   * Ctrl+key shortcut on the root pane: it fires from the grid and from the
   * chrome fields too (command row, title). Ctrl and Meta are both accepted,
   * like the clipboard shortcuts.
   */
  private void bindCtrl(int vk, Runnable r) {
    JComponent root = frame.getRootPane();
    int[] masks = { java.awt.event.InputEvent.CTRL_DOWN_MASK, java.awt.event.InputEvent.META_DOWN_MASK };
    for (int mask : masks) {
      root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
          .put(KeyStroke.getKeyStroke(vk, mask), "ctrl" + vk + "_" + mask);
      root.getActionMap().put("ctrl" + vk + "_" + mask, new AbstractAction() {
        @Override public void actionPerformed(java.awt.event.ActionEvent e) { if (!checkLocked()) r.run(); }
      });
    }
  }

  private void chromeAct(Runnable r) {
    escArmed = false;
    if (busyGate()) return;
    if (checkLocked()) return;
    r.run();
  }

  /**
   * 3270 keys for a header row field. Arrows/TAB move the logical cursor
   * (never the text); {@code onEnter} runs on Enter.
   */
  private void bindChrome(JTextField f, Runnable onEnter) {
    f.setFocusTraversalKeysEnabled(false);
    InputMap im = f.getInputMap();
    ActionMap am = f.getActionMap();
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "cUp");
    am.put("cUp", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) { chromeAct(() -> { ScreenCursor c = cursorFromUI(); c.up(cursorView()); applyCursor(c); }); }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "cDown");
    am.put("cDown", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) { chromeAct(() -> { ScreenCursor c = cursorFromUI(); c.down(cursorView()); applyCursor(c); }); }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), "cLeft");
    am.put("cLeft", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) {
        chromeAct(() -> {
          // the command row scrolls its logical text before roaming the labels
          if (f == frame.getCmdRowField() && frame.commandLeft()) return;
          ScreenCursor c = cursorFromUI(); c.left(cursorView()); applyCursor(c);
        });
      }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), "cRight");
    am.put("cRight", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) {
        chromeAct(() -> {
          if (f == frame.getCmdRowField() && frame.commandRight()) return;
          ScreenCursor c = cursorFromUI(); c.right(cursorView()); applyCursor(c);
        });
      }
    });
    // Shift+Left/Right: logical selection inside the command/scroll field
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, KeyEvent.SHIFT_DOWN_MASK), "cSelLeft");
    am.put("cSelLeft", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) {
        chromeAct(() -> frame.commandShift(false));
      }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, KeyEvent.SHIFT_DOWN_MASK), "cSelRight");
    am.put("cSelRight", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) {
        chromeAct(() -> frame.commandShift(true));
      }
    });
    // Shift+Home/End: select to the edge of the command/Scroll value by area
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_HOME, KeyEvent.SHIFT_DOWN_MASK), "cSelHome");
    am.put("cSelHome", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) {
        chromeAct(() -> frame.commandSelectToStart());
      }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_END, KeyEvent.SHIFT_DOWN_MASK), "cSelEnd");
    am.put("cSelEnd", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) {
        chromeAct(() -> frame.commandSelectToEnd());
      }
    });
    // Ctrl+A/C/X/V on the command row (native fallback when no logical selection)
    bindChromeCtrl(f, KeyEvent.VK_A, "cSelectAll", () -> frame.commandSelectAll());
    bindChromeCtrl(f, KeyEvent.VK_C, "cCopyCmd", () -> {
      if (!frame.commandCopy()) nativeAction(f, javax.swing.text.DefaultEditorKit.copyAction);
    });
    bindChromeCtrl(f, KeyEvent.VK_X, "cCutCmd", () -> {
      if (!frame.commandCut()) nativeAction(f, javax.swing.text.DefaultEditorKit.cutAction);
    });
    bindChromeCtrl(f, KeyEvent.VK_V, "cPasteCmd", () -> {
      if (!frame.getCmdText().hasSelection()) {
        nativeAction(f, javax.swing.text.DefaultEditorKit.pasteAction);
      } else if (!frame.commandPasteSelection()) {
        keyboardLock("command field full");
      }
    });
    // Ctrl+Home is the same as Home; Ctrl+End goes to the last non-blank
    // character of the logical command (the native actions would jump to the
    // row labels and padding instead).
    bindChromeCtrl(f, KeyEvent.VK_HOME, "cHomeCtrl", () -> gotoCommand());
    bindChromeCtrl(f, KeyEvent.VK_END, "cEndCtrl", () -> frame.commandCaretToEnd());
    // Ctrl+Shift+End: like Shift+End, select the whole logical command up to
    // the position after its last character (the native binding would select
    // the row labels and padding too).
    int[] endSelectMasks = { java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK,
        java.awt.event.InputEvent.META_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK };
    for (int mask : endSelectMasks) {
      String key = "cSelEndCtrl" + mask;
      im.put(KeyStroke.getKeyStroke(KeyEvent.VK_END, mask), key);
      am.put(key, new AbstractAction() {
        @Override public void actionPerformed(java.awt.event.ActionEvent e) {
          chromeAct(() -> frame.commandSelectToEnd());
        }
      });
    }
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), "cTab");
    am.put("cTab", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) { chromeTab(false); }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, KeyEvent.SHIFT_DOWN_MASK), "cBackTab");
    am.put("cBackTab", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) { chromeTab(true); }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_HOME, 0), "cHome");
    am.put("cHome", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) { chromeAct(() -> gotoCommand()); }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_END, 0), "cEnd");
    am.put("cEnd", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) {
        // command row erases to end of span; title keeps the native caret-to-end
        if (f == frame.getCmdRowField()) chromeAct(() -> eraseEol());
        else f.setCaretPosition(Math.max(0, f.getText().length()));
      }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cEsc");
    am.put("cEsc", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) { handleEscape(); f.requestFocusInWindow(); }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_INSERT, 0), "cInsert");
    am.put("cInsert", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) {
        // Insert/Replace is one editor-wide mode: the data area and the
        // Command/Scroll values follow the same toggle
        chromeAct(() -> {
          panel.toggleInsert();
          say(panel.isInsertMode() ? "Insert mode" : "Overwrite mode", false);
          frame.refreshHeader(buf);
        });
      }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0), "cPgUp");
    am.put("cPgUp", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) { chromeAct(() -> pageScroll(true)); }
    });
    im.put(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN, 0), "cPgDn");
    am.put("cPgDn", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) { chromeAct(() -> pageScroll(false)); }
    });
    if (onEnter != null) {
      im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "cEnter");
      am.put("cEnter", new AbstractAction() {
        @Override public void actionPerformed(java.awt.event.ActionEvent e) {
          // HOST: Enter is the NEWLINE key (a pure cursor move). The command
          // line still executes what is typed on it, so the NEWLINE move is
          // done only when there is nothing to execute.
          if (kbdMode == KbdMode.HOST && (e.getModifiers() & java.awt.event.InputEvent.SHIFT_DOWN_MASK) == 0
              && f == frame.getCmdRowField() && frame.getCommandText().trim().isEmpty()) {
            newLine();
            return;
          }
          chromeAct(onEnter);
        }
      });
      // NEWLINE on the chrome rows too: the same key, so it must win over the
      // plain Enter (HOST: Enter; PC: Shift+Enter)
      im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK), "cNewLine");
      am.put("cNewLine", new AbstractAction() {
        @Override public void actionPerformed(java.awt.event.ActionEvent e) { newLine(); }
      });
    }
  }

  /**
   * Ctrl+key on the command row: bound on the field so it wins over the native
   * WHEN_FOCUSED actions (select-all/copy/cut/paste). Ctrl and Meta both work,
   * like the clipboard shortcuts of the grid.
   */
  private void bindChromeCtrl(JTextField f, int vk, String name, Runnable r) {
    InputMap im = f.getInputMap();
    ActionMap am = f.getActionMap();
    int[] masks = { java.awt.event.InputEvent.CTRL_DOWN_MASK,
        java.awt.event.InputEvent.META_DOWN_MASK };
    for (int mask : masks) {
      String key = name + mask;
      im.put(KeyStroke.getKeyStroke(vk, mask), key);
      am.put(key, new AbstractAction() {
        @Override public void actionPerformed(java.awt.event.ActionEvent e) { chromeAct(r); }
      });
    }
  }

  /** Run the field's own action (the native copy/cut/paste fallback). */
  private static void nativeAction(JTextField f, String action) {
    javax.swing.Action a = f.getActionMap().get(action);
    if (a != null)
      a.actionPerformed(new java.awt.event.ActionEvent(
          f, java.awt.event.ActionEvent.ACTION_PERFORMED, action));
  }

  /** Any write attempt on a protected chrome row locks the keyboard. */
  private void lockTyping(JTextField f) {
    f.addKeyListener(new KeyAdapter() {
      @Override public void keyPressed(KeyEvent e) {
        int kc = e.getKeyCode();
        if (kc == KeyEvent.VK_BACK_SPACE || kc == KeyEvent.VK_DELETE) {
          if (lock.isLocked()) say("Keyboard locked - press Reset (Esc)", true);
          else keyboardLock("protected field");
          e.consume();
        }
      }
      @Override public void keyTyped(KeyEvent e) {
        char ch = e.getKeyChar();
        if (ch == '\n' || ch == '\t' || ch == 27) return;
        if (e.isAltDown() && !e.isControlDown()) return; // Alt+letter: menu shortcut
        if (lock.isLocked()) say("Keyboard locked - press Reset (Esc)", true);
        else keyboardLock("protected field");
        e.consume();
      }
    });
  }

  private ScrollMode curScroll() { return ScrollMode.parse(frame.getScrollText()); }

  /**
   * Completes a valid (possibly partial) Scroll value when the field is
   * confirmed (Enter, PF key or focus loss): P/PAG -> PAGE, H -> HALF,
   * C -> CSR, ... Invalid text is left as typed (the scroll keys report it).
   */
  private void completeScrollField() {
    normalizeScroll(false);
  }

  /**
   * Strict scroll field for actual scrolling: unique partials (P/C/H/...) are
   * normalized to the full value in the field, invalid partials report an
   * error and scroll nothing. @return mode or null on error.
   */
  private ScrollMode checkScroll() {
    return normalizeScroll(true);
  }

  private ScrollMode normalizeScroll(boolean reportInvalid) {
    String raw = frame.getScrollText();
    ScrollMode m;
    String full = ScrollMode.complete(raw);
    if (full == null) {
      if (reportInvalid) say("Invalid scroll amount '" + (raw == null ? "" : raw.trim()) + "'", true);
      return null;
    }
    try { m = ScrollMode.parseStrict(raw); }
    catch (IllegalArgumentException e) { return null; } // unreachable: complete() parsed it
    if (!full.equals(raw == null ? "" : raw.trim().toUpperCase()))
      frame.setScrollText(full); // only the scroll value: command window untouched
    return m;
  }

  /**
   * Scroll amount for the PF/Pg keys: a bare number typed in the command field
   * wins over the Scroll ===> field (used as-is, command kept like the field),
   * otherwise the Scroll field decides. Null on an invalid Scroll field.
   */
  private ScrollMode scrollKeyMode() {
    Integer n = commandScrollAmount(frame.getCommandText());
    if (n != null) return ScrollMode.parseStrict(String.valueOf(n));
    return checkScroll();
  }

  /**
   * Bare positive integer in the command field (top-level token only): F7/F8
   * and F10/F11 scroll by it as if the Scroll field held that number.
   */
  static Integer commandScrollAmount(String cmd) {
    if (cmd == null) return null;
    String t = cmd.trim();
    if (!t.matches("\\d+")) return null;
    try { return Math.max(1, Integer.parseInt(t)); }
    catch (NumberFormatException e) { return null; }
  }

  private void pfScroll(boolean up, boolean horizontal) {
    if (isMaxWord(frame.getCommandText())) {
      // M/MAX in the command field + F7/F8 acts as UP MAX / DOWN MAX,
      // with F10/F11 as LEFT MAX / RIGHT MAX
      if (horizontal) execPrimary(up ? "LEFT MAX" : "RIGHT MAX");
      else execPrimary(up ? "UP MAX" : "DOWN MAX");
      clearCmdRowHome(); // consumes the M and keeps the caret on the command line
      return;
    }
    ScrollMode m = scrollKeyMode();
    if (m == null) return;
    // pageLines() e' la capacita' di una pagina INTERA, non le righe disegnate:
    // in fondo al file il marker Bottom of Data ne toglie una e il passo deve
    // restare di una pagina (altrimenti F7 salta di una riga sola).
    int page = pageLines();
    int w = Math.max(10, panel.visibleCols());
    int oldTop = buf.getTopLine(), oldLeft = buf.getLeftCol();
    // the horizontal scroll can align itself to the cursor only on a data cell
    buf.setCursorOnData(panel.isCursorOnData());
    if (horizontal) { if (up) scrollEngine.left(buf, m, w); else scrollEngine.right(buf, m, w); }
    else if (up) scrollEngine.up(buf, m, page);
    else scrollEngine.down(buf, m, page);
    if (m.getKind() == ScrollMode.Kind.MAX) clearCmdRowHome(); // extremes: clear command
    boolean csrAlign = m.getKind() == ScrollMode.Kind.CSR && (horizontal
        ? !ScrollEngine.csrAtEdgeH(buf.getCursorCol(), oldLeft, w, up)
        : !ScrollEngine.csrAtEdge(buf, oldTop, page, up));
    if (!csrAlign) keepScreenPos(oldTop, oldLeft); // aligned CSR keeps the buffer cursor
    else { frame.refreshHeader(buf); panel.repaint(); }
    afterNav("");
  }

  /** After a prefix op (X/XX) hides the cursor line, move to the nearest visible row. */
  private void resyncHiddenCursor() {
    int cur = buf.getCursorRow();
    if (cur < 0 || cur >= buf.size()) return;
    RowFlags ex = RowFlags.of(buf);
    if (!ex.excluded(cur)) return;
    int n = VisibleLines.nextData(ex, cur + 1, buf.size());
    if (n >= buf.size()) n = VisibleLines.prevData(ex, cur - 1, buf.size());
    if (n >= 0 && n < buf.size()) {
      buf.setCursorRow(n);
      if (!panel.isInPrefix()) panel.setGridRow(n);
    }
  }

  /** After text moves (scroll keys only): keep the cursor on its screen cell. */
  private void keepScreenPos(int oldTop, int oldLeft) {
    if (panel.isOnTopMarker() || panel.isOnBottomMarker() || panel.isOnRuler() || panel.isOnPlace()
        || panel.isOnBnds() || panel.isOnTabs() || panel.isOnMask() || panel.getBelowBottom() > 0) {
      frame.refreshHeader(buf); panel.repaint(); return;
    }    // The cursor keeps its screen position: the row follows the text that
    // moved under it. The column only follows when the cursor is on a data
    // cell: the prefix field is a fixed cell, it never scrolls sideways.
    panel.setGridRow(CursorScroll.row(buf.getTopLine(), oldTop, panel.getGridRow(), buf.size()));
    if (!panel.isInPrefix()) {
      // display cells: a surrogate pair stays one column while the text scrolls
      int row = Math.max(0, Math.min(panel.getGridRow(), Math.max(0, buf.size() - 1)));
      String t = buf.size() == 0 ? "" : buf.text(row);
      int cursorCell = TextColumns.cellOfColumn(t, panel.getGridCol());
      int oldCell = TextColumns.cellOfColumn(t, oldLeft);
      int newCell = TextColumns.cellOfColumn(t, buf.getLeftCol());
      panel.setGridCol(TextColumns.charColumn(t, Math.max(0, newCell + (cursorCell - oldCell))));
      // La selezione rettangolare e' ancorata alle celle del FILE: lo scroll
      // non la tocca (non la deforma e non la cancella). Il suo caret non
      // coincide piu' con il cursore; il prossimo Shift+freccia ne inizia una
      // nuova (selStart/startsNewSelection).
    }
    frame.refreshHeader(buf); panel.repaint();
  }

  /**
   * Rotellina del mouse: sposta il testo di {@link WheelScroll#rows} righe dati
   * (3 per scatto), come un F7/F8 «fino». Non sposta il cursore: usa lo stesso
   * {@link #keepScreenPos} dei tasti di scroll. Quantita' fissa, indipendente
   * dal campo {@code Scroll ===>}; solo verticale. A tastiera bloccata non
   * scorre, come ogni altro input.
   */
  private void wheelScroll(int rotation) {
    int rows = WheelScroll.rows(rotation);
    if (rows == 0) return;
    if (lock.isLocked()) {
      say("Keyboard locked - press Reset (Esc)", true);
      return;
    }
    ScrollMode m = ScrollMode.parseStrict(String.valueOf(Math.abs(rows)));
    int oldTop = buf.getTopLine(), oldLeft = buf.getLeftCol();
    buf.setCursorOnData(panel.isCursorOnData());
    if (rows < 0) scrollEngine.up(buf, m, pageLines());
    else scrollEngine.down(buf, m, pageLines());
    keepScreenPos(oldTop, oldLeft);
    afterNav("");
  }

  private void pageScroll(boolean up) {
    ScrollMode m = scrollKeyMode();
    if (m == null) return;
    int oldTop = buf.getTopLine(), oldLeft = buf.getLeftCol();
    int page = pageLines();
    if (up) scrollEngine.up(buf, m, page);
    else scrollEngine.down(buf, m, page);
    boolean csrAlign = m.getKind() == ScrollMode.Kind.CSR
        && !ScrollEngine.csrAtEdge(buf, oldTop, page, up);
    if (!csrAlign) keepScreenPos(oldTop, oldLeft);
    else { frame.refreshHeader(buf); panel.repaint(); }
    afterNav("");
  }

  /** Primary scroll verbs move text: keep the cursor stationary like PF-keys. */
  /** M/MAX typed in the command field drives F7/F8 as UP/DOWN MAX. */
  static boolean isMaxWord(String cmd) {
    return cmd != null && (cmd.trim().equalsIgnoreCase("M") || cmd.trim().equalsIgnoreCase("MAX"));
  }
  /** CSR edge-align keeps the buffer cursor: skip the screen-cell keep (primary verbs). */
  private boolean skipKeepPos(String raw, int oldTop, int oldLeft, int page, int width) {
    if (raw == null) return false;
    String[] parts = raw.trim().split("\\s+");
    if (parts.length == 0) return false;
    String v = parts[0].toUpperCase();
    boolean up = v.equals("U") || v.equals("UP");
    boolean down = v.equals("D") || v.equals("DOWN");
    boolean left = v.equals("LEFT");
    boolean right = v.equals("R") || v.equals("RIGHT");
    if (!up && !down && !left && !right) return false;
    ScrollMode m = parts.length > 1 ? ScrollMode.parse(parts[1]) : ScrollMode.parse("PAGE");
    if (m.getKind() != ScrollMode.Kind.CSR) return false;
    if (left || right) return !ScrollEngine.csrAtEdgeH(buf.getCursorCol(), oldLeft, width, left);
    return !ScrollEngine.csrAtEdge(buf, oldTop, page, up);
  }
  private static boolean isScrollVerb(String raw) {
    if (raw == null) return false;
    String t = raw.trim();
    int sp = t.indexOf(' ');
    String v = (sp < 0 ? t : t.substring(0, sp)).toUpperCase();
    return v.equals("U") || v.equals("UP") || v.equals("UPMAX")
        || v.equals("DOWN") || v.equals("DOWNMAX")
        || v.equals("LEFT") || v.equals("R") || v.equals("RIGHT")
        || v.equals("TOP") || v.equals("BOTTOM"); // L is LOCATE, not LEFT
  }
  private void help() {
    showHelp(HelpText.title(), HelpText.body());
  }
  private void helpPrefix() {
    showHelp(HelpText.prefixTitle(), HelpText.prefixBody());
  }
  private void helpPrimary() {
    showHelp(HelpText.primaryTitle(), HelpText.primaryBody());
  }
  private void helpExtensions() {
    showHelp(HelpText.extensionsTitle(), HelpText.extensionsBody());
  }
  private void helpAbout() {
    showHelp(HelpText.aboutTitle(), HelpText.aboutBody());
  }
  private void showHelp(String title, String body) {
    HelpWindow.show(frame, title, body);
  }
  /**
   * END/F3: with one tab it closes the window as before. With several tabs it
   * closes the ACTIVE tab: a clean one at once, a modified one asks whether to
   * save (Yes saves, No discards, Esc/closed stays).
   */
  private void end() {
    if (tabs.size() > 1) { closeTabWithSave(tabs.indexOf(active)); return; }
    if (endNeedsConfirm(buf.isDirty())) {
      int r = AppIcon.confirm(frame,
          endDialogTitle(),
          endDialogMessage(),
          JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE, true);
      if (r == JOptionPane.YES_OPTION) {
        SaveResult res = doSave();
        if (!res.ok) { reportSave(res); return; } // the save failed: stay
        if (buf.isDirty()) return; // the save was cancelled (Save As): stay
      } else if (r != JOptionPane.NO_OPTION) {
        panel.requestFocusInWindow(); // Esc / the X button: stay
        return;
      }
    }
    shutdown();
  }

  /**
   * Window X button: closes the whole application (like Quit), with one popup
   * per modified tab in tab order.
   */
  private void attemptClose() { quitAndSave(); }

  /**
   * Chiude il tab all'indice dato chiedendo, se modificato, se salvarlo. Usato
   * da END/F3, dalla {@code x} della barra e dalla chiusura del tab attivo.
   * Sul tab in background porta prima il tab in primo piano (i dialoghi di
   * salvataggio lavorano sul tab attivo).
   */
  private void closeTabWithSave(int index) {
    if (index < 0 || index >= tabs.size()) return;
    if (tabs.size() <= 1) { end(); return; }
    Tab t = tabs.get(index);
    // I dialoghi di salvataggio lavorano sul tab attivo: si porta davanti il
    // tab da chiudere, ma se non era quello attivo si torna a quello di prima
    // (chiudere A con C attivo deve lasciare C attivo, non B).
    Tab previous = active;
    boolean restore = t != active;
    if (restore) switchTab(t);
    if (endNeedsConfirm(buf.isDirty())) {
      int r = AppIcon.confirm(frame,
          endDialogTitle(),
          endDialogMessage(),
          JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE, true);
      if (r == JOptionPane.YES_OPTION) {
        SaveResult res = doSave();
        if (!res.ok) { reportSave(res); restoreTab(restore ? previous : null); return; }
        if (buf.isDirty()) { restoreTab(restore ? previous : null); return; }
      } else if (r != JOptionPane.NO_OPTION) {
        restoreTab(restore ? previous : null);
        return;
      }
    }
    closeTab(tabs.indexOf(t), restore ? previous : null);
  }

  /** Torna al tab attivo di prima dopo un salvataggio annullato o fallito. */
  private void restoreTab(Tab previous) {
    if (previous != null && previous != active && tabs.contains(previous)) switchTab(previous);
    panel.requestFocusInWindow();
  }

  /**
   * Rimuove un tab (mai l'ultimo: quello chiude l'app). Il pannello esce dal
   * CardLayout, la sessione VIEW/disk viene chiusa e, se era l'attivo, si
   * passa al precedente (o al primo).
   */
  private void closeTab(int index) { closeTab(index, null); }

  /**
   * Rimuove un tab (mai l'ultimo: quello chiude l'app). Il pannello esce dal
   * CardLayout, la sessione VIEW/disk viene chiusa e, se era l'attivo, si
   * passa al precedente (o al primo). {@code restore} e' il tab da riattivare
   * quando si e' chiuso un tab in background (null = usa la regola normale).
   */
  private void closeTab(int index, Tab restore) {
    if (index < 0 || index >= tabs.size()) return;
    if (tabs.size() <= 1) { end(); return; }
    Tab t = tabs.get(index);
    boolean wasActive = t == active;
    if (wasActive) saveActive();
    t.disposed = true;
    if (t.identity != null) {
      fileMonitor.untrack(t.identity);
      if (openFiles != null) openFiles.remove(t.identity);
    }
    try { t.buffer.closeView(); } catch (Exception ignored) { /* best effort */ }
    t.panel.stopBlink();
    tabs.remove(index);
    frame.removeTabItem(index);
    frame.removePanel(t.panel);
    if (restore != null && restore != t && tabs.contains(restore)) {
      switchTab(restore);
      panel.requestFocusInWindow();
    } else if (wasActive && !tabs.isEmpty()) {
      switchTab(tabs.get(Math.min(index, tabs.size() - 1)));
      panel.requestFocusInWindow();
    } else {
      syncTabBar();
    }
  }

  /**
   * Ctrl+W / menu Cancel / the CANCEL command. With one tab it exits
   * discarding the buffer (confirming only when modified); with several tabs
   * it closes the active tab the same way.
   *
   * @return true when the tab (or the editor) was closed, false when refused
   */
  private boolean cancel() {
    if (tabs.size() > 1) {
      if (cancelNeedsConfirm(buf.isDirty())) {
        int r = AppIcon.confirm(frame,
            cancelDialogTitle(),
            cancelDialogMessage(),
            JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE, true);
        if (r != JOptionPane.YES_OPTION) return false;
      }
      closeTab(tabs.indexOf(active));
      return true;
    }
    if (cancelNeedsConfirm(buf.isDirty())) {
      int r = AppIcon.confirm(frame,
          cancelDialogTitle(),
          cancelDialogMessage(),
          JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE, true);
      if (r != JOptionPane.YES_OPTION) return false;
    }
    shutdown();
    return true;
  }

  /**
   * Ctrl+Q / menu Quit / window X: quit the application, asking what to do
   * with every modified tab in tab order (Save / Discard / Cancel). A clean
   * tab is skipped; Cancel at any point stays in the editor (saving the tabs
   * already accepted). The opposite of Ctrl+W, which discards.
   */
  private void quitAndSave() {
    List<Tab> order = new ArrayList<>(tabs);
    for (Tab t : order) {
      if (!tabs.contains(t)) continue;
      if (t != active) switchTab(t);
      if (!quitNeedsSave(buf.isDirty())) continue;
      int option = AppIcon.choose(frame,
          quitDialogTitle(),
          quitMessage(tabName(buf)),
          JOptionPane.WARNING_MESSAGE,
          quitSave(), quitDiscard(), quitCancel());
      QuitChoice choice = quitChoice(option);
      if (choice == QuitChoice.CANCEL) { panel.requestFocusInWindow(); return; }
      if (choice == QuitChoice.SAVE) {
        SaveResult res = doSave();
        if (!res.ok) { reportSave(res); return; } // the save failed: stay
        if (buf.isDirty()) return; // the save was cancelled (Save As): stay
      }
    }
    shutdown();
  }

  /** F12 / RETRIEVE: propose an earlier command (never run it). */
  private void retrieve() {
    if (history.isEmpty()) { say("No command history", true); return; }
    if (history.atOldest()) { say("No earlier command", false); return; }
    showRetrieved(history.previous());
  }

  /** RETRIEVE [n] / RETR [n]: propose the n-th previous command (default 1). */
  private void doRetrieve(String cmd) {
    PrimaryParser.Cmd p = PrimaryParser.parse(cmd);
    int n = 1;
    if (!p.args.isEmpty()) {
      try { n = Math.max(1, Integer.parseInt(p.args.get(0))); }
      catch (NumberFormatException e) { say("RETRIEVE: invalid count '" + p.args.get(0) + "'", true); return; }
    }
    if (history.isEmpty()) { say("No command history", true); return; }
    showRetrieved(history.back(n));
  }

  /** Put an earlier command on the command row without executing it (caret at end). */
  private void showRetrieved(String cmd) {
    if (cmd == null) return;
    frame.setCmdRow(cmd, frame.getScrollText());
    // caret at the end of the whole command, window scrolled to show it
    frame.showCommandCaret(Math.min(cmd.length(), CmdText.MAX));
    frame.getCmdRowField().requestFocusInWindow();
    panel.repaint();
  }

  /** HOST RightCtrl: the Enter of the current context (same lock rules as the key). */
  private void hostEnter() {
    escArmed = false;
    if (checkLocked()) return;
    java.awt.Component o = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
    if (o == frame.getCmdRowField()) {
      if (frame.getCommandText().trim().isEmpty()) newLine();
      else doCommandEnter();
    } else dataEnter();
  }

  /**
   * NEWLINE key: on the mainframe Enter of the data area moves the cursor to
   * the first prefix cell of the next row (and to the command line from the
   * last row). In the HOST keymap the plain Enter does it; in the PC keymap
   * the same behaviour is on Shift+Enter (the plain Enter executes).
   */
  boolean isNewLineKey(java.awt.event.KeyEvent e) {
    return isNewLineKey(kbdMode, e);
  }

  /** The active keymap (HOST/PC): it decides which key is the NEWLINE. */
  public KbdMode getKbdMode() { return kbdMode; }

  /** Switch the keymap at runtime (menu) and keep the frame in sync. */
  public void setKbdMode(KbdMode k) {
    kbdMode = k == null ? KbdMode.PC : k;
    frame.setKeymap(kbdMode); // keep frame field + menu check in sync (shutdown reads it back)
    ctrlTap.reset();
  }

  /** Settings &gt; Selection: converte anche la selezione attiva (stessi estremi). */
  public SelectionMode getSelectionMode() { return selectionMode; }

  public void setSelectionMode(SelectionMode m) {
    selectionMode = m == null ? SelectionMode.BLOCK : m;
    for (EditPanel p : frame.getPanels()) p.setSelectionMode(selectionMode);
    frame.setSelectionMode(selectionMode); // menu radio in sync
  }

  /**
   * Pure key test: HOST -> plain Enter, PC -> Shift+Enter. Ctrl/Meta are
   * never NEWLINE (they are the copy/paste shortcuts).
   *
   * @param mode the active keymap
   * @param e the key event (null = never a NEWLINE)
   */
  static boolean isNewLineKey(KbdMode mode, java.awt.event.KeyEvent e) {
    if (mode == null) mode = KbdMode.PC;
    if (e == null) return false;
    if (e.isControlDown() || e.isMetaDown()) return false;
    return mode == KbdMode.HOST ? !e.isShiftDown() : e.isShiftDown();
  }

  /**
   * The NEWLINE move: the cursor goes to the first prefix cell of the row
   * below the current one; on the last row it goes back to the command line;
   * from the command line it goes to the first prefix area.
   */
  private void newLine() {
    escArmed = false;
    if (checkLocked()) return;
    ScreenCursor c = cursorFromUI();
    c.newLine(cursorView());
    applyCursor(c);
    // the row below the last visible one scrolls the view (mainframe: the
    // cursor stays on screen while the text moves up)
    if (c.getArea() == ScreenCursor.Area.DATA) {
      int top = buf.getTopLine(), cap = Math.max(1, pageLines());
      if (c.getRow() >= top + cap) buf.setTopLine(c.getRow() - cap + 1);
      else if (c.getRow() < top) buf.setTopLine(c.getRow());
      frame.refreshHeader(buf);
      panel.repaint();
    }
  }

  /**
   * Enter on the data area: the pending line commands run first (they need
   * the Enter key, like on the mainframe) and then the cursor makes the
   * NEWLINE move - unless the command already placed the cursor (the insert
   * sequences and the TS text split put it on a specific cell).
   */
  private void dataEnter() {
    int row0 = panel.getGridRow(), col0 = panel.getGridCol();
    boolean marker0 = panel.isOnTopMarker() || panel.isOnBottomMarker()
        || panel.isOnRuler() || panel.isOnPlace() || panel.isOnBnds() || panel.isOnTabs()
        || panel.isOnMask() || panel.getBelowBottom() > 0;
    boolean placed = execPendingPrefixes();
    boolean moved = marker0 != (panel.isOnTopMarker() || panel.isOnBottomMarker()
        || panel.isOnRuler() || panel.isOnPlace() || panel.isOnBnds() || panel.isOnTabs()
        || panel.isOnMask() || panel.getBelowBottom() > 0)
        || row0 != panel.getGridRow() || col0 != panel.getGridCol();
    // with software tabs defined, Enter moves to the next software tab field
    // (always active, even with tabs mode off, as in ISPF)
    if (!moved && !placed && moveToSoftwareTab()) return;
    if (!moved && !placed) newLine();
  }

  /** F5: find next. A command left on the command row is processed first, as in
   *  ISPF: CHANGE locates its first occurrence without changing it (the manual's
   *  "instead of pressing Enter after a CHANGE, press PF5"), FIND/EXCLUDE/SHOW
   *  run as typed. Otherwise this is a plain RFIND. While a CHANGE chain is
   *  armed this is "find next for change" (red mark). */
  private void rfind() {
    String cmd = frame.getCommandText() == null ? "" : frame.getCommandText().trim();
    String verb = PrimaryParser.parse(cmd).verb;
    PrimaryEngine.Outcome o;
    if (isChangeVerb(verb)) {
      rememberConsumedCommand(cmd);                             // F12 / = give it back
      o = primaryEngine.locateChange(buf, cmd, pageLines());   // locate string1, replace nothing
      frame.setCmdRow("", frame.getScrollText()); // the command line has been consumed
    } else if (isFindVerb(verb)) {
      rememberConsumedCommand(cmd);
      o = primaryEngine.exec(buf, cmd, pageLines(), Math.max(10, panel.visibleCols()));
      frame.setCmdRow("", frame.getScrollText());
    } else {
      o = primaryEngine.exec(buf, "RFIND", pageLines(), Math.max(10, panel.visibleCols()));
    }
    handleOutcome("RFIND", o);
  }

  /**
   * A command executed by a PF key (F5 with a command on the line) is recorded
   * exactly like Enter: the row is consumed, so without this F12/RETRIEVE and
   * '=' could not propose it again. A plain RFIND passes an empty string.
   */
  private void rememberConsumedCommand(String cmd) {
    if (cmd == null || cmd.isEmpty()) return;
    lastCommand = cmd;
    history.add(cmd);
  }

  private static boolean isChangeVerb(String v) {
    return v.equals("C") || v.equals("CHA") || v.equals("CHG") || v.equals("CHANGE");
  }

  private static boolean isFindVerb(String v) {
    switch (v) {
      case "F": case "FIND": case "FINDNEXT": case "S": case "SHOW":
      case "EXCLUDE": case "EXCLUDED": case "EXC": case "EX": case "X":
        return true;
      default:
        return false;
    }
  }

  /** F6: replace the occurrence located by CHANGE (RCHANGE). Without a pending
   *  target the engine answers "No change pending", reported in red. */
  private void rchange() {
    if (PendingCopyMove.blocksChange(panel.getPrefixEdits())) {
      say(PendingCopyMove.MESSAGE, true);
      frame.setStatus(PendingCopyMove.MESSAGE, true);
      return;
    }
    PrimaryEngine.Outcome o = primaryEngine.exec(buf, "RCHANGE", pageLines(), Math.max(10, panel.visibleCols()));
    handleOutcome("RCHANGE", o);
  }

  private void handleOutcome(String raw, PrimaryEngine.Outcome o) {
    applyOutcomeHighlight(o);
    // END (a command still on the line when a PF key runs) follows the F3 popup
    if (o.requestExit) { end(); return; }
    // SAVE's own result replaces the engine outcome: a "Save failed" must reach
    // the message line (the engine's generic text used to overwrite it)
    if (isSaveCmd(raw)) { SaveResult r = doSave(); o.ok = r.ok; o.message = r.msg; }
    if (o.cancelExit) { if (!cancel()) o.message = CANCEL_DECLINED_MESSAGE; }
    frame.refreshHeader(buf);
    panel.repaint();
    if (o.locked) {
      // VIEW: comando rifiutato -> tastiera bloccata, ma il messaggio specifico
      // resta in vista (keyboardLock lo sovrascriverebbe con "Keyboard locked")
      lock.lock(readOnlyReason());
      panel.setKeyboardLocked(true);
      say(o.message, true);
      return;
    }
    say(o.message, !o.ok);
    frame.setStatus(o.message, !o.ok); // "No change pending" and friends stay red
  }

  /**
   * Applica l'esito di un comando al mark FIND. RESET FIND lo toglie davvero,
   * anche quando c'e' un CHANGE in sospeso (la catena resta armata: F5/F6
   * riaccendono l'evidenziazione alla prossima occorrenza).
   */
  private void applyOutcomeHighlight(PrimaryEngine.Outcome o) {
    if (o != null && o.findHighlightOff) findHighlightOff = true;
    applyFindHighlight();
    if (findHighlightOff) panel.clearFindMark();
    else repositionFindMark();
  }

  /**
   * The text under a plain FIND keeps its highlight when rows are inserted or
   * deleted above it: the engine re-resolves the hit through its {@link Line}
   * object, so the mark moves with the text. Clears it when the line is gone.
   */
  private void repositionFindMark() {
    if (findHighlightOff || panel.getFindMark() == null) return;
    int r = primaryEngine.hitRow(buf);
    int c = primaryEngine.findCol, len = primaryEngine.findLen;
    if (r < 0 || r >= buf.size() || c < 0 || len <= 0) { panel.clearFindMark(); return; }
    panel.setFindMark(RectMark.cells(r, c, r, c + len - 1), panel.isFindMarkChange());
  }

  /** Single-hit FIND: block cursor to match start, match highlighted with the
   *  ephemeral FIND mark (white/black), match column scrolled on screen.
   *  FIND never touches the custom rectangular selection: the two are separate
   *  and only the find mark is dropped on the next cursor move.
   *  A pending CHANGE keeps its red mark: re-applied on every command (the mark
   *  shares the selection lifetime, so cursor moves drop it first). */
  private void applyFindHighlight() {
    if (!primaryEngine.findFresh) {
      if (!findHighlightOff && primaryEngine.isChangePending()) restorePendingMark();
      return;
    }
    findHighlightOff = false; // a fresh FIND/CHANGE lights the highlight again
    int r = primaryEngine.hitRow(buf), c = primaryEngine.findCol, len = primaryEngine.findLen;
    if (c < 0 || r < 0 || r >= buf.size() || len <= 0) return;
    int w = Math.max(10, panel.visibleCols());
    if (c < buf.getLeftCol() || c >= buf.getLeftCol() + w) buf.setLeftCol(Math.max(0, c - 5));
    panel.setInPrefix(false);
    panel.setGridRow(r);
    // CHANGE/RCHANGE leave the cursor at the END of the new text, mark still on it
    panel.setGridCol(primaryEngine.cursorAtEnd ? c + len : c);
    panel.setFindMark(RectMark.cells(r, c, r, c + len - 1), primaryEngine.isChangePending());
    panel.repaint();
  }

  /** Pending change mark only: never moves the grid cursor, so arrows keep working. */
  private void restorePendingMark() {
    int r = primaryEngine.hitRow(buf), c = primaryEngine.findCol, len = primaryEngine.findLen;
    if (c < 0 || r < 0 || r >= buf.size() || len <= 0) return;
    panel.setFindMark(RectMark.cells(r, c, r, c + len - 1), true);
  }

  /** Cursor move: drop selection + its mark, then restore the pending change mark. */
  private void clearSel() {
    panel.clearSelection();
    if (!findHighlightOff) restorePendingMark();
  }

  /** Outcome of a save attempt: message to show + whether it is an error. */
  public static final class SaveResult {
    public final boolean ok;
    public final String msg;
    public SaveResult(boolean ok, String msg) { this.ok = ok; this.msg = msg == null ? "" : msg; }
  }

  /** Esito esplicito di un reload: un Cancel non e' un reload riuscito. */
  private enum Reload { DONE, CANCELLED, FAILED }

  /** True when the command line really means SAVE - the same parser the engine uses. */
  static boolean isSaveCmd(String raw) {
    return "SAVE".equals(PrimaryParser.parse(raw).verb);
  }

  /** Menu saves speak for themselves; command-line SAVE reports through its Outcome. */
  private void reportSave(SaveResult r) {
    if (!r.msg.isEmpty()) say(r.msg, !r.ok);
  }

  /**
   * Controllo prima della scrittura: il file su disco e' ancora quello che
   * l'editor conosce? Se no, l'utente decide (Reload / Keep / Save As / Cancel);
   * {@code Keep} lascia proseguire con la sovrascrittura.
   *
   * @return null per proseguire, altrimenti l'esito da restituire
   */
  private SaveResult checkBeforeSave() {
    Tab t = active;
    if (t == null || t.file == null) return null;
    FileStamp expected = t.ignoredStamp != null ? t.ignoredStamp : t.stamp;
    if (expected == null) return null;
    FileStamp current = FileStamp.capture(t.file);
    FileStamp.State state = FileStamp.compare(expected, current);
    if (state == FileStamp.State.UNCHANGED) return null;
    switch (askConflictDecision(t, state)) {
      case RELOAD:
        if (reloadTab(t) != Reload.DONE)
          return new SaveResult(false, "Save cancelled - the file was not reloaded");
        return new SaveResult(true, "Reloaded " + fileName(t));
      case COMPARE:
        return new SaveResult(false, ""); // gia' gestito dal ciclo (mai restituito)
      case KEEP:
        return null; // prosegue: la copia in editor sovrascrive il file
      case SAVE_AS:
        return doSaveAs();
      default:
        return new SaveResult(false, "");
    }
  }

  /** Nome del file del tab, o il path intero quando non ha un nome. */
  private static String fileName(Tab t) {
    if (t == null || t.file == null) return "noname";
    return t.file.getFileName() == null ? t.file.toString() : t.file.getFileName().toString();
  }

  /**
   * Scrittura con controllo ottimistico: se il file e' cambiato su disco dopo
   * l'ultimo stato riconosciuto, non si sovrascrive in silenzio (l'utente
   * sceglie in {@link #checkBeforeSave}).
   */
  private SaveResult doSave() {
    if (denyIfReadOnly("SAVE")) return new SaveResult(false, readOnlyDenied("SAVE"));
    if (file == null) return doSaveAs();
    SaveResult conflict = checkBeforeSave();
    if (conflict != null) return conflict;
    try {
      if (buf.isDiskEdit() && buf.isFixedLrecl()) {
        // record fissi su disco: streaming binario con lo stesso feedback
        java.nio.charset.Charset cs;
        try {
          cs = java.nio.charset.Charset.forName(buf.getReadCharset());
        } catch (Exception e) {
          cs = java.nio.charset.StandardCharsets.ISO_8859_1;
        }
        final String fileName = file.getFileName() == null ? file.toString()
            : file.getFileName().toString();
        final SaveProgress sp = new SaveProgress(fileName, buf.size());
        frame.setStatus(sp.message(0), false);
        frame.flushStatus();
        SaveListener progress = (done, total) -> {
          if (!sp.due(System.nanoTime())) return;
          frame.setStatus(sp.message(done), false);
          frame.flushStatus();
        };
        buf.getDisk().saveFixed(file, progress);
        buf.setDirty(false); // salvataggio riuscito: lo stato corrente e' pulito
        markSaved(active);
        frame.refreshHeader(buf);
        return new SaveResult(true, "Saved " + file.getFileName()
            + " (FIXED " + buf.getLrecl() + " bytes, disk)");
      }
      if (buf.isFixedEdit()) {
        java.nio.charset.Charset cs;
        try {
          cs = java.nio.charset.Charset.forName(buf.getReadCharset());
        } catch (Exception e) {
          cs = java.nio.charset.StandardCharsets.ISO_8859_1;
        }
        new FixedRecordAdapter(cs, buf.getLrecl()).save(buf, file);
        markSaved(active);
        frame.refreshHeader(buf);
        return new SaveResult(true, "Saved " + file.getFileName()
            + " (FIXED " + buf.getLrecl() + " bytes)");
      }
      // Un file grande impiega: animazione + percentuale nella barra di stato.
      // Il salvataggio gira sull'EDT, quindi si ridisegna subito (flushStatus)
      // e si limita l'aggiornamento a ogni 250 ms, come per FIND/CHANGE.
      final String fileName = file.getFileName() == null ? file.toString()
          : file.getFileName().toString();
      final SaveProgress sp = new SaveProgress(fileName, buf.size());
      frame.setStatus(sp.message(0), false);
      frame.flushStatus();
      SaveListener progress = (done, total) -> {
        if (!sp.due(System.nanoTime())) return;
        frame.setStatus(sp.message(done), false);
        frame.flushStatus();
      };
      new FreeTextAdapter(saveCharset(charsetSave)).save(buf, file, progress);
      markSaved(active);
      frame.refreshHeader(buf);
      return new SaveResult(true, "Saved " + file.getFileName());
    } catch (IOException ex) {
      return new SaveResult(false, "Save failed: " + ex.getMessage());
    }
  }

  /** Dialog start directory: current file's dir, else the user home, else cwd. */
  private String startDir() {
    return StartDir.resolve(file, System.getProperty("user.home"), System.getProperty("user.dir", "."));
  }

  /** Popups open on the same screen as the calling frame (multi-monitor safe).
   *  Native dialogs may ignore placement; relative-to-frame first, then explicit. */
  private void placeOnCallerScreen(java.awt.Dialog d) {
    try {
      d.setLocationRelativeTo(frame);
      java.awt.Rectangle b = frame.getGraphicsConfiguration().getBounds();
      java.awt.Point fc = frame.getLocation();
      java.awt.Dimension fz = frame.getSize();
      d.setLocation(Math.max(b.x, Math.min(fc.x + Math.max(0, fz.width / 2) - 240, b.x + Math.max(0, b.width - 480))),
          Math.max(b.y, Math.min(fc.y + 60, b.y + Math.max(0, b.height - 120))));
    } catch (Exception ignored) { /* OS decides */ }
  }

  /**
   * Loads a file into THIS window (the buffer on screen is replaced).
   *
   * @return null on success, the error text otherwise
   */
  private String openInThisWindow(Path p) {
    return openInThisWindow(p, null);
  }

  /**
   * Loads a file into THIS window (the buffer on screen is replaced). Con
   * {@code special} diverso da null l'apertura usa le scelte di <i>Open
   * Special</i> (charset esatto, record fissi, View) e applica al tab il
   * charset scelto, con l'eventuale voce temporanea nei menu.
   *
   * @return null on success, the error text otherwise
   */
  private String openInThisWindow(Path p, OpenSpecialOptions special) {
    try {
      // un file gia' in EDIT in un altro tab non si apre una seconda volta:
      // si porta davanti quel tab (una VIEW resta sempre possibile)
      Tab editing = special != null && special.view ? null : editingTab(p, active);
      if (editing != null) {
        switchTab(editing);
        return "Already open for EDIT - switched to its tab";
      }
      Path oldIdentity = active == null ? null : active.identity;
      if (!crossWindowOk(p, special)) return OPEN_CANCELLED;
      long used = memoryUsedByOtherTabs(active);
      int openTabs = Math.max(1, tabs.size());
      Buffer nb = openBuffer(p, special, used, openTabs);
      if (nb == null) return OPEN_CANCELLED; // Cancel nel popup: buffer invariato
      buf.adopt(nb); // righe in EDIT, sessione VIEW adottata (stessa istanza di buffer)
      if (special == null) {
        // Open/EDIT aprono sempre in modo testo: niente stato fixed ereditato,
        // e i due charset tornano alle preferenze (l'eventuale --charset era
        // della sola riga di comando della finestra).
        CharsetSelection hex = CharsetSelection.load(CharsetContext.HEX);
        charsetFind = hex.active();
        frame.setCharsetFind(charsetFind);
        frame.setCharsetFindExtra(null);
        primaryEngine.setCharset(hex.activeCharset());
        panel.setHexCharset(hex.activeCharset());
        charsetSave = CharsetSelection.load(CharsetContext.FILE).active();
        frame.setCharsetSave(charsetSave);
        charsetFindExtra = null;
        charsetSaveExtra = null;
        frame.setCharsetSaveExtra(null);
      } else {
        applyOpenSpecialCharset(special);
      }
      file = p;
      if (active != null) {
        active.file = file;
        active.charsetFind = charsetFind;
        active.charsetFindExtra = charsetFindExtra;
        active.charsetSave = charsetSave;
        active.charsetSaveExtra = charsetSaveExtra;
      }
      retrackTab(active, oldIdentity); // nuovo file: impronta e sensore ripartono da qui
      panel.clearMarkers();
      panel.getPrefixEdits().clear();
      panel.getPlaceEdits().clear();
      panel.setTopMarkEdit(""); panel.setBotMarkEdit("");
      panel.clearSelection();
      panel.setInPrefix(false);
      panel.setGridRow(0);
      panel.setGridCol(0);
      applyLanguage(buf.getLanguageOverride());
      if (buf.isView()) { busy = false; attachView(); } // nuova VIEW: indice in background
      else if (buf.isDiskEdit()) { busy = false; attachDisk(); } // EDIT su disco: indice in background
      frame.refreshHeader(buf);
      panel.repaint();
      if (buf.size() == 0) focusCommandStart(); // file vuoto: come un tab nuovo
      else panel.requestFocusInWindow();
      syncTabBar(); // Open cambia nome e path del tab (etichetta e tooltip)
      say(openNote("Opened " + p.getFileName(), special), false);
      recordRecent(p);
      return null;
    } catch (IOException ex) {
      return "Open failed: " + ex.getMessage();
    }
  }

  /**
   * Apre il buffer secondo la politica standard o quella di <i>Open Special</i>.
   * Le protezioni per i file enormi restano le stesse in entrambi i casi.
   */
  private Buffer openBuffer(Path p, OpenSpecialOptions special, long used, int openTabs)
      throws IOException {
    if (special == null)
      return OpenPrompt.open(p, null, false, false, frame, used, openTabs);
    if (special.fixed)
      return OpenPrompt.openFixed(p, special.charsetValue(), special.lrecl,
          special.view, false, frame, used, openTabs);
    return OpenPrompt.open(p, special.charsetValue(), special.view, false, frame, used,
        openTabs);
  }

  /**
   * Applica al tab il charset scelto in <i>Open Special</i>. Testuale: vale per
   * lettura e scrittura e non tocca <i>Charset Hex</i>. Fixed: lettura e
   * scrittura sono lo stesso charset biunivoco, allineato anche in <i>Charset
   * Hex</i>. Se il charset non e' nella lista salvata diventa una voce
   * temporanea selezionata, mai salvata.
   */
  private void applyOpenSpecialCharset(OpenSpecialOptions special) {
    String name = special.charset;
    if (special.fixed) {
      String read = buf.getReadCharset();
      if (read != null && !read.isEmpty()) name = read; // lettura = scrittura
    }
    CharsetSelection fileSel = CharsetSelection.load(CharsetContext.FILE);
    charsetSave = name;
    charsetSaveExtra = containsName(fileSel.names(), name) ? null : name;
    frame.setCharsetSave(charsetSave);
    frame.setCharsetSaveExtra(charsetSaveExtra);
    if (!special.fixed) return; // la codifica Hex resta indipendente per il testo

    CharsetSelection hex = CharsetSelection.load(CharsetContext.HEX);
    charsetFind = name;
    charsetFindExtra = containsName(hex.names(), name) ? null : name;
    frame.setCharsetFind(charsetFind);
    frame.setCharsetFindExtra(charsetFindExtra);
    java.nio.charset.Charset cs = java.nio.charset.Charset.forName(name);
    primaryEngine.setCharset(cs);
    panel.setHexCharset(cs);
    if (buf.getProfile().hexEdit == HexEdit.RW && mvsedit.view.HexView.isMultibyte(cs)) {
      buf.getProfile().hexEdit = HexEdit.RO;
      say(mvsedit.view.HexView.MSG_MULTIBYTE, true);
    }
  }

  private static boolean containsName(java.util.List<String> names, String name) {
    if (names == null || name == null) return false;
    for (String n : names) if (n.equalsIgnoreCase(name)) return true;
    return false;
  }


  /**
   * Where does File &gt; Open... put the file? A window that shows no file at
   * all (the argument-less launch: only the Top/Bottom of Data markers) takes
   * the file itself, instead of leaving an empty tab behind and opening
   * another one. Any other window keeps its content and the file goes to a new
   * tab.
   *
   * @param hasFile true when the window already shows a file
   * @param lineCount number of data lines on screen
   */
  static boolean openInCurrentWindow(boolean hasFile, int lineCount) {
    return openInCurrentWindow(hasFile, lineCount, false);
  }

  /**
   * Same rule, with the unsaved changes: a tab with pending edits is never
   * overwritten - the file goes to a new tab instead.
   *
   * @param dirty true when the buffer has unsaved changes
   */
  static boolean openInCurrentWindow(boolean hasFile, int lineCount, boolean dirty) {
    return !hasFile && lineCount == 0 && !dirty;
  }

  /**
   * True quando un comando {@code EDIT}/{@code VIEW} puo' usare il tab attivo
   * invece di aprirne uno nuovo: nessun file, nessuna modifica non salvata e
   * nessuna riga con del testo. Una riga di spazi e' contenuto digitato e
   * conta come testo; una singola riga vuota no.
   */
  static boolean replaceableTab(Buffer b, Path file) {
    if (b == null || file != null || b.isDirty()) return false;
    for (int i = 0; i < b.size(); i++) {
      String t = b.text(i);
      if (t != null && !t.isEmpty()) return false;
    }
    return true;
  }

  /** Open message; flags an encoding fallback (the file was not valid in Charset File). */
  private String openNote(String base) {
    return openNote(base, null);
  }

  /** Come {@link #openNote(String)} con l'eventuale avviso di <i>Open Special</i>. */
  private String openNote(String base, OpenSpecialOptions special) {
    String want = charsetSave, got = buf.getReadCharset();
    String note = want.equalsIgnoreCase(got) ? base : base + " - read as " + got + " (not valid " + want + ")";
    if (special != null && !special.warning.isEmpty()) note = note + " - " + special.warning;
    return note;
  }

  /** File &gt; New Window: independent process with an empty buffer (no file argument). */
  private void doNewWindow() {
    Integer ax = null, ay = null;
    try {
      java.awt.Point here = frame.getLocation();
      ax = here.x + NewWindow.CASCADE_PX;
      ay = here.y + NewWindow.CASCADE_PX;
    } catch (Exception ignored) { /* plain restore in the child */ }
    String err = NewWindow.spawnEmpty(ax, ay);
    say(err == null ? "New window opened" : "New window failed: " + err, err != null);
  }

  /** Open (menu "Open..."): pick a file. A window that shows no file at all
   *  takes it here (an empty terminal would stay empty otherwise); any other
   *  window opens it in a new tab. */
  private void doOpenOther() {
    FileDialog d = new FileDialog(frame, Messages.get("file.dialog.open"), FileDialog.LOAD);
    d.setDirectory(startDir());
    placeOnCallerScreen(d);
    d.setVisible(true);
    if (d.getFile() == null) return;
    openPath(Path.of(d.getDirectory(), d.getFile()));
  }

  /**
   * File &gt; Open Special: un file chooser con View, Fixed, charset e LRECL.
   * La combo unisce i charset di <i>Charset File</i> e quelli presenti solo in
   * <i>Charset Hex</i>; il default e' l'attivo di <i>Charset File</i>.
   */
  private void doOpenSpecial() {
    CharsetSelection fileSel = CharsetSelection.load(CharsetContext.FILE);
    CharsetSelection hexSel = CharsetSelection.load(CharsetContext.HEX);
    OpenSpecialDialog.Result r = OpenSpecialDialog.show(frame, startDir(), fileSel.active(),
        fileSel.names(), hexSel.names());
    if (r == null) return;
    openPathSpecial(r.file, r.options);
  }

  /**
   * Apre un file scelto con <i>Open Special</i> con la stessa regola di
   * <i>Open...</i>: tab corrente se vuoto e pulito, altrimenti nuovo tab.
   */
  private void openPathSpecial(Path p, OpenSpecialOptions options) {
    boolean view = options != null && options.view;
    if (sameModeOpen(p, view)) return;
    OpenSpecialOptions opts = viewOverEdit(p, view, options);
    String err = openInCurrentWindow(file != null, buf.size(), buf.isDirty())
        ? openInThisWindow(p, opts) : openInNewTab(p, opts);
    if (OPEN_CANCELLED.equals(err)) return;
    if (err != null) say(err, true);
  }

  /**
   * Registra il file appena aperto in <i>File &gt; Open Recent</i> (solo per le
   * aperture EDIT: una VIEW non deve trasformarsi in modifica al click) e
   * rimonta il sottomenu. Con {@code p == null} (tab vuoto) si limita a
   * rileggere la lista.
   */
  private void recordRecent(Path p) {
    if (p != null && !buf.isView()) {
      String charset = buf.isFixedLrecl() ? buf.getReadCharset() : charsetSave;
      int lrecl = buf.isFixedLrecl() ? buf.getLrecl() : 0;
      recent.reload(); // un'altra finestra puo' aver aggiunto voci nel frattempo
      recent.add(p, charset, lrecl);
    }
    refreshRecentMenu();
  }

  /**
   * Rilegge la lista condivisa (le altre finestre scrivono lo stesso nodo),
   * toglie i file davvero spariti, nasconde quelli non leggibili al momento e
   * rimonta il sottomenu. Chiamata a ogni apertura del menu File.
   */
  private void refreshRecentMenu() {
    recent.reload();
    recent.removeMissing(Files::notExists);
    List<RecentFiles.Entry> shown = new ArrayList<>();
    List<String> labels = new ArrayList<>();
    for (RecentFiles.Entry e : recent.entries()) {
      if (e.path == null || !Files.isRegularFile(e.path)) continue; // mount offline: nascosto, non perso
      shown.add(e);
      labels.add(e.label());
    }
    recentShown = List.copyOf(shown);
    frame.setRecentEntries(labels);
  }

  /**
   * Click su una voce di <i>Open Recent</i>: riapre il file con il charset e,
   * per i record fissi, l'LRECL memorizzati (le stesse regole di <i>Open
   * Special</i>: tab corrente se vuoto, guardie doppia apertura). Un file
   * sparito produce un messaggio e esce dalla lista.
   */
  private void openRecent(int index) {
    if (index < 0 || index >= recentShown.size()) return;
    RecentFiles.Entry e = recentShown.get(index);
    Path p = e.path;
    if (!Files.isRegularFile(p)) {
      say("File not found: " + p, true);
      refreshRecentMenu();
      return;
    }
    OpenSpecialOptions opts =
        OpenSpecialOptions.of(false, e.fixed(), Integer.toString(e.lrecl), e.charset);
    if (!opts.ok()) {
      say(Messages.format(opts.errorKey, opts.errorArg), true);
      return;
    }
    openPathSpecial(p, opts);
  }

  /** {@code File > Open Recent > Clear List}: svuota la lista per tutte le finestre. */
  private void clearRecent() {
    recent.clear();
    refreshRecentMenu();
  }

  /**
   * {@code EDIT}/{@code VIEW} {@code [path] [V|VB|F|FB][n] [CHARSET nome]}
   * dalla command row: apre un altro file in un tab, come la sessione annidata
   * di ISPF (la pila delle sessioni qui e' la barra dei tab). Il path relativo
   * parte dalla directory del tab attivo (home quando il tab non ha un file);
   * un operando che e' una directory apre il pannello <i>Open Special</i> su
   * quella directory; un path inesistente produce un messaggio e nessun tab.
   *
   * <p>Formato, LRECL e regole del charset sono quelli di {@code START}, ma
   * senza formato il comando resta testuale (non eredita i record fissi del
   * tab attivo). Senza {@code CHARSET} il charset ereditato viene rivalidato:
   * per il testo e' quello del tab attivo se ancora ammesso, altrimenti
   * l'attivo di <i>Charset File</i>; per i fixed il charset di lettura del tab
   * se e' fixed, altrimenti l'attivo di <i>Charset File</i>.
   */
  private void editViewCommand(PrimaryParser.Cmd p, boolean view) {
    frame.setCmdRow("", frame.getScrollText());
    EditSpec spec = EditSpec.parse(p.args);
    if (!spec.ok()) {
      say(spec.error, true);
      caretToCommand();
      return;
    }
    EditSpec.Resolved resolved = spec.resolve(textOpenCharset().name(), fixedOpenCharset());
    if (!resolved.ok()) {
      say(resolved.error, true);
      caretToCommand();
      return;
    }
    if (spec.path == null) {
      openPicked(view, startDir(), resolved);
      return;
    }
    Path path = PathRef.resolve(spec.path, PathRef.baseFor(file));
    if (path == null) {
      say("Invalid path '" + spec.path + "'", true);
      caretToCommand();
      return;
    }
    if (Files.isDirectory(path)) {
      openPicked(view, path.toString(), resolved);
      return;
    }
    if (!Files.exists(path)) {
      say("File not found: " + path, true);
      caretToCommand();
      return;
    }
    openWithRule(path, resolved, view);
  }

  /**
   * Charset ereditato da un {@code EDIT}/{@code VIEW} a record fissi senza
   * {@code CHARSET}: il charset di lettura del tab attivo quando e' fixed,
   * altrimenti l'attivo di <i>Charset File</i>, come {@code START}.
   */
  private String fixedOpenCharset() {
    return buf.isFixedLrecl() ? buf.getReadCharset() : charsetSave;
  }

  /**
   * Pannello <i>Open Special</i> per {@code EDIT}/{@code VIEW} senza operando
   * (o con una directory): la casella <i>View</i> parte selezionata per il
   * comando {@code VIEW}, <i>Fixed</i> e LRECL partono dalle scelte del
   * comando e il charset iniziale e' quello risolto.
   */
  private void openPicked(boolean view, String directory, EditSpec.Resolved resolved) {
    CharsetSelection fileSel = CharsetSelection.load(CharsetContext.FILE);
    CharsetSelection hexSel = CharsetSelection.load(CharsetContext.HEX);
    String def = resolved.charset.name();
    OpenSpecialDialog.Result r = OpenSpecialDialog.show(frame, directory, def,
        fileSel.names(), hexSel.names(), view, resolved.fixed,
        resolved.fixed ? resolved.lrecl : OpenSpecialOptions.DEFAULT_LRECL);
    if (r == null) return;
    OpenSpecialOptions chosen = r.options;
    // VIEW resta sola lettura anche se la casella viene deselezionata: il
    // comando e' esplicito. Il resto delle scelte (Fixed, LRECL, charset)
    // resta quello del pannello.
    if (view && !chosen.view) {
      chosen = OpenSpecialOptions.of(true, chosen.fixed, String.valueOf(chosen.lrecl),
          chosen.charset);
      if (!chosen.ok()) {
        say(Messages.format(chosen.errorKey, chosen.errorArg), true);
        caretToCommand();
        return;
      }
    }
    openWithRule(r.file, chosen);
  }

  /** Apre il file di un comando EDIT/VIEW con formato e charset risolti. */
  private void openWithRule(Path p, EditSpec.Resolved resolved, boolean view) {
    OpenSpecialOptions options = OpenSpecialOptions.of(view, resolved.fixed,
        resolved.fixed ? String.valueOf(resolved.lrecl) : "", resolved.charset.name());
    if (!options.ok()) {
      say(Messages.format(options.errorKey, options.errorArg), true);
      caretToCommand();
      return;
    }
    openWithRule(p, options);
  }

  /**
   * Regola dei tab per {@code EDIT}/{@code VIEW}: lo stesso file non si apre
   * due volte nello stesso modo (un doppio EDIT o una doppia VIEW sono un
   * errore e attivano il tab che lo mostra gia'). Una VIEW di un file aperto
   * in EDIT e' invece permessa: apre un nuovo tab in sola lettura e il
   * messaggio di apertura avverte che l'altro tab lo sta modificando. Se non
   * c'e' un duplicato, il file prende il tab attivo quando e' vuoto e pulito
   * ({@link #replaceableTab}), altrimenti un nuovo tab.
   */
  private void openWithRule(Path p, OpenSpecialOptions options) {
    boolean view = options != null && options.view;
    if (sameModeOpen(p, view)) return;
    OpenSpecialOptions opts = viewOverEdit(p, view, options);
    String err = replaceableTab(buf, file) ? openInThisWindow(p, opts)
                                           : openInNewTab(p, opts);
    if (OPEN_CANCELLED.equals(err)) return;
    if (err != null) say(err, true);
    else panel.requestFocusInWindow();
  }

  /**
   * Doppio dello stesso modo: attiva il tab che mostra gia' il file e lo
   * segnala come errore. Le VIEW sono confrontate con {@link #viewTab}, gli
   * EDIT con {@link #editingTab}.
   *
   * @return true quando il file era gia' aperto in quel modo
   */
  private boolean sameModeOpen(Path p, boolean view) {
    Tab existing = view ? viewTab(p) : editingTab(p, null);
    if (existing == null) return false;
    switchTab(existing);
    say(view ? "Already open in VIEW - switched to its tab"
            : "Already open for EDIT - switched to its tab", true);
    panel.requestFocusInWindow();
    return true;
  }

  /**
   * Avviso della VIEW aperta su un file che un altro tab sta gia' modificando:
   * l'apertura e' permessa, ma il messaggio dice che esiste gia' una copia in
   * EDIT. Aggiunge l'avviso alle scelte del pannello, cosi' finisce nel
   * messaggio di apertura (non in rosso).
   */
  private OpenSpecialOptions viewOverEdit(Path p, boolean view, OpenSpecialOptions options) {
    if (!view || options == null || editingTab(p, null) == null) return options;
    return options.withWarning("already open for EDIT in another tab");
  }

  /** Tab in sola lettura che mostra gia' {@code p} (null se non c'e'). */
  private Tab viewTab(Path p) {
    Path id = FileStamp.identity(p);
    FileStamp st = FileStamp.capture(p);
    for (Tab t : tabs) {
      if (t == null || t.disposed || t.file == null || t.buffer == null
          || !t.buffer.isView()) continue;
      if (id != null && id.equals(t.identity)) return t;
      if (st.sameFileKey(t.stamp)) return t;
    }
    return null;
  }

  /**
   * Charset testuale per {@code EDIT}/{@code VIEW} senza {@code CHARSET}:
   * quello del tab attivo quando e' ancora ammesso per il testo
   * ({@link CharsetRules#selectable}), altrimenti l'attivo di Charset File.
   */
  private Charset textOpenCharset() {
    Charset current = charsetForName(charsetSave, null);
    if (current != null && CharsetRules.selectable(CharsetContext.FILE, current)) return current;
    return CharsetSelection.load(CharsetContext.FILE).activeCharset();
  }

  /**
   * {@code COMPARE [path]} dalla command row: confronto di sola lettura fra il
   * contenuto del tab attivo e un file, con lo stesso formato (testo o record
   * fissi), l'LRECL e il charset di lettura del tab. Senza path apre il file
   * chooser; un path inesistente, una directory o un file illeggibile
   * producono un messaggio e nessuna finestra.
   */
  private void compareCommand(PrimaryParser.Cmd p) {
    frame.setCmdRow("", frame.getScrollText());
    CompareSpec spec = CompareSpec.parse(p.args);
    if (!spec.ok()) {
      say(spec.error, true);
      caretToCommand();
      return;
    }
    Path target;
    if (spec.path == null) {
      target = chooseCompareFile();
      if (target == null) {
        caretToCommand();
        return;
      }
    } else {
      target = PathRef.resolve(spec.path, PathRef.baseFor(file));
      if (target == null) {
        say("Invalid path '" + spec.path + "'", true);
        caretToCommand();
        return;
      }
      if (!Files.exists(target)) {
        say("File not found: " + target, true);
        caretToCommand();
        return;
      }
      if (!Files.isRegularFile(target)) {
        say("Not a file: " + target, true);
        caretToCommand();
        return;
      }
    }
    showCompareTarget(target);
  }

  /** File chooser di COMPARE: null su Cancel (nessuna finestra aperta). */
  private Path chooseCompareFile() {
    FileDialog d = new FileDialog(frame, Messages.get("file.dialog.compare"),
        FileDialog.LOAD);
    d.setDirectory(startDir());
    placeOnCallerScreen(d);
    d.setVisible(true);
    if (d.getFile() == null) return null;
    return Path.of(d.getDirectory(), d.getFile());
  }

  /**
   * Diff fra il tab attivo e {@code target}: la finestra e' di sola lettura e
   * il file viene letto con il formato e il charset del tab. Un file troppo
   * grande o illeggibile produce un messaggio in status bar, mai un'eccezione.
   */
  private void showCompareTarget(Path target) {
    List<String> mine = DiffSource.fromBuffer(buf);
    if (mine == null) {
      say(Messages.get("diff.tooLarge"), true);
      return;
    }
    java.nio.charset.Charset cs = charsetForName(buf.getReadCharset(),
        java.nio.charset.StandardCharsets.ISO_8859_1);
    int lrecl = buf.isFixedLrecl() ? buf.getLrecl() : 0;
    DiffSource.Result other = DiffSource.read(target, cs, lrecl);
    if (other.tooLarge) {
      say(Messages.get("diff.tooLarge"), true);
      return;
    }
    if (!other.ok()) {
      String why = other.error == null ? "" : other.error;
      say(Messages.format("diff.unreadable", why), true);
      return;
    }
    List<Diff.Row> rows = Diff.rows(mine, other.lines);
    if (rows == null) {
      say(Messages.get("diff.tooLarge"), true);
      return;
    }
    String targetName = target.getFileName() == null ? target.toString()
        : target.getFileName().toString();
    if (Diff.identical(rows)) {
      say("No differences with " + targetName, false);
      return;
    }
    List<String> body = Diff.render(rows,
        Messages.format("diff.editor", fileName(active)),
        Messages.format("diff.target", targetName), 3);
    int[] sum = Diff.summary(rows);
    body = DiffWindow.cap(body, DiffWindow.MAX_BODY_LINES, DiffWindow.MAX_BODY_CHARS,
        Messages.get("diff.truncated"));
    DiffWindow.show(Messages.format("diff.title", targetName), body,
        Messages.format("diff.summary", sum[0], sum[1]), frame.getFontSpec());
    say("Compared with " + targetName, false);
  }

  /**
   * Memoria heap stimata degli altri tab ({@code Buffer.memoryBytes()}), tolto
   * quello indicato (il tab che una Replace sta per sostituire). Serve a
   * decidere se un nuovo file sta ancora nel budget EDIT condiviso: senza
   * questo conto ogni tab userebbe il 55% dell'heap per conto suo.
   */
  private long memoryUsedByOtherTabs(Tab exclude) {
    long n = 0;
    for (Tab t : tabs) {
      if (t.disposed || t == exclude || t.buffer == null) continue;
      n += t.buffer.memoryBytes();
    }
    return n;
  }

  /**
   * Opens a file with the "Open..." rule: THIS tab when the window shows no
   * file at all (and nothing unsaved), otherwise a NEW tab in the same window.
   * Shared by the menu and by a file dropped from the file manager, so a drop
   * behaves exactly like "Open...".
   */
  private void openPath(Path p) {
    if (sameModeOpen(p, false)) return;
    String err = openInCurrentWindow(file != null, buf.size(), buf.isDirty())
        ? openInThisWindow(p) : openInNewTab(p, null);
    if (OPEN_CANCELLED.equals(err)) return;
    if (err != null) say(err, true);
  }

  /**
   * Crea un tab con un buffer gia' pronto: pannello nel CardLayout, stato per
   * tab, voce nella barra, poi lo attiva. I charset partono dalle preferenze
   * globali, come un'apertura; la lingua la imposta il chiamante.
   */
  private Tab addTab(Buffer nb, Path p) {
    EditPanel np = new EditPanel(nb);
    frame.addPanel(np);
    Tab t = newTab(nb, p, np);
    t.charsetFind = CharsetSelection.load(CharsetContext.HEX).active();
    t.charsetSave = CharsetSelection.load(CharsetContext.FILE).active();
    t.charsetFindExtra = null;
    t.charsetSaveExtra = null;
    tabs.add(t);
    frame.addTabItem(tabItem(t));
    switchTab(t);
    trackTab(t);
    frame.refreshHeader(buf);
    panel.repaint();
    return t;
  }

  /**
   * Carica un file in un NUOVO tab del terminale corrente (Open/DnD quando il
   * tab attivo non e' vuoto). Cancel nel popup = nessun tab aggiunto.
   *
   * @return null on success, the error text otherwise
   */
  private String openInNewTab(Path p, OpenSpecialOptions special) {
    try {
      if (!crossWindowOk(p, special)) return OPEN_CANCELLED;
      long used = memoryUsedByOtherTabs(null);
      int openTabs = tabs.size() + 1;
      Buffer nb = openBuffer(p, special, used, openTabs);
      if (nb == null) return OPEN_CANCELLED;
      addTab(nb, p);
      if (special != null) {
        applyOpenSpecialCharset(special);
        if (active != null) {
          active.charsetFind = charsetFind;
          active.charsetFindExtra = charsetFindExtra;
          active.charsetSave = charsetSave;
          active.charsetSaveExtra = charsetSaveExtra;
        }
      }
      applyLanguage(nb.getLanguageOverride());
      if (nb.isView()) { busy = false; attachView(); }
      else if (nb.isDiskEdit()) { busy = false; attachDisk(); }
      frame.refreshHeader(buf);
      panel.repaint();
      if (buf.size() == 0) focusCommandStart(); // file vuoto: come un tab nuovo
      else panel.requestFocusInWindow();
      say(openNote("Opened " + p.getFileName(), special), false);
      recordRecent(p);
      return null;
    } catch (IOException ex) {
      return "Open failed: " + ex.getMessage();
    }
  }

  /**
   * File &gt; New Tab / Ctrl+T / la cella {@code +}: un tab vuoto in coda,
   * attivo e con il focus sulla griglia. La guardia e' la stessa di ogni voce
   * di menu ({@link #checkLocked()}): con la tastiera bloccata non fa nulla.
   */
  private void doNewTab() {
    if (checkLocked()) return;
    Buffer nb = new Buffer();
    nb.setDatasetName("");
    addTab(nb, null);
    applyLanguage(LanguagePref.load());
    frame.refreshHeader(buf);
    focusCommandStart();
  }

  /** Save As: new target path, same format as buffer. Cancelling writes nothing
   *  and is reported explicitly (never a false "Saved"): the buffer stays
   *  modified and the caller must not treat the cancel as a success. */
  private SaveResult doSaveAs() {
    if (denyIfReadOnly("SAVE AS")) return new SaveResult(false, readOnlyDenied("SAVE AS"));
    FileDialog d = new FileDialog(frame, Messages.get("file.dialog.saveAs"), FileDialog.SAVE);
    d.setDirectory(startDir());
    // unnamed buffer: offer its dataset name (empty for a fresh/unbound buffer)
    String pre = file != null ? file.getFileName().toString()
        : (buf.getDatasetName() == null ? "" : buf.getDatasetName());
    if (!pre.isEmpty()) d.setFile(pre);
    placeOnCallerScreen(d);
    d.setVisible(true);
    if (d.getFile() == null || d.getFile().isEmpty())
      return new SaveResult(false, "Save As cancelled - the file was not written");
    Path target = Path.of(d.getDirectory(), d.getFile());
    String name = target.getFileName() == null ? target.toString()
        : target.getFileName().toString();
    if (Files.isDirectory(target))
      return new SaveResult(false, "Not a file: " + target);
    // Lo stesso file gia' in EDIT in un altro tab o in un'altra finestra non
    // va sovrascritto da qui: l'altra copia resterebbe con un contenuto
    // diverso da quello su disco (e il suo sensore chiederebbe un reload).
    Tab other = editingTab(target, active);
    if (other != null)
      return new SaveResult(false, "Target is open for EDIT in another tab: " + name);
    // Riscrivere il file gia' legato a questo tab e' un SAVE con un altro nome
    // (il controllo delle modifiche esterne resta in doSave): non lo si rifiuta
    // solo perche' un'altra finestra lo ha aperto, come non lo rifiuta SAVE.
    Path targetIdentity = FileStamp.identity(target);
    Path mine = active != null && active.identity != null ? active.identity
        : (file == null ? null : FileStamp.identity(file));
    if (openFiles != null && targetIdentity != null && !targetIdentity.equals(mine)
        && !openFiles.otherOwners(targetIdentity).isEmpty())
      return new SaveResult(false, "Target is open for EDIT in another window: " + name);
    Path oldFile = file;
    String oldName = buf.getDatasetName();
    Path oldIdentity = active == null ? null : active.identity;
    file = target;
    buf.setDatasetName(file.getFileName().toString());
    if (active != null) active.file = file;
    retrackTab(active, oldIdentity); // nuovo path: impronta e sensore sul file scelto
    syncTabBar(); // nuovo nome e path anche nel tab (tooltip)
    SaveResult result = doSave();
    if (!result.ok) {
      // Un Save As fallito non deve lasciare il tab legato a un path che non
      // e' stato scritto: si torna al file precedente (identita', stampa,
      // sensore e nome del tab compresi).
      Path newIdentity = FileStamp.identity(file);
      file = oldFile;
      buf.setDatasetName(oldName);
      if (active != null) active.file = oldFile;
      retrackTab(active, newIdentity);
      syncTabBar();
      frame.refreshHeader(buf);
      panel.repaint();
    }
    return result;
  }

  // ---- grid key handling ----

  private void onKeyPressed(KeyEvent e) {
    // VIEW in indicizzazione: nessun tasto (nemmeno Reset) finche' l'indice non e' pronto
    if (busyGate()) { e.consume(); return; }
    // 3270 input inhibit: while locked, only Reset (Esc) does anything
    if (lock.isLocked() && inhibitedWhenLocked(e.getKeyCode())) {
      say("Keyboard locked - press Reset (Esc)", true); e.consume(); return;
    }
    int kc = e.getKeyCode();
    // rectangular clipboard + word/line moves (grid only; chrome fields keep native behavior)
    if (e.isControlDown() || e.isMetaDown()) {
      escArmed = false;
      switch (kc) {
        case KeyEvent.VK_C: rectCopy(); e.consume(); return;
        case KeyEvent.VK_X: rectCut(); e.consume(); return;
        case KeyEvent.VK_V: rectPaste(); e.consume(); return;
        case KeyEvent.VK_A: selectAll(); e.consume(); return;
        case KeyEvent.VK_Z: if (e.isShiftDown()) doRedo(); else doUndo(); e.consume(); return;
        // Ctrl+Home/Ctrl+End: inizio/fine del testo della riga del cursore
        case KeyEvent.VK_HOME: lineEdge(true, e.isShiftDown()); e.consume(); return;
        case KeyEvent.VK_END: lineEdge(false, e.isShiftDown()); e.consume(); return;
        // Ctrl+Left/Ctrl+Right: parola precedente/successiva (Shift = selezione)
        case KeyEvent.VK_LEFT: wordMove(false, e.isShiftDown()); e.consume(); return;
        case KeyEvent.VK_RIGHT: wordMove(true, e.isShiftDown()); e.consume(); return;
        default: break;
      }
      return;
    }
    switch (kc) {
      case KeyEvent.VK_TAB:
        escArmed = false;
        if (!moveToHardwareTab(e.isShiftDown())) chromeTab(e.isShiftDown());
        e.consume(); return;
      case KeyEvent.VK_ENTER:
        escArmed = false;
        if (isNewLineKey(e)) { dataEnter(); e.consume(); return; }
        execPendingPrefixes();
        e.consume(); return;
      case KeyEvent.VK_UP:
        escArmed = false;
        if (e.isShiftDown()) { panel.clearFindMark(); selStart(); } else clearSel();
        arrowUp(); e.consume(); return;
      case KeyEvent.VK_DOWN:
        escArmed = false;
        if (e.isShiftDown()) { panel.clearFindMark(); selStart(); } else clearSel();
        arrowDown(); e.consume(); return;
      case KeyEvent.VK_LEFT:
        escArmed = false;
        if (e.isShiftDown()) { panel.clearFindMark(); selStart(); } else clearSel();
        arrowLeft(); e.consume(); return;
      case KeyEvent.VK_RIGHT:
        escArmed = false;
        if (e.isShiftDown()) { panel.clearFindMark(); selStart(); } else clearSel();
        arrowRight(); e.consume(); return;
      case KeyEvent.VK_HOME:
        escArmed = false;
        gotoCommand();
        e.consume(); return;
      case KeyEvent.VK_END:
        eraseEol();
        e.consume(); return;
      case KeyEvent.VK_PAGE_UP:
        escArmed = false;
        pageScroll(true); e.consume(); return;
      case KeyEvent.VK_PAGE_DOWN:
        escArmed = false;
        pageScroll(false); e.consume(); return;
      case KeyEvent.VK_INSERT:
        escArmed = false;
        panel.toggleInsert();
        say(panel.isInsertMode() ? "Insert mode" : "Overwrite mode", false);
        frame.refreshHeader(buf);
        e.consume(); return;
      case KeyEvent.VK_BACK_SPACE:
        escArmed = false;
        backspace(); e.consume(); return;
      case KeyEvent.VK_DELETE:
        escArmed = false;
        deleteAt(); e.consume(); return;
      case KeyEvent.VK_ESCAPE:
        handleEscape(); e.consume(); return;
      default: break;
    }
  }

  /**
   * Pompa della coda AWT durante una scansione lunga (FIND/CHANGE ALL).
   *
   * <p>La scansione gira sull'EDT e non può dispatchare eventi (un comando
   * rientrante modificherebbe il buffer a metà lavoro). Qui la coda viene solo
   * svuotata da {@link ScanPump}: un {@code Esc} premuto ferma la scansione, gli
   * altri tasti sono ignorati (l'utente sta aspettando), gli eventi non-tastiera
   * sono rimessi in coda e verranno dispatchati a scansione finita.</p>
   *
   * <p>{@code EventQueue.peekEvent()} blocca quando la coda è vuota: si mette
   * un evento sentinella in coda e si legge finché non lo si incontra, così lo
   * svuotamento è non bloccante.</p>
   *
   * @return true quando l'utente ha chiesto l'interruzione
   */
  private boolean pumpScanEvents() {
    if (!SwingUtilities.isEventDispatchThread()) return false; // test/chiamate fuori EDT
    EventQueue q = Toolkit.getDefaultToolkit().getSystemEventQueue();
    q.postEvent(PUMP_MARK);
    boolean cancel = ScanPump.drain(() -> {
      try {
        AWTEvent e = q.getNextEvent();
        return e == PUMP_MARK ? null : e; // la sentinella chiude lo svuotamento
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        return null;
      }
    }, q::postEvent);
    if (cancel) {
      frame.setStatus("Cancelling... (Esc)", false);
      frame.flushStatus();
    }
    return cancel;
  }

  /** Evento sentinella della pompa: sorgente propria, id riservato, mai dispatchato. */
  private static final AWTEvent PUMP_MARK =
      new AWTEvent(new Object(), AWTEvent.RESERVED_ID_MAX) { };

  /** Esc = Reset-unlock (1st press) then clear (2nd consecutive press). */
  void handleEscape() {
    if (lock.isLocked()) {
      lock.reset();
      panel.setKeyboardLocked(false);
      say("Reset - keyboard unlocked", false);
      frame.setStatus("Reset");
      escArmed = false;
      panel.repaint();
      return;
    }
    if (!escArmed) {
      escArmed = true;
      say("Reset", false);
      panel.repaint();
      return;
    }
    escArmed = false;
    panel.getPrefixEdits().clear();
    panel.getPlaceEdits().clear();
    panel.getTabsEdits().clear();
    panel.setTopMarkEdit(""); panel.setBotMarkEdit("");
    panel.setPrefixTyping(false);
    panel.setPlaceTyping(false);
    panel.setTabsTyping(false);
    panel.setMarkerTyping(false);
    panel.setRulerTyping(false);
    panel.setBndsTyping(false);
    panel.setMaskTyping(false);
    panel.clearSelection();
    frame.setCmdRow("", frame.getScrollText());
    say("", false);
    panel.repaint();
  }

  boolean isLocked() { return lock.isLocked(); }

  /** 3270 input inhibit: while locked, only Reset (Esc) does anything. */
  static boolean inhibitedWhenLocked(int keyCode) { return keyCode != KeyEvent.VK_ESCAPE; }

  /** @return true when locked (message shown), i.e. the caller must stop. */
  private boolean checkLocked() {
    if (busyGate()) return true;
    if (!lock.isLocked()) return false;
    say("Keyboard locked - press Reset (Esc)", true);
    return true;
  }

  /** Single message line: panel store (compat) + status bar (visible). */
  private void say(String m, boolean err) {
    panel.setMessage(m, err);
    frame.setStatus(m, err);
  }

  private void keyboardLock(String reason) {
    lock.lock(reason);
    panel.setKeyboardLocked(true);
    say("Keyboard locked - " + reason + " (Reset=Esc)", true);
    frame.setStatus("Keyboard locked", true);
    panel.repaint();
  }

  /** Motivo del blocco della tastiera su un buffer non modificabile. */
  private String readOnlyReason() {
    return buf.isLocked() ? "file locked" : "read-only VIEW";
  }

  /** Messaggio di rifiuto per un buffer VIEW o bloccato con {@code LOCK}. */
  private String readOnlyDenied(String what) {
    return buf.isLocked() ? ViewPolicy.deniedLocked(what) : ViewPolicy.denied(what);
  }

  /**
   * VIEW o EDIT bloccato con {@code LOCK}: rifiuta un'operazione di modifica
   * che non passa dagli engine (menu, scorciatoie, salvataggio). Mostra il
   * messaggio e blocca la tastiera.
   *
   * @return true quando l'operazione e' stata rifiutata
   */
  private boolean denyIfReadOnly(String what) {
    if (buf.isEditable()) return false;
    lock.lock(readOnlyReason());
    panel.setKeyboardLocked(true);
    say(readOnlyDenied(what), true);
    panel.repaint();
    return true;
  }

  /** Typed control characters (Ctrl+C/X/V...) are handled in keyPressed and must
   *  never reach the text. Real glyphs pass through, including AltGr ones. */
  static boolean ignoreTypedChar(char ch) {
    return ch != '\n' && ch != '\t' && ch != 27 && Character.isISOControl(ch);
  }

  /** Type into the marker prefix cells (Top/Bottom of Data, cols 2-7). */
  private void typeMarkerChar(char ch) {
    boolean top = panel.isOnTopMarker();
    int cell = markerCell(panel.getMarkerCol());
    if (cell < 0) { keyboardLock("protected position"); return; }
    String upd = PrefixField.writeAt(top ? panel.getTopMarkEdit() : panel.getBotMarkEdit(), cell, ch);
    if (top) panel.setTopMarkEdit(upd); else panel.setBotMarkEdit(upd);
    if (cell < 5) {
      int next = ScreenGrid.prefixScreenCol(cell + 1);
      if (top) panel.setOnTopMarker(true, next);
      else panel.setOnBottomMarker(true, next);
    }
    panel.setMarkerTyping(true); // the command stays where it was typed until Enter/PF
    panel.repaint();
  }

  /** Type into the placeholder's line-command field (cols 2-7 of the message row). */
  private void typePlaceChar(char ch) {
    int first = panel.getPlaceRow();
    int cell = markerCell(panel.getMarkerCol());
    if (cell < 0) { keyboardLock("protected position"); return; }
    String upd = PrefixField.writeAt(panel.getPlaceEdits().getOrDefault(first, ""), cell, ch);
    panel.getPlaceEdits().put(first, upd);
    if (cell < 5) panel.setOnPlace(true, first, ScreenGrid.prefixScreenCol(cell + 1)); // ends the typing phase...
    panel.setPlaceTyping(true);                        // ...so re-arm it (text stays under the caret)
    panel.repaint();
  }

  /** Index of the line-command cell for a screen column, or -1 (protected). */
  private static int markerCell(int screenCol) { return ScreenGrid.prefixIndex(screenCol); }

  /**
   * Typing on the virtual {@code =BNDS>} boundary row: in the line-command
   * field it accepts D/DELETE (executed on Enter) to remove the row; in the
   * data area only {@code '<'} and {@code '>'} mean something, they move the
   * left/right bound to the column under the caret. Every other character is
   * ignored (the row is not part of the file).
   */
  private void typeBndsChar(char ch) {
    int screenCol = panel.getMarkerCol();
    if (screenCol < ScreenGrid.DATA_X0) {
      int row = panel.getBndsRow();
      if (ScreenGrid.isTapp(screenCol)) { keyboardLock("protected position"); return; }
      int cell = markerCell(screenCol);
      if (cell < 0) { keyboardLock("protected position"); return; }
      String cur = panel.getBndsEdits().getOrDefault(row, "");
      panel.getBndsEdits().put(row, PrefixField.writeAt(cur, cell, ch));
      if (cell < 5) panel.setOnBnds(true, row, ScreenGrid.prefixScreenCol(cell + 1));
      panel.setBndsTyping(true); // the edit stays put until Enter/PF
      panel.repaint();
      return;
    }
    int col = buf.getLeftCol() + (screenCol - ScreenGrid.DATA_X0) + 1; // 1-based data column
    mvsedit.model.Profile p = buf.getProfile();
    int[] nb = mvsedit.view.BoundsRow.withMarker(p.leftBound, p.rightBound, ch, col, buf.dataWidth());
    if (nb != null) {
      p.leftBound = nb[0];
      p.rightBound = nb[1];
      say("BOUNDS " + p.leftBound + " " + p.rightBound, false);
      panel.setOnBnds(true, panel.getBndsRow(), screenCol + 1); // the caret goes on, like a 3270 field
    } else if (ch == '<' || ch == '>') {
      say(ch == '<' ? "Left bound must stay left of the right bound"
          : "Right bound must stay right of the left bound", true);
    }
    panel.repaint();
  }

  /**
   * Typing on the virtual {@code =COLS>} ruler row: in the line-command field
   * it accepts D/DELETE (executed on Enter) to remove the row; the data area is
   * display-only, nothing is ever written.
   */
  private void typeRulerChar(char ch) {
    int screenCol = panel.getMarkerCol();
    if (screenCol >= ScreenGrid.DATA_X0) return; // the ruler itself is display-only
    int row = panel.getRulerRow();
    if (ScreenGrid.isTapp(screenCol)) { keyboardLock("protected position"); return; }
    int cell = markerCell(screenCol);
    if (cell < 0) { keyboardLock("protected position"); return; }
    String cur = panel.getRulerEdits().getOrDefault(row, "");
    panel.getRulerEdits().put(row, PrefixField.writeAt(cur, cell, ch));
    if (cell < 5) panel.setOnRuler(true, row, ScreenGrid.prefixScreenCol(cell + 1));
    panel.setRulerTyping(true); // the edit stays put until Enter/PF
    panel.repaint();
  }

  /**
   * Backspace/Delete on the =COLS> line-command field: edits the pending
   * D/DELETE command (the ruler itself is display-only).
   */
  private void eraseRulerMark(int delta) {
    int row = panel.getRulerRow();
    if (row < 0) return;
    int screenCol = panel.getMarkerCol();
    if (screenCol >= ScreenGrid.DATA_X0) return; // display-only data area
    int cell = markerCell(screenCol);
    if (cell < 0) { keyboardLock("protected position"); return; }
    if (cell == 0) return;
    String cur = panel.getRulerEdits().getOrDefault(row, "");
    String upd = PrefixField.eraseFrom(cur, cell - 1);
    if (upd.isEmpty()) panel.getRulerEdits().remove(row);
    else panel.getRulerEdits().put(row, upd);
    panel.setOnRuler(true, row, ScreenGrid.prefixScreenCol(cell - 1));
    panel.setRulerTyping(true);
    panel.repaint();
  }

  /**
   * Backspace/Delete on the =BNDS> row: with the caret in the line-command
   * field it edits the pending D/DELETE command; the data area is
   * display-only.
   */
  private void eraseBndsMark(int delta) {
    int row = panel.getBndsRow();
    if (row < 0) return;
    int screenCol = panel.getMarkerCol();
    if (screenCol >= ScreenGrid.DATA_X0) return; // display-only data area
    int cell = markerCell(screenCol);
    if (cell < 0) { keyboardLock("protected position"); return; }
    if (cell == 0) return;
    String cur = panel.getBndsEdits().getOrDefault(row, "");
    String upd = PrefixField.eraseFrom(cur, cell - 1);
    if (upd.isEmpty()) panel.getBndsEdits().remove(row);
    else panel.getBndsEdits().put(row, upd);
    panel.setOnBnds(true, row, ScreenGrid.prefixScreenCol(cell - 1));
    panel.setBndsTyping(true);
    panel.repaint();
  }

  /**
   * Typing on the virtual {@code =TABS>} tab-definition row. In the data area
   * {@code -}/{@code _} define a software tab, {@code *} a hardware tab,
   * a blank clears the mark of the column; every other character is ignored
   * (the row is not part of the file, so nothing is ever written on it).
   * In the line-command field the row accepts D/DELETE (executed on Enter) to
   * remove the =TABS> row, like ISPF.
   */
  private void typeTabsChar(char ch) {
    int row = panel.getTabsRow();
    if (row < 0 || row >= buf.size()) return;
    int screenCol = panel.getMarkerCol();
    if (screenCol < ScreenGrid.DATA_X0) {
      if (ScreenGrid.isTapp(screenCol)) { keyboardLock("protected position"); return; }
      int cell = markerCell(screenCol);
      if (cell < 0) { keyboardLock("protected position"); return; }
      String cur = panel.getTabsEdits().getOrDefault(row, "");
      panel.getTabsEdits().put(row, PrefixField.writeAt(cur, cell, ch));
      if (cell < 5) panel.setOnTabs(true, row, ScreenGrid.prefixScreenCol(cell + 1));
      panel.setTabsTyping(true); // the edit stays put until Enter/PF
      panel.repaint();
      return;
    }
    int col = buf.getLeftCol() + (screenCol - ScreenGrid.DATA_X0) + 1; // 1-based data column
    if (col < 1 || col > buf.dataWidth()) return;
    mvsedit.model.TabStops t = buf.getProfile().tabs;
    if (mvsedit.model.TabStops.isMark(ch)) t.set(col, ch);
    else if (ch == ' ') t.clear(col);
    else return; // every other character is ignored
    int next = Math.min(screenCol + 1, ScreenGrid.DATA_X0 + Math.max(1, panel.visibleCols()) - 1);
    panel.setOnTabs(true, row, next);
    panel.repaint();
  }

  /**
   * Backspace/Delete on the =TABS> row: with the caret in the line-command
   * field it edits the pending D/DELETE command, in the data area it removes
   * the mark at (Delete) or left of (Backspace) the caret.
   */
  private void eraseTabsMark(int delta) {
    if (!buf.isEditable()) { keyboardLock(readOnlyReason()); return; } // VIEW: the row is read-only
    int row = panel.getTabsRow();
    if (row < 0 || row >= buf.size()) return;
    int screenCol = panel.getMarkerCol();
    if (screenCol < ScreenGrid.DATA_X0) {
      int cell = markerCell(screenCol);
      if (cell < 0) { keyboardLock("protected position"); return; }
      if (cell == 0) return;
      String cur = panel.getTabsEdits().getOrDefault(row, "");
      String upd = PrefixField.eraseFrom(cur, cell - 1);
      if (upd.isEmpty()) panel.getTabsEdits().remove(row);
      else panel.getTabsEdits().put(row, upd);
      panel.setOnTabs(true, row, ScreenGrid.prefixScreenCol(cell - 1));
      panel.setTabsTyping(true);
      panel.repaint();
      return;
    }
    int col = buf.getLeftCol() + (screenCol - ScreenGrid.DATA_X0) + 1 + delta;
    if (col < 1 || col > buf.dataWidth()) return;
    buf.getProfile().tabs.clear(col);
    panel.repaint();
  }

  /**
   * Typing on the virtual {@code =MASK>} mask row. In the data area the
   * character becomes part of the mask draft (the row starts blank; Enter
   * confirms it into the profile); in the line-command field the row accepts
   * D/DELETE (executed on Enter) to remove the =MASK> row, like ISPF.
   */
  private void typeMaskChar(char ch) {
    if (!buf.isEditable()) { keyboardLock(readOnlyReason()); return; } // VIEW: the row is read-only
    int row = panel.getMaskRow();
    if (row < 0 || row >= buf.size() || !buf.isMaskAbove(row)) return;
    int screenCol = panel.getMarkerCol();
    if (screenCol < ScreenGrid.DATA_X0) {
      if (ScreenGrid.isTapp(screenCol)) { keyboardLock("protected position"); return; }
      int cell = markerCell(screenCol);
      if (cell < 0) { keyboardLock("protected position"); return; }
      String cur = panel.getMaskEdits().getOrDefault(row, "");
      panel.getMaskEdits().put(row, PrefixField.writeAt(cur, cell, ch));
      if (cell < 5) panel.setOnMask(true, row, ScreenGrid.prefixScreenCol(cell + 1));
      panel.setMaskTyping(true); // the edit stays put until Enter/PF
      panel.repaint();
      return;
    }
    int col = buf.getLeftCol() + (screenCol - ScreenGrid.DATA_X0); // 0-based data column
    if (col < 0 || col >= buf.dataWidth()) return;
    buf.getProfile().mask.writeAt(col, ch);
    int next = Math.min(screenCol + 1, ScreenGrid.DATA_X0 + Math.max(1, panel.visibleCols()) - 1);
    panel.setOnMask(true, row, next);
    panel.setMaskTyping(true);
    panel.repaint();
  }

  /**
   * Backspace/Delete on the =MASK> row: with the caret in the line-command
   * field it edits the pending D/DELETE command, in the data area it removes
   * the character left of (Backspace) or at (Delete) the caret.
   */
  private void eraseMaskChar(int delta) {
    if (!buf.isEditable()) { keyboardLock(readOnlyReason()); return; } // VIEW: the row is read-only
    int row = panel.getMaskRow();
    if (row < 0 || row >= buf.size()) return;
    int screenCol = panel.getMarkerCol();
    if (screenCol < ScreenGrid.DATA_X0) {
      int cell = markerCell(screenCol);
      if (cell < 0) { keyboardLock("protected position"); return; }
      if (cell == 0) return;
      String cur = panel.getMaskEdits().getOrDefault(row, "");
      String upd = PrefixField.eraseFrom(cur, cell - 1);
      if (upd.isEmpty()) panel.getMaskEdits().remove(row);
      else panel.getMaskEdits().put(row, upd);
      panel.setOnMask(true, row, ScreenGrid.prefixScreenCol(cell - 1));
      panel.setMaskTyping(true);
      panel.repaint();
      return;
    }
    int col = buf.getLeftCol() + (screenCol - ScreenGrid.DATA_X0);
    int at = col + delta;
    if (at < 0) return;
    buf.getProfile().mask.deleteAt(col, delta);
    int next = delta < 0 ? Math.max(ScreenGrid.DATA_X0, screenCol + delta) : screenCol;
    panel.setOnMask(true, row, next);
    panel.setMaskTyping(true);
    panel.repaint();
  }

  /**
   * Typing on a nibble cell (HEX RW + VERT): the digit rebuilds the byte, the
   * byte is decoded back with the Charset Hex charset and, when it is a single
   * character, replaces the one at the cursor. The character stays the source
   * of truth: the nibbles are recomputed from it (no second copy of the data).
   *
   * <p>A key that is not a hexadecimal digit is refused, and a byte with no
   * single character in the charset leaves the text untouched (ISPF would flag
   * the field): both are red messages, not a keyboard lock.
   */
  private void typeHexChar(char ch) {
    int row = panel.getGridRow();
    if (row < 0 || row >= buf.size()) return;
    if (!panel.isHexEditable(row)) { keyboardLock("protected position"); return; }
    int digit = Character.digit(ch, 16);
    if (digit < 0) { say(HexView.MSG_NOT_HEX, true); return; }
    int col = panel.getGridCol();
    String t = buf.text(row);
    String nc = HexView.withNibble(t, col, panel.getHexPart() == 1, digit, panel.getHexCharset());
    if (nc == null) { say(HexView.MSG_INVALID, true); return; } // no char for that byte
    StringBuilder sb = new StringBuilder(t);
    int end = col < sb.length() ? col + Character.charCount(sb.codePointAt(col)) : col + 1;
    while (sb.length() < end) sb.append(' ');
    sb.replace(col, end, nc); // a surrogate pair is one character: replace it whole
    String nt = sb.toString();
    if (nt.length() > buf.getLrecl() && nt.length() > t.length()) {
      // the record is full: lock instead of silently cutting the text below
      keyboardLock("record full");
      return;
    }
    buf.snapshotOncePerStroke();
    buf.setText(row, nt);
    buf.setDirty(true);
    panel.setGridCol(col + 1); // the caret goes on, like a 3270 field
    // LF/CR are record separators for the reader: the byte is accepted (a hex
    // editor must be able to write any byte) but the next load splits the line
    if (HexView.isRecordBreak(nc.charAt(0))) say(HexView.MSG_RECORD_BREAK, false);
    frame.refreshHeader(buf);
    panel.repaint();
  }

  private void onKeyTyped(KeyEvent e) {
    char ch = e.getKeyChar();
    if (ch == '\n' || ch == '\t' || ch == 27 || e.isActionKey() || ignoreTypedChar(ch)) return;
    // Alt+letter opens a menu (Alt+F): it must never reach the text. AltGr
    // (Ctrl+Alt) is a real character on many layouts, so it still passes.
    if (e.isAltDown() && !e.isControlDown()) return;
    escArmed = false;
    if (busyGate()) { e.consume(); return; }
    if (lock.isLocked()) { say("Keyboard locked - press Reset (Esc)", true); e.consume(); return; }
    if (!buf.isEditable() && !panel.isInPrefix()) {
      // VIEW: solo l'area di prefisso accetta testo (X/XX/C/CC/HX...); i dati,
      // i marker, le righe =BNDS>/=TABS> e la riga dei messaggi sono celle protette.
      keyboardLock(readOnlyReason());
      e.consume();
      return;
    }
    panel.clearSelection(); // typing replaces the selection with new text
    if (panel.getBelowBottom() > 0) { keyboardLock("protected position"); e.consume(); return; }
    if (panel.isOnTopMarker() || panel.isOnBottomMarker()) {
      int mc = panel.getMarkerCol();
      if (mc > 5) { keyboardLock("protected position"); e.consume(); return; }
      if (ch == '\b') return;
      typeMarkerChar(ch);
      e.consume(); return;
    }
    if (panel.isOnPlace()) { // excluded-lines message row: cells 0-5 only
      int mc = panel.getMarkerCol();
      if (mc > 5) { keyboardLock("protected position"); e.consume(); return; }
      if (ch == '\b') return;
      typePlaceChar(ch);
      e.consume(); return;
    }
    if (panel.isOnRuler()) { typeRulerChar(ch); e.consume(); return; }
    if (panel.isOnBnds()) { typeBndsChar(ch); e.consume(); return; }
    if (panel.isOnTabs()) { typeTabsChar(ch); e.consume(); return; }
    if (panel.isOnMask()) { typeMaskChar(ch); e.consume(); return; }
    if (panel.isOnHex()) { typeHexChar(ch); e.consume(); return; } // HEX RW: a nibble cell
    if (panel.isInPrefix()) {
      if (panel.getPrefixCol() == EditPanel.PREFIX_SEP) { keyboardLock("protected position"); e.consume(); return; }
      if (ch == '\b') return;
      String cur = panel.getPrefixEdits().getOrDefault(panel.getGridRow(), "");
      setPrefixEdit(panel.getGridRow(), PrefixField.writeAt(cur, panel.getPrefixCol(), ch));
      if (panel.getPrefixCol() < 5) panel.setPrefixCol(panel.getPrefixCol() + 1); // 6 cells
      panel.setPrefixTyping(true); // text stays under the cursor until the cursor moves
      panel.repaint(); e.consume(); return;
    }
    // data typing
    if (buf.getGridRowSafe(panel.getGridRow()) == null) return;
    int row = panel.getGridRow();
    if (row < 0 || row >= buf.size()) return;
    // TE text entry area: its rows are one continuous line wrapped on the
    // display, so typing past the right bound continues on the next row at the
    // left bound; at the last row the keyboard locks (no blank space left).
    if (TextEntry.active(buf, row)) {
      int lb = Math.max(1, buf.getProfile().leftBound);
      int rb = Math.max(lb, buf.getProfile().rightBound);
      int[] next = TextEntry.wrap(buf, row, panel.getGridCol(), lb, rb);
      if (next != null) {
        row = next[0];
        panel.setGridRow(row);
        panel.setGridCol(next[1]);
        buf.setCursorRow(row);
      } else if (panel.getGridCol() >= rb) {
        keyboardLock("protected position");
        e.consume();
        return;
      }
    }
    if (buf.size() > 0 && panel.getGridRow() != buf.getCursorRow()) buf.setCursorRow(panel.getGridRow());
    Line l = buf.line(row);
    int col = panel.getGridCol();
    char c = ch;
    if (buf.getProfile().caps) c = Character.toUpperCase(c);
    String t = l.getText();
    String nt = mvsedit.edit.GridTyping.type(t, col, c, panel.isInsertMode(), buf.getLrecl());
    if (nt == null) { // the record is full: locking beats losing the typed text
      keyboardLock("record full");
      e.consume();
      return;
    }
    buf.snapshotOncePerStroke();
    buf.setText(row, nt);
    buf.setDirty(true);
    panel.setGridCol(col + 1);
    frame.refreshHeader(buf);
    e.consume();
  }

  /** Focus cycle helpers: HOME -> command input -> data (caret placed, never selected). */
  private void gotoCommand() {
    escArmed = false;
    panel.clearMarkers();
    panel.clearSelection();
    frame.commandHome(); // the whole text starts at the first cell, window offset 0
  }

  /**
   * A command typed on the {@code Command ===>} row has been consumed: the
   * keyboard cursor goes back to that row, exactly where HOME puts it. Unlike
   * HOME the marks of the command that has just run are left alone (a FIND
   * highlight must stay).
   */
  private void caretToCommand() {
    frame.clearCommandSelection();
    focusCaret(frame.getCmdRowField(), CmdRow.cmdStart());
  }

  /**
   * Tab appena creato (o buffer vuoto appena aperto): caret all'inizio della
   * command line, come HOME, e, se il buffer e' vuoto, marker {@code Top of
   * Data} selezionato. La colonna 0 del marker non e' indirizzabile: senza il
   * parcheggio il caret non si vedrebbe affatto (riga 0 = marker, non una riga
   * dati).
   */
  private void focusCommandStart() {
    if (buf.size() == 0) parkOnTopMarker();
    caretToCommand();
  }

  /**
   * Consume the command row (the key command used it) and leave the caret on
   * the command line, at its first cell like Home. {@code setCmdRow} rewrites
   * the whole row text, so the caret would land at its end, i.e. in the
   * {@code Scroll ===>} field: it is put back only when the command row already
   * had the focus (the PF key consumed the command the user had just typed).
   */
  private void clearCmdRowHome() {
    boolean onCommandRow = frame.getCmdRowField().isFocusOwner();
    frame.setCmdRow("", frame.getScrollText());
    if (onCommandRow) caretToCommand();
  }

  /** Fold marker A/B targets into the row map, consuming those marker edits. */
  private void foldMarkers() {
    PrefixEngine.foldMarkerTargets(panel.getPrefixEdits(),
        panel.getTopMarkEdit(), panel.getBotMarkEdit(), buf.size());
    if (panel.getTopMarkEdit().trim().equalsIgnoreCase("A")) panel.setTopMarkEdit("");
    if (panel.getBotMarkEdit().trim().equalsIgnoreCase("B")) panel.setBotMarkEdit("");
  }

  /**
   * Execute pending prefix commands (grid Enter, title/status Enter).
   *
   * @return true when a command placed the caret itself (insert sequences, TS
   *         text split, COLS/BOUNDS rows): the caller must not do the NEWLINE
   *         move, even when the caret happens to be on the same cell as before.
   */
  private boolean execPendingPrefixes() {
    completeScrollField(); // Enter also confirms a partial Scroll value
    panel.clearSelection();
    foldMarkers();
    panel.setPrefixTyping(false); // Enter ends the typing phase: line commands right-align
    panel.setMarkerTyping(false); // Top/Bottom commands right-align too
    // =TABS> line commands (D/DELETE) typed on the virtual rows
    String tabsErr = foldTabs();
    if (!tabsErr.isEmpty()) {
      say(tabsErr, true);
      frame.setStatus(tabsErr, true);
      panel.requestFocusInWindow();
      return false;
    }
    // =COLS> line commands (D/DELETE) typed on the virtual rows
    String rulerErr = foldRuler();
    if (!rulerErr.isEmpty()) {
      say(rulerErr, true);
      frame.setStatus(rulerErr, true);
      panel.requestFocusInWindow();
      return false;
    }
    // =BNDS> line commands (D/DELETE) typed on the virtual rows
    String bndsErr = foldBnds();
    if (!bndsErr.isEmpty()) {
      say(bndsErr, true);
      frame.setStatus(bndsErr, true);
      panel.requestFocusInWindow();
      return false;
    }
    // =MASK> line commands (D/DELETE) typed on the virtual row
    String maskErr = foldMask();
    if (!maskErr.isEmpty()) {
      say(maskErr, true);
      frame.setStatus(maskErr, true);
      panel.requestFocusInWindow();
      return false;
    }
    // Enter confirms the mask text (draft -> defined), like ISPF
    buf.getProfile().mask.commit();
    // excluded-lines message marks expand here too (same rules as the command row)
    String gapErr = foldGaps();
    if (!gapErr.isEmpty()) {
      say(gapErr, true);
      frame.setStatus(gapErr, true);
      panel.requestFocusInWindow();
      return false;
    }
    // ISPF insert sequences: I[n] finalizes the whole batch on the first Enter;
    // a bare I commits one line and opens the next. In VIEW or with the file
    // locked a pending block cannot be touched (it can only exist after SAVE).
    if (buf.isEditable()
        && panel.getPrefixEdits().isEmpty()
        && panel.getTopMarkEdit().isEmpty() && panel.getBotMarkEdit().isEmpty()
        && !panel.isOnTopMarker() && !panel.isOnBottomMarker()
        && !panel.isOnRuler() && !panel.isOnPlace() && !panel.isOnBnds() && !panel.isOnTabs()
        && !panel.isOnMask()
        && panel.getBelowBottom() <= 0) {
      // TE text entry area: Enter after typed text starts a new paragraph (one
      // blank line left on the display); on a blank row it ends the mode and
      // flows the paragraphs into real lines inside the bounds.
      TextEntry.Enter te = TextEntry.enter(buf, panel.getGridRow(),
          buf.getProfile().leftBound, buf.getProfile().rightBound);
      if (te != null) {
        frame.refreshHeader(buf);
        syncGridCursor(te.row, te.col);
        repositionFindMark();
        say(te.message, false);
        panel.repaint();
        return true;
      }
      Line cur = (buf.isEditable() && panel.getGridRow() >= 0 && panel.getGridRow() < buf.size())
          ? buf.line(panel.getGridRow()) : null;
      boolean onSingle = cur != null && cur.isPendingInsert() && !cur.isPendingMulti();
      // A rectangular paste that started on a bare-I line leaves the whole
      // pasted block pending (a contiguous bare run): Enter commits all of it
      // and opens the next pending line below, like the bare-I continuation.
      int[] pasted = InsertPending.bareBlock(buf);
      if (pasted != null && pasted[1] > pasted[0]) {
        InsertPending.MultiResult m = InsertPending.commitBlock(buf, pasted[0],
            pasted[1], panel.getGridRow(), panel.getGridCol());
        if (m != null) {
          frame.refreshHeader(buf);
          syncGridCursor(m.row, m.col);
          repositionFindMark();
          say(m.message(), false);
          panel.repaint();
          return true;
        }
      }
      // On a pending insert line with software tabs, Enter walks the tabs of
      // that same line: the next field strictly right of the caret, without
      // wrapping. The line is committed (or removed when blank) only when the
      // caret is already on the last tab.
      if (onSingle) {
        int tab = InsertPending.nextTabColumn(buf.getProfile().tabs, cur.getText(),
            panel.getGridCol());
        if (tab >= 0) {
          panel.clearSelection();
          keepColVisible(tab);
          panel.setInPrefix(false);
          panel.setGridCol(tab);
          frame.refreshHeader(buf);
          panel.repaint();
          return true;
        }
      }
      if (!onSingle && InsertPending.hasMulti(buf)) {
        InsertPending.MultiResult m =
            InsertPending.finalizeMulti(buf, panel.getGridRow(), panel.getGridCol());
        if (m != null) {
          frame.refreshHeader(buf);
          if (buf.size() == 0) { // all rows were empty: park on the Top marker again
            parkOnTopMarker();
          } else {
            syncGridCursor(m.row, m.col);
          }
          repositionFindMark();
          say(m.message(), false);
          panel.repaint();
          return true;
        }
      }
      // A single pending line is handled by Enter even when the caret has been
      // moved off it with the arrows: it is treated as if Enter had been pressed
      // on its last tab (removed when blank, committed otherwise). The caret
      // then stays on its own logical line, shifted by the removal/insertion.
      int pendingRow = onSingle ? panel.getGridRow() : InsertPending.singlePendingRow(buf);
      InsertPending.Result c =
          pendingRow >= 0 ? InsertPending.commit(buf, pendingRow) : null;
      if (c != null) {
        frame.refreshHeader(buf);
        if (buf.size() == 0) { // the blank pending row of an empty file was removed
          parkOnTopMarker();
        } else if (onSingle) {
          syncGridCursor(c.row, c.col);
        } else {
          int row = InsertPending.awayCaretRow(panel.getGridRow(), pendingRow, c.continued);
          int col = panel.getGridCol();
          buf.setCursorRow(row);
          buf.setCursorCol(col);
          buf.clamp();
          syncGridCursor(row, col);
        }
        repositionFindMark();
        say(c.continued ? "1 line inserted" : "Insert ended", false);
        panel.repaint();
        return true;
      }
    }
    boolean placed = !tabsFoldMessage.isEmpty() || !maskFoldMessage.isEmpty()
        || !rulerFoldMessage.isEmpty() || !bndsFoldMessage.isEmpty(); // D on a service row: the caret already moved
    if (!panel.getPrefixEdits().isEmpty()) {
      PrefixEngine.Result r = prefixEngine.apply(buf, new HashMap<>(panel.getPrefixEdits()),
          splitRow(), panel.getGridCol(), teAreaRows());
      panel.getPrefixEdits().clear();
      panel.getPrefixEdits().putAll(r.pending); // marks still waiting for target/partner stay
      rerouteHiddenPending(); // waiting marks on hidden rows go back to their message row
      resyncHiddenCursor();
      say(r.message, !r.ok);
      if (r.locked) { // VIEW: prefisso rifiutato, marche lasciate per la correzione
        lock.lock(readOnlyReason());
        panel.setKeyboardLocked(true);
        frame.refreshHeader(buf);
        panel.repaint();
        return true;
      }
      if (r.cursorRow >= 0) {
        if (r.caretOnMask) caretOnMaskRow(r.cursorRow, r.cursorCol);
        else if (r.caretOnTabs) caretOnTabsRow(r.cursorRow, r.cursorCol);
        else if (r.caretOnBnds) caretOnBndsRow(r.cursorRow, r.cursorCol);
        else syncGridCursor(r.cursorRow, r.cursorCol);
        placed = true;
      }
    } else say(serviceFoldMessage(), false);
    if (!panel.getTopMarkEdit().isEmpty() || !panel.getBotMarkEdit().isEmpty()) {
      PrefixEngine.Result r = prefixEngine.applyMarkers(buf, panel.getTopMarkEdit(), panel.getBotMarkEdit(), teAreaRows());
      if (r.locked) { // VIEW: la marca resta, la tastiera si blocca
        lock.lock(readOnlyReason());
        panel.setKeyboardLocked(true);
        say(r.message, true);
        frame.refreshHeader(buf);
        panel.repaint();
        return placed;
      }
      if (r.ok) {
        panel.setTopMarkEdit(""); panel.setBotMarkEdit("");
        syncMarkerCursor();
      }
      say(r.message, !r.ok); // on error the marker edit stays for fixing
    }
    repositionFindMark(); // line commands may have inserted/deleted rows
    frame.refreshHeader(buf); panel.repaint();
    return placed;
  }

  /** After a marker insert: leave the marker, cursor on the new line, scroll only if off-screen. */
  private void syncMarkerCursor() {
    syncGridCursor(buf.getCursorRow(), buf.getCursorCol());
  }

  /** Put the caret on a data row (0-based), scrolling only when it is off-screen.
   *  With no data row at all (an empty new file) the caret parks on the Top of
   *  Data marker: a data row index would leave it on a row that is not painted. */
  private void syncGridCursor(int row, int col) {
    if (buf.size() == 0) { parkOnTopMarker(); return; }
    int top = buf.getTopLine();
    int rows = Math.max(5, panel.visibleRows());
    int newTop = VisibleLines.revealTop(top, row, rows, buf.size(),
        RowFlags.of(buf), buf.getProfile().hexMode, buf.getProfile().hideExcluded);
    if (newTop != top) buf.setTopLine(newTop);
    panel.clearMarkers();
    panel.setInPrefix(false);
    panel.setGridRow(row);
    panel.setGridCol(col);
    panel.repaint();
  }

  /**
   * Caret on the first prefix cell of the {@code Top of Data} marker: the park
   * position of an empty data set (new file, last blank pending row removed).
   * The technical blank (col 1) is never addressable, so the column is
   * {@link ScreenGrid#PREFIX_X0}, not 0.
   */
  private void parkOnTopMarker() {
    panel.clearMarkers();
    panel.setInPrefix(false);
    panel.setOnTopMarker(true, ScreenGrid.PREFIX_X0);
    panel.setGridCol(0);
  }

  /**
   * Split point for the {@code TS} line command: the row of the caret, or -1
   * when the caret is not in the text (prefix area, markers) so that TS moves
   * the whole line down. The column is always {@code panel.getGridCol()}.
   */
  private int splitRow() {
    if (panel.isInPrefix() || panel.isOnTopMarker() || panel.isOnBottomMarker()
        || panel.isOnRuler() || panel.isOnPlace() || panel.isOnBnds() || panel.isOnTabs()
        || panel.isOnMask()) return -1;
    return panel.getGridRow();
  }

  /**
   * Put the caret on the virtual {@code =BNDS>} boundary line above data row
   * {@code row}, on the cell of the given data column (the left bound): the
   * line is where the '<' and '>' markers are typed.
   */
  private void caretOnBndsRow(int row, int fileCol) {
    int left = buf.getLeftCol();
    int vis = Math.max(10, panel.visibleCols());
    int cell = fileCol - 1 - left; // 0-based cell inside the visible window
    if (cell < 0) cell = 0;
    if (cell > vis - 1) cell = vis - 1;
    panel.clearMarkers();
    panel.setInPrefix(false);
    panel.setOnBnds(true, row, ScreenGrid.screenCol(cell));
    panel.repaint();
  }

  /**
   * Put the caret on the virtual {@code =TABS>} tab-definition line above data
   * row {@code row}, on the cell of the given data column.
   */
  private void caretOnTabsRow(int row, int fileCol) {
    int left = buf.getLeftCol();
    int vis = Math.max(10, panel.visibleCols());
    int cell = fileCol - 1 - left; // 0-based cell inside the visible window
    if (cell < 0) cell = 0;
    if (cell > vis - 1) cell = vis - 1;
    panel.clearMarkers();
    panel.setInPrefix(false);
    panel.setOnTabs(true, row, ScreenGrid.screenCol(cell));
    panel.repaint();
  }

  /**
   * Put the caret on the virtual {@code =MASK>} mask line above data row
   * {@code row}, on the cell of the given data column: the line is where the
   * mask characters are typed.
   */
  private void caretOnMaskRow(int row, int fileCol) {
    int left = buf.getLeftCol();
    int vis = Math.max(10, panel.visibleCols());
    int cell = fileCol - 1 - left; // 0-based cell inside the visible window
    if (cell < 0) cell = 0;
    if (cell > vis - 1) cell = vis - 1;
    panel.clearMarkers();
    panel.setInPrefix(false);
    panel.setOnMask(true, row, ScreenGrid.screenCol(cell));
    panel.repaint();
  }

  /** True when hardware tabs are active: tabs mode ON and a '*' defined. */
  private boolean hardwareTabsActive() {
    return buf.getProfile().tabsOn && buf.getProfile().tabs.hasHardware();
  }

  /**
   * Enter on the text: the caret goes to the next software tab field (the
   * first nonblank character of the field, or its beginning when it is all
   * blanks). Software tabs are always active when defined, even with tabs mode
   * off (ISPF rule). Returns false when no software tab is defined or the
   * caret is not on the text.
   */
  private boolean moveToSoftwareTab() {
    mvsedit.model.TabStops t = buf.getProfile().tabs;
    if (!t.hasSoftware() || !cursorOnText()) return false;
    int[] field = t.nextSoftwareField(panel.getGridCol() + 1);
    if (field == null) return false;
    int col = mvsedit.model.TabStops.fieldTarget(field, buf.text(panel.getGridRow())) - 1;
    panel.clearSelection();
    keepColVisible(col);
    panel.setInPrefix(false);
    panel.setGridCol(col);
    frame.refreshHeader(buf);
    panel.repaint();
    return true;
  }

  /**
   * Tab/Shift+Tab on the text with tabs mode ON: the caret goes one space to
   * the right of the next/previous hardware tab (the asterisk). Returns false
   * when hardware tabs do not apply, so the caller keeps the normal TAB move.
   */
  private boolean moveToHardwareTab(boolean back) {
    if (!hardwareTabsActive() || !cursorOnText()) return false;
    mvsedit.model.TabStops t = buf.getProfile().tabs;
    int cur = panel.getGridCol() + 1;
    int target = back
        ? t.previousHardware(cur, buf.dataWidth())
        : t.nextHardware(cur, buf.dataWidth());
    if (target < 1) return false;
    int col = target - 1;
    panel.clearSelection();
    keepColVisible(col);
    panel.setInPrefix(false);
    panel.setGridCol(col);
    frame.refreshHeader(buf);
    panel.repaint();
    return true;
  }

  // ---- 3270 cursor: arrows/TAB move the cursor, never the text ----

  private ScreenCursor.View cursorView() {
    RowFlags flags = RowFlags.of(buf);
    int rows = Math.max(5, panel.visibleRows());
    VisibleLines.Win win = VisibleLines.window(buf.getTopLine(), rows, buf.size(), flags,
        buf.getProfile().hexMode, buf.getProfile().hideExcluded);
    int belowCap = win.showBottom
        ? Math.max(0, rows - (win.items.size() + (win.showTop ? 1 : 0) + 1))
        : 0;
    int firstVis = VisibleLines.nextData(flags, buf.getTopLine(), buf.size());
    int lastVis = firstVis;
    for (VisibleLines.Item it : win.items) if (it.isData()) lastVis = it.row;
    // painted placeholder rows: each is an addressable cursor stop (their line-command field)
    int gaps = 0;
    for (VisibleLines.Item it : win.items) if (it.gap) gaps++;
    int[] gapRows = new int[gaps];
    int gi = 0;
    for (VisibleLines.Item it : win.items) if (it.gap) gapRows[gi++] = it.row;
    return new ScreenCursor.View(buf.getTopLine(), pageLines(), buf.dataWidth(), buf.size(),
        buf.getLeftCol(), Math.max(10, panel.visibleCols()),
        win.showTop, win.showBottom,
        frame.getGeometry().cols(), belowCap, flags, firstVis, lastVis, gapRows,
        buf.getProfile().hexMode,
        buf.isEditable() ? buf.getProfile().hexEdit : HexEdit.RO); // VIEW/locked: the nibble rows stay protected
  }

  private ScreenCursor cursorFromUI() {
    java.awt.Component o = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
    if (o == frame.getCmdRowField()) return ScreenCursor.atCommand(frame.getCmdRowField().getCaretPosition());
    int maxMarker = ScreenGrid.DATA_X0 + buf.dataWidth();
    if (panel.getBelowBottom() > 0) return ScreenCursor.atBelow(panel.getBelowBottom(), Math.min(panel.getMarkerCol(), maxMarker));
    if (panel.isOnRuler()) {
      int rr = panel.getRulerRow();
      if (rr >= 0 && rr < buf.size() && buf.isRulerAbove(rr))
        return ScreenCursor.atRuler(rr, Math.min(panel.getMarkerCol(), maxMarker));
      panel.clearMarkers(); // ruler vanished (e.g. RESET): fall through to the data row
    }
    if (panel.isOnPlace()) {
      int pr = panel.getPlaceRow();
      if (!buf.getProfile().hideExcluded && pr >= 0 && pr < buf.size() && buf.isExcluded(pr))
        return ScreenCursor.atPlace(pr, Math.min(panel.getMarkerCol(), maxMarker));
      panel.clearMarkers(); // run gone (RESET/undo/HIDE): fall through to the data row
    }
    if (panel.isOnBnds()) {
      int br = panel.getBndsRow();
      if (br >= 0 && br < buf.size() && buf.isBndsAbove(br))
        return ScreenCursor.atBnds(br, Math.min(panel.getMarkerCol(), maxMarker));
      panel.clearMarkers(); // the =BNDS> row is gone (RESET): fall through to the data row
    }
    if (panel.isOnTabs()) {
      int tr = panel.getTabsRow();
      if (tr >= 0 && tr < buf.size() && buf.isTabsAbove(tr))
        return ScreenCursor.atTabs(tr, Math.min(panel.getMarkerCol(), maxMarker));
      panel.clearMarkers(); // the =TABS> row is gone (D/RESET): fall through to the data row
    }
    if (panel.isOnMask()) {
      int mr = panel.getMaskRow();
      if (mr >= 0 && mr < buf.size() && buf.isMaskAbove(mr))
        return ScreenCursor.atMask(mr, Math.min(panel.getMarkerCol(), maxMarker));
      panel.clearMarkers(); // the =MASK> row is gone (D/RESET): fall through to the data row
    }
    if (panel.isOnHex()) {
      int hr = Math.max(0, Math.min(Math.max(0, buf.size() - 1), panel.getGridRow()));
      if (panel.isHexEditable(hr))
        return ScreenCursor.atHex(hr, panel.getHexPart(), panel.cellOffsetOf(hr, panel.getGridCol()));
      panel.setOnHex(false, 1); // HEX RO/OFF/DATA: back to the character row
    }
    if (panel.isOnTopMarker()) return ScreenCursor.atTopMarker(Math.min(panel.getMarkerCol(), maxMarker));
    if (panel.isOnBottomMarker()) return ScreenCursor.atBotMarker(Math.min(panel.getMarkerCol(), maxMarker));
    int r = Math.max(0, Math.min(Math.max(0, buf.size() - 1), panel.getGridRow()));
    if (panel.isInPrefix()) {
      if (panel.getPrefixCol() == EditPanel.PREFIX_SEP) return ScreenCursor.atGap(r);
      return ScreenCursor.atPrefix(r, panel.getPrefixCol());
    }
    // the cursor works in SCREEN columns: the file column is leftCol + the
    // column inside the visible window (the horizontal scroll counts)
    return ScreenCursor.atData(r, panel.cellOffsetOf(r, panel.getGridCol()));
  }

  private void applyCursor(ScreenCursor c) {
    if (frame.getCmdText().hasSelection()) frame.clearCommandSelection();
    switch (c.getArea()) {
      case COMMAND: focusCaret(frame.getCmdRowField(), c.getCol()); break;
      case TOPMARK:
        panel.setInPrefix(false); panel.setOnTopMarker(true, c.getCol()); panel.requestFocusInWindow(); break;
      case BOTMARK:
        panel.setInPrefix(false); panel.setOnBottomMarker(true, c.getCol()); panel.requestFocusInWindow(); break;
      case RULER:
        panel.setInPrefix(false); panel.setOnRuler(true, c.getRow(), c.getCol()); panel.requestFocusInWindow(); break;
      case BNDS:
        panel.setInPrefix(false); panel.setOnBnds(true, c.getRow(), c.getCol()); panel.requestFocusInWindow(); break;
      case TABS:
        panel.setInPrefix(false); panel.setOnTabs(true, c.getRow(), c.getCol()); panel.requestFocusInWindow(); break;
      case MASK:
        panel.setInPrefix(false); panel.setOnMask(true, c.getRow(), c.getCol()); panel.requestFocusInWindow(); break;
      case PLACE:
        panel.setInPrefix(false); panel.setOnPlace(true, c.getRow(), c.getCol()); panel.requestFocusInWindow(); break;
      case BELOW:
        panel.setInPrefix(false); panel.setBelowBottom(Math.max(1, c.getRow()), c.getCol()); panel.requestFocusInWindow(); break;
      case HEX: {
        int hr = Math.max(0, Math.min(Math.max(0, buf.size() - 1), c.getRow()));
        panel.clearMarkers();
        panel.setGridRow(hr);
        panel.setOnHex(true, c.getPart());
        panel.setGridCol(Math.max(0, panel.charColAtCell(hr, c.getCol() - ScreenGrid.DATA_X0)));
        panel.requestFocusInWindow(); break;
      }
      case DATA:
      default:
        panel.clearMarkers();
        panel.setGridRow(Math.max(0, Math.min(Math.max(0, buf.size() - 1), c.getRow())));
        if (c.getCol() < ScreenGrid.DATA_X0) {
          // the prefix field (cols 2-7) or the separator (col 8)
          panel.setInPrefix(true);
          panel.setPrefixCol(c.getCol() == ScreenGrid.SEP_X0 ? EditPanel.PREFIX_SEP
              : Math.max(0, c.getCol() - ScreenGrid.PREFIX_X0));
        } else {
        // screen column -> file column: the horizontal scroll counts and a
        // surrogate pair occupies a single cell
        panel.setInPrefix(false);
        int cr = Math.max(0, Math.min(Math.max(0, buf.size() - 1), c.getRow()));
        panel.setGridCol(Math.max(0, panel.charColAtCell(cr, c.getCol() - ScreenGrid.DATA_X0)));
      }
        panel.requestFocusInWindow(); break;
    }
    // selection follows the caret while inside data cells (block or flow)
    Selection sel = panel.getSelection();
    if (sel != null) {
      if (!panel.isOnTopMarker() && !panel.isOnBottomMarker() && !panel.isOnRuler()
          && !panel.isOnPlace() && !panel.isOnBnds() && !panel.isOnTabs() && !panel.isOnMask() && panel.getBelowBottom() <= 0 && !panel.isInPrefix())
        panel.setSelection(sel.withCaret(panel.getGridRow(), panel.getGridCol()));
      else panel.clearSelection();
    }
    frame.refreshHeader(buf);
  }

  /** Begin/extend rectangular selection from the current data cell. */
  private void selStart() {
    if (panel.isOnTopMarker() || panel.isOnBottomMarker() || panel.isOnRuler() || panel.isOnPlace()
        || panel.isOnBnds() || panel.isOnTabs() || panel.isOnMask() || panel.getBelowBottom() > 0 || panel.isInPrefix()) {
      panel.clearSelection();
      return;
    }
    if (startsNewSelection(panel.getSelection(), panel.getGridRow(), panel.getGridCol()))
      panel.setSelection(selectionMode.start(panel.getGridRow(), panel.getGridCol()));
  }

  /**
   * True quando Shift+freccia deve iniziare una selezione nuova invece di
   * estendere quella presente. Dopo uno scroll la selezione resta ancorata al
   * file mentre il cursore e' passato su altre celle: il suo caret non e' piu'
   * sul cursore, quindi estendere l'ancora vecchia produrrebbe un salto.
   * Finche' non si scorre, caret e cursore coincidono e l'estensione continua.
   */
  static boolean startsNewSelection(Selection sel, int row, int col) {
    return sel == null || !sel.caretAt(row, col);
  }

  /**
   * Ctrl+Home / Ctrl+End: il cursore va al primo carattere non blank della riga
   * (colonna 1 se la riga e' di soli blank) o <b>subito dopo l'ultimo
   * carattere</b> ({@code text.length()}), come in un text editor. Shift
   * estende la selezione fino a quella posizione.
   */
  private void lineEdge(boolean begin, boolean extend) {
    textMove(extend, t -> begin ? WordNav.beginOfLine(t) : WordNav.afterLastChar(t));
  }

  /**
   * Ctrl+Right (inizio della parola successiva) / Ctrl+Left (inizio della
   * parola corrente quando il cursore e' dentro una parola, altrimenti della
   * precedente). Shift estende il rettangolo.
   */
  private void wordMove(boolean next, boolean extend) {
    Language lang = panel.getLanguage();
    int col = panel.getGridCol();
    textMove(extend, t -> next ? WordNav.beginNextWord(t, col, lang)
                               : WordNav.beginPrevWord(t, col, lang));
  }

  /**
   * Sposta il cursore sulla colonna del file calcolata da {@code target} nella
   * riga corrente. Vale solo sul testo del file: prefisso, marker e righe
   * virtuali non hanno una posizione di parola (nessun effetto). Con
   * {@code extend} il rettangolo si estende fino alla nuova cella, come con
   * Shift+frecce.
   */
  private void textMove(boolean extend, java.util.function.ToIntFunction<String> target) {
    if (!cursorOnText()) return;
    int row = panel.getGridRow();
    String text = buf.text(row);
    int col = Math.max(0, target.applyAsInt(text == null ? "" : text));
    col = TextColumns.normalize(text == null ? "" : text, col); // never between a surrogate pair
    if (extend) { panel.clearFindMark(); selStart(); } else clearSel();
    keepColVisible(col);
    panel.setInPrefix(false);
    panel.setGridRow(row);
    panel.setGridCol(col);
    Selection sel = panel.getSelection();
    if (sel != null) panel.setSelection(sel.withCaret(row, col));
    frame.refreshHeader(buf);
    panel.repaint();
  }

  /** True quando il cursore e' su una cella di testo del file (non prefisso/marker/righe virtuali). */
  private boolean cursorOnText() {
    return !panel.isInPrefix() && !panel.isOnTopMarker() && !panel.isOnBottomMarker()
        && !panel.isOnRuler() && !panel.isOnPlace() && !panel.isOnBnds() && !panel.isOnTabs()
        && !panel.isOnMask()
        && panel.getBelowBottom() <= 0
        && panel.getGridRow() >= 0 && panel.getGridRow() < buf.size();
  }

  /** Orizzontale: se la colonna non e' in finestra, la porta in vista (come FIND). */
  private void keepColVisible(int col) {
    int w = Math.max(10, panel.visibleCols());
    int row = Math.max(0, Math.min(panel.getGridRow(), Math.max(0, buf.size() - 1)));
    String t = buf.size() == 0 ? "" : buf.text(row);
    int cell = TextColumns.cellOfColumn(t, col);
    int leftCell = TextColumns.cellOfColumn(t, buf.getLeftCol());
    if (cell < leftCell || cell >= leftCell + w)
      buf.setLeftCol(Math.max(0, TextColumns.charColumn(t, Math.max(0, cell - 5))));
  }

  private boolean rectReady() {
    if (panel.getSelection() == null) { say("No selection - Shift+arrows to select", true); return false; }
    return true;
  }

  /** Ctrl+Z / Edit>Undo: step back one snapshot (typing and cut/paste included). */
  private void doUndo() {
    if (denyIfReadOnly("UNDO")) return;
    if (!buf.undo()) { say("Nothing to undo", false); return; }
    afterUndoRedo("Undone");
  }

  /** Ctrl+Shift+Z / Edit>Redo: re-apply the last undone change. */
  private void doRedo() {
    if (denyIfReadOnly("REDO")) return;
    if (!buf.redo()) { say("Nothing to redo", false); return; }
    afterUndoRedo("Redone");
  }

  /** Undo/redo can change the line count: clamp the grid cursor, drop the marks, repaint. */
  private void afterUndoRedo(String msg) {
    panel.setGridRow(panel.getGridRow()); // clamp to the buffer + sync buf cursor
    resyncHiddenCursor();
    panel.clearSelection();
    frame.refreshHeader(buf);
    panel.repaint();
    say(msg, false);
    frame.setStatus(msg);
  }

  /**
   * Ctrl+A / Edit &gt; Select All: the whole file, columns beyond the terminal
   * width included. Text files drop the trailing spaces of every row; fixed
   * records keep the full LRECL rectangle. A selection over
   * {@link RectBlock#MAX_SELECTION_BYTES} is refused (it could never fit the
   * cut/paste buffers); a VIEW can be selected and copied, only cut/paste are
   * refused.
   */
  private void selectAll() {
    if (buf.size() == 0) { say("Empty file - nothing to select", true); return; }
    Selection m = SelectionBlock.selectAll(buf, selectionMode.isText());
    if (m == null) { say("Selection too large", true); return; }
    panel.clearFindMark();
    panel.setSelection(m);
    panel.repaint();
  }

  /**
   * Pubblica la selezione attiva nella PRIMARY di X11: il tasto centrale
   * incolla il testo appena selezionato anche da un'altra applicazione. La
   * deselezione non cancella PRIMARY (l'ultima selezione resta disponibile).
   */
  private void publishPrimarySelection() {
    if (!SysClip.primaryAvailable()) return;
    String text = PrimarySelection.text(buf, panel.getSelection(), panel.isNullsOn());
    if (text != null) SysClip.writePrimary(text);
  }

  private void rectCopy() {
    if (!rectReady()) return;
    boolean excludeFormal = panel.isNullsOn();
    rectClip = SelectionBlock.copy(buf, panel.getSelection(), excludeFormal);
    SysClip.write(RectBlock.toText(rectClip)); // system clipboard first, internal kept as fallback
    Selection sel = panel.getSelection();
    if (sel.isBlock()) {
      int[] n = sel.bounds();
      say("Copied " + (n[2] - n[0] + 1) + "x" + (n[3] - n[1] + 1), false);
    } else {
      say("Copied " + (sel.lastRow() - sel.firstRow() + 1) + " line(s)", false);
    }
  }

  private void rectCut() {
    if (denyIfReadOnly("CUT")) return;
    if (!rectReady()) return;
    boolean excludeFormal = panel.isNullsOn();
    rectClip = SelectionBlock.copy(buf, panel.getSelection(), excludeFormal);
    SysClip.write(RectBlock.toText(rectClip));
    SelectionBlock.cut(buf, panel.getSelection(), excludeFormal);
    panel.clearSelection();
    frame.refreshHeader(buf);
    panel.repaint();
    say("Cut - UNDO to restore", false);
  }

  /**
   * Eliminazione vera della selezione (DELETE/Backspace): il Block fa scorrere
   * a sinistra la coda di ogni riga, il Text unisce le righe. Il taglio
   * (Ctrl+X) resta l'operazione ISPF che svuota le celle senza spostare nulla.
   *
   * @return true quando il tasto e' stato gestito (anche un rifiuto)
   */
  private boolean deleteSelection() {
    Selection sel = panel.getSelection();
    if (sel == null) return false;
    if (!buf.isEditable()) { keyboardLock(readOnlyReason()); return true; }
    int[] b = sel.bounds();
    DeleteResult r = SelectionBlock.delete(buf, sel);
    if (!r.ok) {
      // rifiutata (es. unione oltre LRECL): la selezione resta per correggere
      say(r.message, true);
      frame.setStatus(r.message, true);
      panel.repaint();
      return true;
    }
    panel.clearSelection();
    frame.refreshHeader(buf);
    if (r.row >= 0) syncGridCursor(r.row, r.col);
    repositionFindMark();
    panel.repaint();
    if (r.row < 0) return true; // nothing selected: key consumed, no message
    String what = sel.isBlock()
        ? (b[2] - b[0] + 1) + "x" + (b[3] - b[1] + 1)
        : (b[2] - b[0] + 1) + " line(s)";
    say("Deleted " + what + " - UNDO to restore", false);
    return true;
  }

  private void rectPaste() {
    rectPaste(false);
  }

  /**
   * Incolla gli appunti sulla cella del cursore.
   *
   * @param primaryFirst true per il tasto centrale: prima la selezione PRIMARY
   *                     di X11, poi la CLIPBOARD (nulla da incollare se sono
   *                     entrambe vuote); false per {@code Ctrl+V}/{@code PASTE},
   *                     che leggono solo la CLIPBOARD
   */
  private void rectPaste(boolean primaryFirst) {
    if (denyIfReadOnly("PASTE")) return;
    // system clipboard wins (cross-application); internal is the fallback
    String sys = primaryFirst
        ? SysClip.pick(SysClip.readPrimary(), SysClip.read())
        : SysClip.read();
    List<String> data = (sys != null && !sys.isEmpty()) ? RectBlock.parseText(sys) : rectClip;
    if (data.isEmpty()) { say("Clipboard empty", true); return; }
    if (panel.isOnTopMarker() || panel.isOnBottomMarker() || panel.isOnRuler() || panel.isOnPlace() || panel.getBelowBottom() > 0 || panel.isInPrefix()) {
      say("Paste needs a data cell cursor", true); return;
    }
    int r = panel.getGridRow(), c = panel.getGridCol();
    int startCell = 0;
    if (r >= 0 && r < buf.size()) startCell = TextColumns.cellOfColumn(buf.text(r), c);
    // A paste that starts on a bare-I pending row turns the whole pasted block
    // into pending rows (yellow, no numbers) until Enter consolidates them.
    boolean pendingStart = r >= 0 && r < buf.size()
        && buf.isPendingInsert(r) && !buf.isPendingMulti(r);
    if (!RectBlock.paste(buf, r, c, data)) {
      say("Paste would exceed FIXED record of " + buf.getLrecl() + " bytes", true);
      return;
    }
    if (pendingStart) InsertPending.markPasted(buf, r, data.size());
    int w = 0;
    for (String s : data) w = Math.max(w, TextColumns.count(s));
    int lastRow = r + data.size() - 1;
    lastRow = Math.max(0, Math.min(lastRow, Math.max(0, buf.size() - 1)));
    panel.clearSelection();
    panel.setGridRow(lastRow);
    panel.setGridCol(buf.size() == 0 ? 0
        : TextColumns.charColumn(buf.text(lastRow), startCell + Math.max(0, w - 1)));
    frame.refreshHeader(buf);
    panel.repaint();
    say("Pasted " + data.size() + "x" + w, false);
  }

  private static void focusCaret(JTextField f, int caret) {
    f.requestFocusInWindow();
    int want = Math.max(0, caret);
    // pad the document with spaces so the caret can sit past the end of the
    // text (full-row roaming); readers trim, title is pre-padded by the frame
    try {
      javax.swing.text.Document doc = f.getDocument();
      if (want > doc.getLength()) {
        StringBuilder pad = new StringBuilder();
        while (doc.getLength() + pad.length() < want) pad.append(' ');
        doc.insertString(doc.getLength(), pad.toString(), null);
      }
    } catch (javax.swing.text.BadLocationException ignored) { /* fall back to clamp below */ }
    f.setCaretPosition(Math.max(0, Math.min(f.getText().length(), want)));
    // belt & braces: a freshly focused caret must be painted even if no
    // keystroke ever triggers a damage repaint on this field (row 1 case)
    if (f.getCaret() != null) f.getCaret().setVisible(true);
  }

  /** TAB confined to the viewport (protected fields skipped, 3270 style). */
  private void chromeTab(boolean back) {
    escArmed = false;
    if (checkLocked()) return;
    ScreenCursor c = cursorFromUI();
    ScreenCursor.View v = cursorView();
    if (back) c.shiftTab(v); else c.tab(v);
    // plain caret placement here: selectAll happens only on explicit HOME key
    applyCursor(c);
  }

  private void arrowUp() { ScreenCursor c = cursorFromUI(); c.up(cursorView()); applyCursor(c); }
  private void arrowDown() { ScreenCursor c = cursorFromUI(); c.down(cursorView()); applyCursor(c); }
  private void arrowLeft() { ScreenCursor c = cursorFromUI(); c.left(cursorView()); applyCursor(c); }
  private void arrowRight() { ScreenCursor c = cursorFromUI(); c.right(cursorView()); applyCursor(c); }
  private void backspace() {
    if (panel.getBelowBottom() > 0) { keyboardLock("protected position"); return; }
    if (panel.isOnTabs()) { eraseTabsMark(-1); return; }
    if (panel.isOnMask()) { eraseMaskChar(-1); return; }
    if (panel.isOnRuler()) { eraseRulerMark(-1); return; }
    if (panel.isOnBnds()) { eraseBndsMark(-1); return; }
    if (panel.isOnTopMarker() || panel.isOnBottomMarker()) {
      int cell = markerCell(panel.getMarkerCol());
      if (cell < 0) { keyboardLock("protected position"); return; }
      if (cell == 0) return;
      editMarkerAt(cell - 1);
      int prev = ScreenGrid.prefixScreenCol(cell - 1);
      if (panel.isOnTopMarker()) panel.setOnTopMarker(true, prev);
      else panel.setOnBottomMarker(true, prev);
      panel.setMarkerTyping(true); // still typing: the command keeps its place
      panel.repaint(); return;
    }
    if (panel.isOnPlace()) {
      int cell = markerCell(panel.getMarkerCol());
      if (cell < 0) { keyboardLock("protected position"); return; }
      if (cell == 0) return;
      editPlaceAt(cell - 1);
      panel.setOnPlace(true, panel.getPlaceRow(), ScreenGrid.prefixScreenCol(cell - 1));
      panel.setPlaceTyping(true); // still typing: the cell keeps its place
      panel.repaint(); return;
    }
    if (panel.isInPrefix()) {
      if (panel.getPrefixCol() == EditPanel.PREFIX_SEP) { keyboardLock("protected position"); return; }
      int c = panel.getPrefixCol();
      if (c <= 0) return;
      String cur = panel.getPrefixEdits().getOrDefault(panel.getGridRow(), "");
      setPrefixEdit(panel.getGridRow(), PrefixField.deleteAt(cur, c - 1));
      panel.setPrefixCol(c - 1);
      panel.setPrefixTyping(true); // still typing: the cell keeps its place
      panel.repaint(); return;
    }
    // Una selezione attiva si elimina davvero (Block: coda a sinistra,
    // Text: righe unite); senza selezione resta la cancellazione di un carattere.
    Selection sel = panel.getSelection();
    if (sel != null && !sel.isEmpty() && deleteSelection()) return;
    panel.clearSelection();
    // VIEW: le celle dati sono protette (il prefisso, sopra, resta scrivibile)
    if (!buf.isEditable()) { keyboardLock(readOnlyReason()); return; }
    int row = panel.getGridRow(), col = panel.getGridCol();
    if (row < 0 || row >= buf.size() || col <= 0) return;
    Line l = buf.line(row);
    String t = l.getText();
    StringBuilder sb = new StringBuilder(t);
    int from = TextColumns.prev(t, col);
    int to = Math.min(col, sb.length());
    if (from < to) sb.delete(from, to); // a surrogate pair is deleted whole
    buf.snapshotOncePerStroke();
    buf.setText(row, sb.toString());
    buf.setDirty(true);
    panel.setGridCol(from);
    frame.refreshHeader(buf);
  }
  /** Blank one marker prefix cell (backspace/delete); cursor moves by the caller. */
  private void editMarkerAt(int col) {
    boolean top = panel.isOnTopMarker();
    String cur = top ? panel.getTopMarkEdit() : panel.getBotMarkEdit();
    String upd = PrefixField.deleteAt(cur, col);
    if (top) panel.setTopMarkEdit(upd); else panel.setBotMarkEdit(upd);
  }

  /** Blank one cell of the placeholder line-command field (backspace/delete). */
  private void editPlaceAt(int col) {
    int first = panel.getPlaceRow();
    String upd = PrefixField.deleteAt(panel.getPlaceEdits().getOrDefault(first, ""), col);
    if (upd.isEmpty()) panel.getPlaceEdits().remove(first);
    else panel.getPlaceEdits().put(first, upd);
  }
  /** Mainframe END (erase to end of line), dispatched on the logical cursor. */
  private void eraseEol() {
    escArmed = false;
    if (checkLocked()) return;
    panel.clearSelection();
    ScreenCursor c = cursorFromUI();
    switch (c.getArea()) {
      case COMMAND: {
        JTextField f = frame.getCmdRowField();
        int cols = frame.getGeometry().cols();
        int cs = CmdRow.cmdStart();
        int cw = CmdRow.cmdW(cols);
        int ss = CmdRow.scrollStart(cols);
        int caret = f.getCaretPosition();
        if (caret >= cs && caret < cs + cw) {
          // ERASE EOF works on the logical command, not only on the window
          int logical = frame.getCmdText().offset() + (caret - cs);
          frame.getCmdText().eraseToEnd(logical);
          frame.showCommandCaret(logical); // keep the cursor cell, the tail is gone
          panel.repaint(); return;
        }
        if (caret >= ss && caret < ss + CmdRow.SCROLL_W) {
          String sc = frame.getScrollText();
          int cut = Math.max(0, Math.min(sc.length(), caret - ss));
          frame.setScrollText(sc.substring(0, cut)); // command window untouched
          f.setCaretPosition(caret);
          panel.repaint(); return;
        }
        keyboardLock("protected field"); return;
      }
      case TOPMARK:
      case BOTMARK: {
        int cell = markerCell(panel.getMarkerCol());
        if (cell < 0) { keyboardLock("protected position"); return; }
        String upd = PrefixField.eraseFrom(
            c.getArea() == ScreenCursor.Area.TOPMARK ? panel.getTopMarkEdit() : panel.getBotMarkEdit(), cell);
        if (c.getArea() == ScreenCursor.Area.TOPMARK) panel.setTopMarkEdit(upd);
        else panel.setBotMarkEdit(upd);
        panel.setMarkerTyping(true); // still typing: the command keeps its place
        return;
      }
      case PLACE: {
        int mc = panel.getMarkerCol();
        if (mc > 5) { keyboardLock("protected position"); return; }
        int first = panel.getPlaceRow();
        String upd = PrefixField.eraseFrom(panel.getPlaceEdits().getOrDefault(first, ""), mc);
        if (upd.isEmpty()) panel.getPlaceEdits().remove(first);
        else panel.getPlaceEdits().put(first, upd);
        panel.setPlaceTyping(true); // still typing: the text keeps its place
        panel.repaint();
        return;
      }
      case TABS: {
        if (!buf.isEditable()) { keyboardLock(readOnlyReason()); return; } // VIEW: the row is read-only
        int mc = panel.getMarkerCol();
        if (mc < ScreenGrid.DATA_X0) {
          // the line-command field of the virtual row: clear the pending edit
          int cell = markerCell(mc);
          if (cell < 0) { keyboardLock("protected position"); return; }
          String upd = PrefixField.eraseFrom(
              panel.getTabsEdits().getOrDefault(panel.getTabsRow(), ""), cell);
          if (upd.isEmpty()) panel.getTabsEdits().remove(panel.getTabsRow());
          else panel.getTabsEdits().put(panel.getTabsRow(), upd);
          panel.setTabsTyping(true);
          panel.repaint();
          return;
        }
        int col = buf.getLeftCol() + (mc - ScreenGrid.DATA_X0) + 1;
        mvsedit.model.TabStops t = buf.getProfile().tabs;
        for (int cc = col; cc <= buf.dataWidth(); cc++) t.clear(cc);
        panel.repaint();
        return;
      }
      case MASK: {
        if (!buf.isEditable()) { keyboardLock(readOnlyReason()); return; } // VIEW: the row is read-only
        int mc = panel.getMarkerCol();
        if (mc < ScreenGrid.DATA_X0) {
          // the line-command field of the virtual row: clear the pending edit
          int cell = markerCell(mc);
          if (cell < 0) { keyboardLock("protected position"); return; }
          int mr = panel.getMaskRow();
          String upd = PrefixField.eraseFrom(panel.getMaskEdits().getOrDefault(mr, ""), cell);
          if (upd.isEmpty()) panel.getMaskEdits().remove(mr);
          else panel.getMaskEdits().put(mr, upd);
          panel.setMaskTyping(true);
          panel.repaint();
          return;
        }
        int col = buf.getLeftCol() + (mc - ScreenGrid.DATA_X0); // 0-based data column
        buf.getProfile().mask.eraseFrom(col);
        panel.repaint();
        return;
      }
      case DATA: {
        if (panel.isInPrefix()) {
          if (panel.getPrefixCol() == EditPanel.PREFIX_SEP) { keyboardLock("protected position"); return; }
          String cur = panel.getPrefixEdits().getOrDefault(panel.getGridRow(), "");
          setPrefixEdit(panel.getGridRow(), PrefixField.eraseFrom(cur, panel.getPrefixCol()));
          panel.setPrefixTyping(true); // still typing: the cell keeps its place
          panel.repaint(); return;
        }
        if (!buf.isEditable()) { keyboardLock(readOnlyReason()); return; }
        int row = panel.getGridRow(), col = panel.getGridCol();
        if (row < 0 || row >= buf.size()) return;
        Line l = buf.line(row);
        String t = l.getText();
        int cut = Math.max(0, Math.min(col, t.length()));
        if (cut >= t.length()) return; // cursor past EOL: nothing to erase
        buf.snapshotOncePerStroke();
        buf.setText(row, t.substring(0, cut));
        buf.setDirty(true);
        frame.refreshHeader(buf);
        panel.repaint(); return;
      }
      default: keyboardLock("protected position"); return; // gap handled above; BELOW/TITLE lock
    }
  }
  private void deleteAt() {
    if (panel.getBelowBottom() > 0) { keyboardLock("protected position"); return; }
    if (panel.isOnTabs()) { eraseTabsMark(0); return; }
    if (panel.isOnMask()) { eraseMaskChar(0); return; }
    if (panel.isOnRuler()) { eraseRulerMark(0); return; }
    if (panel.isOnBnds()) { eraseBndsMark(0); return; }
    if (panel.isOnTopMarker() || panel.isOnBottomMarker()) {
      int mc = panel.getMarkerCol();
      if (mc > 5) { keyboardLock("protected position"); return; }
      editMarkerAt(mc);
      panel.setMarkerTyping(true); // still typing: the command keeps its place
      panel.repaint(); return;
    }
    if (panel.isOnPlace()) {
      int mc = panel.getMarkerCol();
      if (mc > 5) { keyboardLock("protected position"); return; }
      editPlaceAt(mc);
      panel.setPlaceTyping(true); // still typing: the cell keeps its place
      panel.repaint(); return;
    }
    if (panel.isInPrefix()) {
      if (panel.getPrefixCol() == EditPanel.PREFIX_SEP) { keyboardLock("protected position"); return; }
      String cur = panel.getPrefixEdits().getOrDefault(panel.getGridRow(), "");
      setPrefixEdit(panel.getGridRow(), PrefixField.deleteAt(cur, panel.getPrefixCol()));
      panel.setPrefixTyping(true); // still typing: the cell keeps its place
      panel.repaint(); return;
    }
    // Una selezione attiva si elimina davvero (Block: coda a sinistra,
    // Text: righe unite); senza selezione resta la cancellazione di un carattere.
    Selection sel = panel.getSelection();
    if (sel != null && !sel.isEmpty() && deleteSelection()) return;
    panel.clearSelection();
    if (!buf.isEditable()) { keyboardLock(readOnlyReason()); return; }
    int row = panel.getGridRow(), col = panel.getGridCol();
    if (row < 0 || row >= buf.size()) return;
    Line l = buf.line(row);
    StringBuilder sb = new StringBuilder(l.getText());
    if (col < sb.length()) {
      int to = col + Character.charCount(sb.codePointAt(col));
      sb.delete(col, to); // a surrogate pair is deleted whole
    }
    buf.snapshotOncePerStroke();
    buf.setText(row, sb.toString());
    buf.setDirty(true);
    panel.repaint();
  }
  /**
   * Righe dati di una pagina PIENA: la capacita' del pannello, non le righe
   * disegnate adesso. In fondo al file il marker {@code Bottom of Data} occupa
   * una riga (e in cima lo fa {@code Top of Data}), quindi contare le righe
   * visibili darebbe una pagina da 1-2 righe e lo scroll (F7/F8, UP/DOWN) si
   * muoverebbe di una riga sola invece che di una pagina.
   */
  private int pageLines() {
    if (panel.getHeight() <= 0) return 20;
    int rows = Math.max(5, panel.visibleRows());
    return Math.max(1, MarkerRules.pageCapacity(rows, buf.getTopLine()));
  }
  /**
   * Default size of a bare {@code TE} text entry area: ISPF fills the display
   * from the line following the TE command down, so the area covers the data
   * rows below the caret.
   */
  private int teAreaRows() {
    return Math.max(1, pageLines() - 1);
  }
  private void afterNav(String msg) {
    frame.refreshHeader(buf);
    panel.repaint();
    if (!msg.isEmpty()) say(msg, false);
  }
}
