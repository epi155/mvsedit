package mvsedit.view;

import mvsedit.charset.CharsetCatalog;
import mvsedit.charset.CharsetContext;
import mvsedit.charset.CharsetSelection;
import mvsedit.highlight.Language;
import mvsedit.i18n.Messages;
import mvsedit.model.Buffer;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** 3270-styled frame: real menubar, tab bar, command/scroll fields, data panel, status bar. */
public class EditFrame extends JFrame {
  private final JTextField cmdRowField = new JTextField();
  /** Logical command behind the visible window (up to CmdText.MAX chars). */
  private final CmdText cmdText = new CmdText();
  private final TabBar tabBar = new TabBar();
  private final TabModel tabs = new TabModel();
  private final JLabel statusMsg = new JLabel(" ");
  private final CmdRowFilter cmdRowFilter;
  private final JLabel statusRight = new JLabel(" ");
  private final JLabel modeLabel = new JLabel("R");
  private final CardLayout cards = new CardLayout();
  private final JPanel cardsPanel = new JPanel(cards);
  private final List<EditPanel> panels = new ArrayList<>();
  private final java.util.Map<EditPanel, String> cardNames = new java.util.IdentityHashMap<>();
  // Chiavi monotone del CardLayout: mai riusate dopo una chiusura, altrimenti
  // il pannello nuovo sovrascrive la card di un tab ancora aperto.
  private final CardKeySequence cardKeys = new CardKeySequence();
  private EditPanel editPanel; // pannello attivo (CardLayout)
  private final JPanel headPanel = new JPanel(new BorderLayout());
  private final JPanel cmdPanel = new JPanel(new BorderLayout());
  private final JPanel statusPanel = new JPanel(new BorderLayout());
  private ScreenGeometry geometry;
  private FontSpec fontSpec;
  private Language language = Language.AUTO; // menu override shown; AUTO = detect
  private KbdMode kbdMode = KbdMode.PC; // menu override shown
  private SelectionMode selectionMode = SelectionMode.BLOCK; // Settings > Selection
  private Antialias antialias = Antialias.HRGB; // text AA mode shown (Settings > Antialias)
  private String charsetFind = "ISO-8859-1"; // Settings > Charset Hex (nome canonico)
  /** Charset di apertura (--charset) fuori lista: voce in piu', mai salvata. */
  private String charsetFindExtra;
  private String charsetSave = "UTF-8";      // Settings > Charset File (nome canonico)
  /** Charset scelto da Open Special fuori lista: voce in piu', mai salvata. */
  private String charsetSaveExtra;
  /** Charset the current file was read with (bold, left end of the status bar). */
  private final JLabel statusCharset = new JLabel(" ");
  /** Record width (LRECL): the maximum number of characters per line. */
  private final JLabel statusLrecl = new JLabel(" ");
  private final ButtonGroup screenGroup = new ButtonGroup();

  // controller callbacks (no-op defaults keep the frame usable standalone)
  private Runnable onSave = () -> {};
  private Runnable onNewWindow = () -> {};
  private Runnable onNewTab = () -> {};      // empty tab in THIS window
  private Runnable onOpen = () -> {};       // menu "Replace...": load in THIS window
  private Runnable onOpenOther = () -> {};  // menu "Open...": new tab (or empty window)
  private Runnable onOpenSpecial = () -> {}; // File > Open Special...
  /** File > Open Recent: indice della voce scelta nel sottomenu. */
  private java.util.function.IntConsumer onOpenRecent = i -> {};
  /** File > Open Recent > Clear List. */
  private Runnable onClearRecent = () -> {};
  /** Il menu File sta per aprirsi: il controller rilegge e rimonta la lista. */
  private Runnable onFileMenuShowing = () -> {};
  /** Sottomenu File > Open Recent (le voci le rimonta il controller). */
  private final JMenu recentMenu = new JMenu("Open Recent");
  /** Etichette correnti delle voci recenti (indice = voce del sottomenu). */
  private List<String> recentLabels = List.of();
  private Runnable onQuit = () -> {};       // menu "Quit": save, discard or stay
  private Runnable onSaveAs = () -> {};
  private Runnable onEnd = () -> {};
  private Runnable onCancel = () -> {};
  private Runnable onHelp = () -> {};
  private Runnable onHelpPrefix = () -> {};
  private Runnable onHelpPrimary = () -> {};
  private Runnable onHelpExtensions = () -> {};
  private Runnable onHelpAbout = () -> {};
  private Runnable onUndo = () -> {};
  private Runnable onRedo = () -> {};
  private Runnable onCut = () -> {};
  private Runnable onCopy = () -> {};
  private Runnable onPaste = () -> {};
  private Runnable onSelectAll = () -> {};
  private Runnable onCloseRequest = () -> {}; // window X: close like F3/END (never loses work)
  private Consumer<ScreenGeometry> onGeometry = g -> {};
  private Consumer<FontSpec> onFont = f -> {};
  private Consumer<Language> onLanguage = l -> {};
  /** A file dropped from the file manager: it opens like "Open...". */
  private Consumer<java.nio.file.Path> onFileDrop = p -> {};
  private Consumer<KbdMode> onKeymap = k -> {};
  private Consumer<SelectionMode> onSelectionMode = m -> {};
  private Consumer<Antialias> onAntialias = a -> {};
  private Consumer<String> onCharsetFind = c -> {};
  private Consumer<String> onCharsetSave = c -> {};

  /** Ultimo campo del terminale con il focus: il readout segue l'evento, non
   *  {@code getFocusOwner()} (requestFocusInWindow e' asincrono). */
  private final java.awt.event.FocusAdapter focusTrack = new java.awt.event.FocusAdapter() {
    @Override public void focusGained(java.awt.event.FocusEvent e) {
      lastFocus = e.getComponent();
      if (lastHeader != null) refreshHeader(lastHeader);
    }
  };
  /** False mentre la finestra e' disattivata: il cursore resta congelato. */
  private boolean windowActive = true;

  public EditFrame(Buffer buf) {
    this(buf, ScreenGeometry.MODEL_80x24, FontSpec.load());
  }

  public EditFrame(Buffer buf, ScreenGeometry initial) {
    this(buf, initial, FontSpec.load());
  }

  public EditFrame(Buffer buf, ScreenGeometry initial, FontSpec font) {
    super("ISPF/PDF Editor");
    this.geometry = initial == null ? ScreenGeometry.MODEL_80x24 : initial;
    this.fontSpec = font == null ? FontSpec.load() : font;
    AppIcon.apply(this); // the ISPF screen as the application icon
    setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
    addWindowListener(new WindowAdapter() {
      @Override public void windowClosing(WindowEvent e) { onCloseRequest.run(); }
    });
    // Il cursore del terminale non sparisce quando la finestra perde il fuoco:
    // resta congelato sul componente che l'aveva (vedi showsInactiveCursor).
    addWindowFocusListener(new java.awt.event.WindowFocusListener() {
      @Override public void windowGainedFocus(java.awt.event.WindowEvent e) {
        windowActive = true;
        repaintCursors();
      }
      @Override public void windowLostFocus(java.awt.event.WindowEvent e) {
        windowActive = false;
        repaintCursors();
      }
    });
    getContentPane().setBackground(Color.BLACK);
    setLayout(new BorderLayout());

    setJMenuBar(buildMenuBar());

    JPanel center = new JPanel(new BorderLayout());
    center.setBackground(Color.BLACK);

    JPanel head = headPanel;
    head.setBackground(Color.BLACK);
    head.add(tabBar, BorderLayout.CENTER);

    JPanel cmd = cmdPanel;
    cmd.setBackground(Color.BLACK);
    // one full-width 3270 row: labels included, caret roams all columns
    cmdRowField.setBackground(Color.BLACK);
    cmdRowField.setForeground(Color.WHITE);
    cmdRowField.setCaretColor(Color.WHITE);
    BlockCaret cmdCaret = new BlockCaret();
    cmdCaret.setKeepWhenInactive(() -> showsInactiveCursor(cmdRowField));
    cmdRowField.setCaret(cmdCaret);
    cmdRowField.setBorder(null);
    cmdRowFilter = new CmdRowFilter(geometry.cols(), null, cmdRowField,
        () -> getEditPanel() != null && getEditPanel().isInsertMode(), cmdText);
    ((javax.swing.text.AbstractDocument) cmdRowField.getDocument()).setDocumentFilter(cmdRowFilter);
    setCmdRow("", "PAGE");
    cmd.add(cmdRowField, BorderLayout.CENTER);

    JPanel topWrap = new JPanel(new BorderLayout());
    topWrap.setBackground(Color.BLACK);
    topWrap.add(head, BorderLayout.NORTH);
    topWrap.add(cmd, BorderLayout.SOUTH);

    center.add(topWrap, BorderLayout.NORTH);
    cardsPanel.setBackground(Color.BLACK);
    center.add(cardsPanel, BorderLayout.CENTER);
    editPanel = addPanel(new EditPanel(buf));
    // Il cursore logico vive nella riga di comando o nel pannello: il focus passa in modo
    // asincrono (requestFocusInWindow), quindi l'indicatore riga/colonna segue
    // l'evento di focus invece di leggere getFocusOwner() troppo presto.
    cmdRowField.addFocusListener(focusTrack);

    JPanel status = statusPanel;
    status.setBackground(Color.BLACK);
    status.setBorder(separatorBorder()); // 1px rule above the status bar
    statusMsg.setForeground(Color.YELLOW);
    statusRight.setForeground(new Color(80, 140, 255));
    modeLabel.setForeground(Color.YELLOW);
    statusCharset.setForeground(Color.LIGHT_GRAY); // bold: charset the file was read with
    // gap between the charset tag and the message text (BorderLayout puts them flush)
    statusCharset.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 8));
    statusLrecl.setForeground(new Color(80, 140, 255)); // record width (LRECL)
    statusLrecl.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 0));
    statusLrecl.setToolTipText(RecordWidth.tooltip(false));
    statusLrecl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    statusLrecl.addMouseListener(new java.awt.event.MouseAdapter() {
      @Override public void mouseClicked(java.awt.event.MouseEvent e) {
        if (e.getClickCount() == 2) editLrecl(); // double click: change the record width
      }
    });
    JPanel stC = new JPanel(new FlowLayout(FlowLayout.RIGHT, 20, 0));
    stC.setBackground(Color.BLACK);
    stC.add(modeLabel); stC.add(statusRight); stC.add(statusLrecl);
    status.add(statusCharset, BorderLayout.WEST); // free slot: message centre, I/R + coords right
    status.add(statusMsg, BorderLayout.CENTER);
    status.add(stC, BorderLayout.EAST);

    JPanel all = new JPanel(new BorderLayout());
    all.setBackground(Color.BLACK);
    all.add(center, BorderLayout.CENTER);
    all.add(status, BorderLayout.SOUTH);
    setContentPane(all);

    installFileDrop();
    applyFont(this.fontSpec);
    setLocationRelativeTo(null);
    tabBar.setPlusEnabled(true); // la cella + crea un tab vuoto (fase 5)
    refreshHeader(buf);
  }

  /**
   * A file dropped from the file manager opens like "Open...": the root pane
   * takes the drop, so it works over the whole window (grid, menu bar, status
   * bar). The editable chrome fields refuse the file list, so the drop lands
   * here instead of being pasted into the command row.
   */
  private void installFileDrop() {
    getRootPane().setTransferHandler(new TransferHandler() {
      @Override public boolean canImport(TransferSupport support) {
        return support.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor)
            || support.isDataFlavorSupported(FileDrop.URI_LIST);
      }

      @Override public boolean importData(TransferSupport support) {
        if (!canImport(support)) return false;
        java.util.List<java.nio.file.Path> paths = FileDrop.pathsOf(support.getTransferable());
        if (paths.isEmpty()) return false;
        for (java.nio.file.Path p : paths) onFileDrop.accept(p);
        return true;
      }
    });
  }

  /**
   * Protected chrome row: same look as a label, but focusable with a block cursor.
   * Kept Swing-editable on purpose: DefaultCaret only shows the caret on focus
   * for editable components, and an invisible caret loses the column. Writes are
   * still forbidden: the controller locks the keyboard on any write attempt
   * (see lockTyping), paste/drag is disabled here.
   */
  private static void styleChromeField(JTextField f, Color fg) {
    f.setBackground(Color.BLACK);
    f.setForeground(fg);
    f.setCaretColor(Color.WHITE);
    f.setCaret(new BlockCaret());
    f.setBorder(null);
    f.setEditable(true);
    f.setTransferHandler(null); // no paste/drag into a protected row
  }

  private JMenuBar buildMenuBar() {
    JMenuBar bar = new JMenuBar();
    // il menu e' FUORI dal terminale (nel 3270 e' il programma di emulazione a
    // disegnarlo): colori, bordi e famiglia del look and feel, non lo stile
    // bianco-su-nero della griglia
    for (String name : menuBarNames()) bar.add(barEntry(name));
    // File > Open Recent: la lista si rilegge a ogni apertura del menu, cosi'
    // mostra anche i file aperti da un'altra finestra e nasconde quelli spariti
    for (int i = 0; i < bar.getMenuCount(); i++) {
      JMenu m = bar.getMenu(i);
      if (m == null || !"File".equals(m.getText())) continue;
      m.addMenuListener(new javax.swing.event.MenuListener() {
        @Override public void menuSelected(javax.swing.event.MenuEvent e) {
          onFileMenuShowing.run();
        }
        @Override public void menuDeselected(javax.swing.event.MenuEvent e) { }
        @Override public void menuCanceled(javax.swing.event.MenuEvent e) { }
      });
      break;
    }
    // nessuna riga fra menu' e terminale: il look and feel ne disegna una sul
    // bordo basso della barra (Metal) e sembrava una cornice del 3270
    bar.setBorder(null);
    styleMenuBar(bar);
    return bar;
  }

  /**
   * The menu bar entries, in order (headless-testable). The empty "Menu" entry
   * is gone, and "Utilities" too (an empty menu that only made the bar wider:
   * on a 40-column screen the bar, not the grid, decided the window width).
   * "Screen" and "Fonts" live inside "Settings", between "Keyboard" and
   * "Antialias".
   */
  static String[] menuBarNames() {
    return new String[] { "File", "Edit", "Settings", "Language", "Help" };
  }

  /** The component of a menu bar entry. */
  private JComponent barEntry(String name) {
    JComponent entry;
    switch (name) {
      case "File": entry = menu(name, fileItems()); break;
      case "Edit": entry = menu(name, editItems()); break;
      case "Settings": entry = settingsMenu(); break;
      case "Language": entry = languageMenu(); break;
      case "Help": entry = menu(name, helpItems()); break;
      default: entry = menu(name, null); break;
    }
    char mn = menuBarMnemonic(name); // Alt+letter opens the menu
    if (mn != 0 && entry instanceof JMenu) ((JMenu) entry).setMnemonic(mn);
    return entry;
  }

  /**
   * Bar entry padding, in characters of the header font. The bar entries are
   * sized to text + 1 character instead of the Metal default (about 13px per
   * entry, font-independent): with the labels of the five entries the bar
   * stays narrower than the grid even on the smallest geometry (40 columns),
   * so it is the GRID that decides the window width, never the menu bar.
   */
  static final int BAR_ITEM_PAD_CHARS = 1;

  /**
   * Font of the menu bar and of its popups: la FAMIGLIA e lo stile sono quelli
   * di default del look and feel (il menu non e' una riga 3270); solo la
   * dimensione segue il font scelto per il terminale, come prima.
   */
  private Font menuFont() { return Fonts.ui("Menu.font", fontSpec.headerSize()); }

  private void styleMenuBar(JMenuBar bar) {
    if (bar == null) return;
    for (Component c : bar.getComponents()) { // menus AND the standalone Fonts item
      if (!(c instanceof JMenuItem)) continue;
      JMenuItem it = (JMenuItem) c;
      it.setFont(menuFont());
      fitBarItemWidth(it, barItemPad(it)); // same padding on every entry, every font
      if (it instanceof JMenu) styleMenuFonts((JMenu) it); // popups: the same font
    }
  }

  /** Bar padding in px: proportional to the font, so a smaller font keeps fitting. */
  static int barItemPad(JMenuItem it) {
    java.awt.FontMetrics fm = it.getFontMetrics(it.getFont());
    return Math.max(2, fm.charWidth('M') * BAR_ITEM_PAD_CHARS);
  }

  /**
   * Size the bar entries to text + padding, but never let the bar be wider than
   * the grid: when the natural padding does not fit (a big font on a narrow
   * screen) it is squeezed towards 0, so the window width is always the grid
   * width and never the menu bar. Headless-testable.
   */
  static void fitBarToWidth(JMenuBar bar, int available) {
    if (bar == null || available <= 0) return;
    List<JMenuItem> items = new ArrayList<>();
    int text = 0;
    for (Component c : bar.getComponents()) {
      if (!(c instanceof JMenuItem)) continue;
      items.add((JMenuItem) c);
      text += textWidth((JMenuItem) c);
    }
    if (items.isEmpty()) return;
    int room = (available - text) / items.size(); // px per entry (<= 0 when too tight)
    for (JMenuItem it : items) {
      fitBarItemWidth(it, Math.max(0, Math.min(barItemPad(it), room)));
    }
  }

  /** Width of the label only (no icon, no padding). */
  private static int textWidth(JMenuItem it) {
    String t = it.getText();
    return it.getFontMetrics(it.getFont()).stringWidth(t == null ? "" : t);
  }

  /** Font-only restyle of a menu tree (popup items keep the LAF colors). */
  private void styleMenuFonts(JMenu m) {
    for (int i = 0; i < m.getItemCount(); i++) {
      JMenuItem it = m.getItem(i);
      if (it == null) continue;
      it.setFont(menuFont());
      if (it instanceof JMenu) styleMenuFonts((JMenu) it);
    }
  }

  private JMenu menu(String name, JMenuItem[] items) {
    JMenu m = new JMenu(name);
    if (items != null) for (JMenuItem it : items) {
      if (it == null) m.addSeparator(); else m.add(it);
    }
    return m;
  }

  private JMenuItem item(String name, Runnable r) {
    JMenuItem it = new JMenuItem(name);
    it.setFont(menuFont());
    it.addActionListener(e -> r.run());
    return it;
  }

  /**
   * Builds the entries of a menu: a null name is a separator, the mnemonic is
   * the letter that picks the entry when the menu is open (0 = none).
   */
  private JMenuItem[] items(String[] names, Runnable[] actions, char[] mnemonics) {
    JMenuItem[] out = new JMenuItem[names.length];
    for (int i = 0; i < out.length; i++) {
      if (names[i] == null) continue; // separator
      out[i] = item(names[i], actions[i]);
      if (i < mnemonics.length && mnemonics[i] != 0) out[i].setMnemonic(mnemonics[i]);
    }
    return out;
  }

  /**
   * The File menu entries, in order (null = separator). Headless-testable.
   * The opening entries come first: {@code Replace...} loads the chosen file
   * in THIS tab (the file on screen is lost), {@code Open...} opens it in a
   * new tab (or reuses an empty window), {@code New Tab} opens an empty one,
   * {@code New Window} starts an independent process.
   */
  static String[] fileItemNames() {
    return new String[] {
        "New Window (Ctrl+N)", "New Tab (Ctrl+T)", "Replace...", "Open... (Ctrl+O)",
        "Open Recent", "Open Special...", null,
        "Save (Ctrl+S)", "Save As...", "End (F3)", "Cancel (Ctrl+W)", "Quit (Ctrl+Q)" };
  }

  /**
   * The mnemonic of each File entry (the letter that picks it when the menu is
   * open): N, T, R, O, L, P, S, A, E, C, Q. The separator has none (0).
   * Headless-testable: the array has one slot per entry of
   * {@link #fileItemNames()}.
   */
  static char[] fileItemMnemonics() {
    return new char[] { 'N', 'T', 'R', 'O', 'L', 'P', 0, 'S', 'A', 'E', 'C', 'Q' };
  }

  /**
   * The mnemonic of a menu bar entry (Alt+letter opens it), 0 when the entry
   * has none. Each entry has a distinct letter, so no clash.
   */
  static char menuBarMnemonic(String name) {
    if ("File".equals(name)) return 'F';
    if ("Edit".equals(name)) return 'E';
    if ("Settings".equals(name)) return 'S';
    if ("Language".equals(name)) return 'L';
    if ("Help".equals(name)) return 'H';
    return 0;
  }

  private JMenuItem[] fileItems() {
    // the actions follow the names, one by one (null = separator).
    // NOTE: lambdas, not method references: the callbacks are replaced by the
    // controller after the frame is built, so the field must be read when the
    // menu item is pressed, not when this array is built.
    Runnable[] actions = {
        () -> onNewWindow.run(), () -> onNewTab.run(), () -> onOpen.run(),
        () -> onOpenOther.run(), () -> {}, () -> onOpenSpecial.run(), null,
        () -> onSave.run(), () -> onSaveAs.run(), () -> onEnd.run(), () -> onCancel.run(),
        () -> onQuit.run() };
    JMenuItem[] out = items(fileItemNames(), actions, fileItemMnemonics());
    String[] names = fileItemNames();
    for (int i = 0; i < names.length; i++) {
      if (!"Open Recent".equals(names[i])) continue;
      recentMenu.setFont(menuFont());
      recentMenu.setMnemonic('L');
      out[i] = recentMenu;
      buildRecentMenu();
      break;
    }
    return out;
  }

  /**
   * Rimonta il sottomenu delle aperture recenti: una voce per file (la più
   * recente in alto), un separatore e {@code Clear List}. Con la lista vuota
   * il sottomenu è disabilitato. Chiamato dal controller, mai da qui.
   */
  private void buildRecentMenu() {
    recentMenu.removeAll();
    for (int i = 0; i < recentLabels.size(); i++) {
      final int index = i;
      recentMenu.add(item(recentLabels.get(i), () -> onOpenRecent.accept(index)));
    }
    if (!recentLabels.isEmpty()) recentMenu.addSeparator();
    JMenuItem clear = item("Clear List", () -> onClearRecent.run());
    clear.setMnemonic('L');
    clear.setEnabled(!recentLabels.isEmpty());
    recentMenu.add(clear);
    recentMenu.setEnabled(!recentLabels.isEmpty());
  }

  /** Le etichette delle voci recenti, nell'ordine in cui vanno mostrate. */
  public void setRecentEntries(List<String> labels) {
    recentLabels = labels == null ? List.of() : List.copyOf(labels);
    buildRecentMenu();
  }

  /** Voce recente scelta (l'indice è quello di {@link #setRecentEntries}). */
  public void setOnOpenRecent(java.util.function.IntConsumer c) {
    this.onOpenRecent = c == null ? i -> {} : c;
  }

  /** {@code File > Open Recent > Clear List}. */
  public void setOnClearRecent(Runnable r) { this.onClearRecent = r == null ? () -> {} : r; }

  /** Il menu File sta per aprirsi: il controller aggiorna la lista. */
  public void setOnFileMenuShowing(Runnable r) {
    this.onFileMenuShowing = r == null ? () -> {} : r;
  }

  /**
   * The Help menu entries, in order (headless-testable): the keyboard help
   * stays on F1, the prefix line commands and the Command ===> commands have
   * their own popups (the ISPF commands and the clone extensions are two
   * pages), and About shows the version and the credits.
   */
  static String[] helpItemNames() {
    return new String[] { "Keys (F1)", "Line commands", "Primary commands",
        "Primary extensions", "About" };
  }

  private JMenuItem[] helpItems() {
    Runnable[] actions = {
        () -> onHelp.run(), () -> onHelpPrefix.run(), () -> onHelpPrimary.run(),
        () -> onHelpExtensions.run(), () -> onHelpAbout.run() };
    String[] names = helpItemNames();
    JMenuItem[] out = new JMenuItem[names.length];
    for (int i = 0; i < out.length; i++) out[i] = item(names[i], actions[i]);
    return out;
  }

  /**
   * The Edit menu entries, in order (null = separator). Headless-testable.
   * Undo/redo, then the rectangular clipboard (the same actions as the Ctrl
   * keys).
   */
  static String[] editItemNames() {
    return new String[] {
        "Undo (Ctrl+Z)", "Redo (Ctrl+Shift+Z)", null,
        "Cut (Ctrl+X)", "Copy (Ctrl+C)", "Paste (Ctrl+V)", null,
        "Select All (Ctrl+A)" };
  }

  /** The mnemonic of each Edit entry: U, R, T, C, P, A (the separators have none). */
  static char[] editItemMnemonics() {
    return new char[] { 'U', 'R', 0, 'T', 'C', 'P', 0, 'A' };
  }

  private JMenuItem[] editItems() {
    Runnable[] actions = {
        () -> onUndo.run(), () -> onRedo.run(), null,
        () -> onCut.run(), () -> onCopy.run(), () -> onPaste.run(), null,
        () -> onSelectAll.run() };
    return items(editItemNames(), actions, editItemMnemonics());
  }

  private JMenu screenMenu() {
    JMenu m = new JMenu("Screen");
    fillScreenMenu(m);
    return m;
  }

  /** (Re)builds the Screen radios from the current geometry: at most one
   *  custom {@code CxR} entry, the four 3270 models otherwise. */
  private void fillScreenMenu(JMenu m) {
    m.removeAll();
    for (ScreenGeometry g : screenItems(geometry)) m.add(screenItem(g));
  }

  /** The Screen submenu follows a MODEL command or a menu selection: a new
   *  custom size replaces the previous one, a preset leaves no custom entry. */
  private void rebuildScreenMenu() {
    JMenu settings = findMenu(getJMenuBar(), "Settings");
    JMenu sub = findMenu(settings, "Screen");
    if (sub != null) fillScreenMenu(sub);
  }

  /**
   * The Screen menu radios for a geometry: the four 3270 models, plus the
   * current geometry when it is not one of them (a {@code --model CxR} size
   * forced on the command line, or a custom one restored from the prefs), so
   * the tick always says which geometry is on screen. Headless-testable.
   */
  static List<ScreenGeometry> screenItems(ScreenGeometry current) {
    List<ScreenGeometry> out = new ArrayList<>(ScreenGeometry.presets());
    if (current != null && !out.contains(current)) out.add(current);
    return out;
  }

  /** One Screen radio: applies the geometry and makes it the stored default. */
  private JRadioButtonMenuItem screenItem(ScreenGeometry g) {
    JRadioButtonMenuItem it = new JRadioButtonMenuItem(g.label(), g.equals(geometry));
    it.setFont(menuFont());
    it.addActionListener(e -> {
      g.save();
      onGeometry.accept(g);
    });
    screenGroup.add(it);
    return it;
  }

  /**
   * The Settings entries, in order (headless-testable): Keyboard, Screen,
   * Fonts, Antialias, Selection, Charset Hex, Charset File.
   */
  static String[] settingsItemNames() {
    return new String[] { "Keyboard", "Screen", "Fonts", "Antialias", "Selection",
        "Charset Hex", "Charset File" };
  }

  /** The mnemonic of each Settings entry: K, S, O, A, L, H, F. */
  static char[] settingsItemMnemonics() {
    return new char[] { 'K', 'S', 'O', 'A', 'L', 'H', 'F' };
  }

  /** Settings menu: Keyboard, Screen, Fonts, Antialias, Selection, charsets. */
  private JMenu settingsMenu() {
    JMenu m = new JMenu("Settings");
    JComponent[] entries = {
        keyboardSubmenu(), screenMenu(), fontItem(), antialiasSubmenu(),
        selectionSubmenu(),
        charsetSubmenu(CharsetContext.HEX), charsetSubmenu(CharsetContext.FILE) };
    char[] mnemonics = settingsItemMnemonics();
    for (int i = 0; i < entries.length; i++) {
      JMenuItem it = (JMenuItem) entries[i];
      if (i < mnemonics.length && mnemonics[i] != 0) it.setMnemonic(mnemonics[i]);
      m.add(it);
    }
    return m;
  }

  /**
   * Charset sub-menu: un radio per ogni charset della lista salvata (le scelte
   * fatte con <i>Select...</i>), con la descrizione nel tooltip, e in fondo la
   * voce <i>Select...</i> che apre il popup.
   */
  private JMenu charsetSubmenu(CharsetContext ctx) {
    JMenu m = new JMenu(ctx.title());
    m.setFont(menuFont());
    fillCharsetSubmenu(m, ctx);
    return m;
  }

  /**
   * (Ri)empie il sotto-menu dalle preferenze correnti (usato anche dopo Select).
   *
   * <p>Può comparire una voce in più, temporanea e mai salvata: in
   * <i>Charset Hex</i> il charset di apertura ({@code --charset}), in
   * <i>Charset File</i> quello scelto con <i>Open Special</i>.</p>
   */
  private void fillCharsetSubmenu(JMenu m, CharsetContext ctx) {
    m.removeAll();
    CharsetSelection sel = CharsetSelection.load(ctx);
    String cur = ctx == CharsetContext.HEX ? charsetFind : charsetSave;
    String extra = ctx == CharsetContext.HEX ? charsetFindExtra : charsetSaveExtra;
    ButtonGroup g = new ButtonGroup();
    for (String name : charsetMenuNames(sel.names(), extra)) {
      JRadioButtonMenuItem it = new JRadioButtonMenuItem(name, name.equalsIgnoreCase(cur));
      it.setFont(menuFont());
      if (name.equalsIgnoreCase(extra) && !sel.contains(name)) {
        it.setToolTipText(ctx == CharsetContext.HEX
            ? "Opening charset (--charset): applies to this window, not saved"
            : "Opening charset (Open Special): applies to this tab, not saved");
      } else {
        String desc = CharsetCatalog.describe(name);
        if (!desc.isEmpty()) it.setToolTipText(desc);
      }
      it.addActionListener(e -> {
        if (ctx == CharsetContext.HEX) onCharsetFind.accept(name);
        else onCharsetSave.accept(name);
      });
      g.add(it);
      m.add(it);
    }
    m.addSeparator();
    JMenuItem select = new JMenuItem("Select...");
    select.setFont(menuFont());
    select.setToolTipText("Choose the charsets shown in this menu");
    select.addActionListener(e -> selectCharsets(ctx));
    m.add(select);
  }

  /**
   * Le voci di un sotto-menu charset: quelle salvate, piu' l'eventuale charset
   * di apertura che nella lista non c'e' (confronto senza badare maiuscole). La
   * voce in piu' non viene mai salvata. Headless-testable.
   */
  static List<String> charsetMenuNames(List<String> saved, String extra) {
    List<String> out = new ArrayList<>(saved == null ? List.of() : saved);
    if (extra == null || extra.isEmpty()) return out;
    for (String n : out) if (n.equalsIgnoreCase(extra)) return out;
    out.add(extra);
    return out;
  }

  /**
   * Apre il popup di selezione: al ritorno con Ok la lista e' salvata e il
   * sotto-menu ricostruito; se l'attivo non c'e' piu' (non dovrebbe succedere,
   * e' protetto) si passa al primo della lista.
   */
  private void selectCharsets(CharsetContext ctx) {
    CharsetSelection before = CharsetSelection.load(ctx);
    CharsetSelection after = CharsetSelectDialog.show(this, ctx, before);
    if (after == null) return; // Annulla
    after.save();
    String cur = ctx == CharsetContext.HEX ? charsetFind : charsetSave;
    String extra = ctx == CharsetContext.HEX ? charsetFindExtra : charsetSaveExtra;
    // La voce temporanea non fa parte della lista salvata: se non e' piu'
    // l'attiva sparisce dal menu; se lo e' resta, perche' e' il charset con cui
    // il file e' stato letto (o scelto con Open Special).
    if (extra != null && !extra.equalsIgnoreCase(cur)) {
      if (ctx == CharsetContext.HEX) charsetFindExtra = null;
      else charsetSaveExtra = null;
    }
    if (!after.contains(cur) && !cur.equalsIgnoreCase(extra)) {
      String first = after.names().get(0);
      if (ctx == CharsetContext.HEX) onCharsetFind.accept(first);
      else onCharsetSave.accept(first);
    }
    rebuildCharsetSubmenu(ctx);
    editPanel.requestFocusInWindow();
  }

  /** Ricostruisce il sotto-menu del contesto dopo un Select andato a buon fine. */
  private void rebuildCharsetSubmenu(CharsetContext ctx) {
    JMenu settings = findMenu(getJMenuBar(), "Settings");
    JMenu sub = findMenu(settings, ctx.title());
    if (sub != null) fillCharsetSubmenu(sub, ctx);
  }

  /** Keyboard mapping submenu (PC = Ctrl keys inert, HOST = RightCtrl Enter). */
  private JMenu keyboardSubmenu() {
    JMenu m = new JMenu("Keyboard");
    m.setFont(menuFont());
    ButtonGroup g = new ButtonGroup();
    for (KbdMode k : KbdMode.values()) {
      JRadioButtonMenuItem it = new JRadioButtonMenuItem(k.label(), k == kbdMode);
      it.setFont(menuFont());
      it.addActionListener(e -> onKeymap.accept(k));
      g.add(it);
      m.add(it);
    }
    return m;
  }

  /** Text antialiasing submenu (Off / HRGB / GASP). */
  private JMenu antialiasSubmenu() {
    JMenu m = new JMenu("Antialias");
    m.setFont(menuFont());
    ButtonGroup g = new ButtonGroup();
    for (Antialias a : Antialias.values()) {
      JRadioButtonMenuItem it = new JRadioButtonMenuItem(a.label(), a == antialias);
      it.setFont(menuFont());
      it.addActionListener(e -> onAntialias.accept(a));
      g.add(it);
      m.add(it);
    }
    return m;
  }

  /** Text selection mode: Block (rectangle) or Text (stream). */
  private JMenu selectionSubmenu() {
    JMenu m = new JMenu("Selection");
    m.setFont(menuFont());
    ButtonGroup g = new ButtonGroup();
    for (SelectionMode k : SelectionMode.values()) {
      JRadioButtonMenuItem it = new JRadioButtonMenuItem(k.label(), k == selectionMode);
      it.setFont(menuFont());
      it.setToolTipText(k == SelectionMode.BLOCK
          ? "Rectangular block: the same columns on every selected row"
          : "Text stream: from the anchor to the caret, first and last row partial");
      it.addActionListener(e -> onSelectionMode.accept(k));
      g.add(it);
      m.add(it);
    }
    return m;
  }

  /**
   * A plain JMenuItem placed directly on a JMenuBar keeps Swing's check-icon /
   * accelerator reservation plus elastic max size, looking like a gap before
   * the next entry. Pin preferred and maximum width to the measured text so it
   * behaves like the sibling JMenu entries. Headless-testable.
   */
  static void fitBarItemWidth(JMenuItem m, int pad) {
    if (m == null) return;
    m.setPreferredSize(null);
    m.setMaximumSize(null);
    Dimension natural = m.getPreferredSize();
    FontMetrics fm = m.getFontMetrics(m.getFont());
    int w = fm.stringWidth(m.getText() == null ? "" : m.getText()) + Math.max(0, pad);
    m.setPreferredSize(new Dimension(w, natural.height));
    m.setMaximumSize(new Dimension(w, Short.MAX_VALUE));
  }

  /** The "Fonts" entry inside Settings: opening the dialog, not a menu. */
  private JMenuItem fontItem() {
    JMenuItem m = new JMenuItem("Fonts");
    m.setFont(menuFont());
    m.addActionListener(e -> openFontDialog());
    return m;
  }

  private void openFontDialog() {
    // this frame IS the owner (getWindowAncestor of a top-level frame is null):
    // a null owner would place the dialog on the primary screen instead
    FontDialog dlg = new FontDialog(this, fontSpec, spec -> onFont.accept(spec));
    FontSpec sel = dlg.choose();
    if (sel != null) onFont.accept(sel);
  }

  private JMenu languageMenu() {
    JMenu m = new JMenu("Language");
    ButtonGroup g = new ButtonGroup();
    for (Language l : Language.values()) {
      JRadioButtonMenuItem it = new JRadioButtonMenuItem(l.label(), l == language);
      it.setFont(menuFont());
      it.addActionListener(e -> onLanguage.accept(l));
      g.add(it);
      m.add(it);
    }
    return m;
  }

  /** Resize to an exact 3270 geometry (fixed-size window, like the mainframe). */
  public void applyGeometry(ScreenGeometry g) {
    if (g == null) return;
    // preserve values across the span move: the logical command survives in
    // full, the scroll value is read with the old cols first
    String cmd = cmdText.text();
    String scroll = getScrollText();
    this.geometry = g;
    cmdRowFilter.setCols(g.cols());
    setCmdRow(cmd, scroll);
    // la geometria e' della finestra, non del tab: ogni pannello nel
    // CardLayout deve adottarla, altrimenti tornando su un tab aperto prima
    // del cambio si rivede la vecchia dimensione
    for (EditPanel p : panels) p.setGeometry(g.cols(), g.dataLines());
    refreshTabBar(); // tab + Columns follow the new width
    int ch = Math.max(1, editPanel.cellHeight());
    // command row is a 3270 row (exactly one grid cell); the tab bar and the
    // emulator menubar/statusbar keep natural height outside the count
    forceRowHeight(headPanel, ch);
    forceRowHeight(cmdPanel, ch);
    resetRowHeight(getJMenuBar());
    resetRowHeight(statusPanel);
    // the bar must never be the widest component: on a 40-column screen (or
    // with a big font) its padding is squeezed instead of the grid
    rebuildScreenMenu(); // a new CxR replaces the old custom entry
    fitBarToWidth(getJMenuBar(), editPanel.getPreferredSize().width);
    refreshMenuSelection();
    setResizable(false);
    pack();
    if (lastHeader != null) refreshHeader(lastHeader); // Columns indicator follows the new width
  }

  /** Etichetta del tab per un buffer senza file ({@code noname}). */
  private static String tabName(Buffer b) {
    String n = b == null ? null : b.getDatasetName();
    if (n == null || n.trim().isEmpty() || "UNNAMED".equals(n)) return TabLabel.NONAME;
    return TabLabel.of(n);
  }

  /** Aggiorna il tab attivo (nome, icona dirty), l'indicatore Columns e il
   *  titolo della finestra. */
  private void refreshTabBar() {
    Buffer b = lastHeader;
    if (b == null) return;
    setTitle(WindowTitle.of(b.getDatasetName()));
    if (tabBar.getTabs().size() != tabs.size()) tabBar.setTabs(tabs.items(), tabs.active());
    int act = tabs.active();
    if (act >= 0) {
      TabModel.TabItem cur = tabs.get(act);
      String name = tabName(b);
      // a ogni movimento del cursore refreshHeader passa di qui: cambiare solo
      // il tab attivo e solo quando nome o '*' cambiano davvero
      if (!name.equals(cur.name) || cur.dirty != b.isDirty()) {
        tabs.setDirty(act, b.isDirty());
        tabs.setLabel(act, name, cur.path);
        tabBar.updateTab(act, tabs.get(act));
      }
    }
    tabBar.setColumns(ColumnsIndicator.text(b.getLeftCol(), b.dataWidth(),
        Math.max(10, editPanel.visibleCols())));
  }

  /**
   * Pin a chrome strip to one grid-cell height while keeping a fresh natural
   * width: a previous forced size must NOT be re-read as the natural one,
   * otherwise the window width freezes at the first pack() and font/size
   * changes only ever adjust the height.
   *
   * <p>The width is the CURRENT natural width of the strip: freezing the old
   * one would keep the window at the previous geometry (132 columns) when the
   * screen is narrowed to 80.
   */
  static void forceRowHeight(java.awt.Component c, int ch) {
    if (c == null || ch <= 0) return;
    c.setPreferredSize(null);
    java.awt.Dimension p = c.getPreferredSize();
    c.setPreferredSize(new java.awt.Dimension(Math.max(1, p.width), ch));
  }
  private static void resetRowHeight(java.awt.Component c) {
    if (c == null) return;
    c.setPreferredSize(null); // natural (emulator chrome) height
  }

  /** Thin gray rule of the status bar (the menubar keeps the look and feel's
   *  own border now that it is styled as a normal menu). */
  private static final Color RULE_GRAY = new Color(128, 128, 128);

  /** 1px top rule splitting data area from the status bar, with a 4px black
   *  gap so it never touches the last data row. Headless-testable.
   *  (Il menu non ha piu' la sua riga: la barra e' senza bordo.) */
  static javax.swing.border.Border separatorBorder() {
    return BorderFactory.createCompoundBorder(
        BorderFactory.createEmptyBorder(4, 0, 0, 0),
        BorderFactory.createMatteBorder(1, 0, 0, 0, RULE_GRAY));
  }

  /** Apply a new font everywhere and resize the window to the same char grid. */
  public void applyFont(FontSpec spec) {
    this.fontSpec = spec;
    tabBar.setFont(menuFont()); // tab classici: famiglia e dimensione del menu
    cmdRowField.setFont(Fonts.grid(spec));
    statusMsg.setFont(Fonts.status(spec));
    statusRight.setFont(Fonts.status(spec));
    statusCharset.setFont(Fonts.status(spec).deriveFont(java.awt.Font.BOLD));
    statusLrecl.setFont(Fonts.status(spec));
    modeLabel.setFont(Fonts.status(spec));
    for (EditPanel p : panels) p.setFontSpec(spec);
    styleMenuBar(getJMenuBar()); // re-fits every bar entry with the new font
    // route through applyGeometry so the panel always has a geometry before pack()
    applyGeometry(this.geometry);
  }

  private void refreshMenuSelection() {
    JMenuBar bar = getJMenuBar();
    if (bar == null) return;
    selectRadio(findMenu(bar, "Language"), language.label());
    JMenu settings = findMenu(bar, "Settings");
    if (settings != null) {
      selectRadio(findMenu(settings, "Screen"), geometry.label());
      selectRadio(findMenu(settings, "Keyboard"), kbdMode.label());
      selectRadio(findMenu(settings, "Selection"), selectionMode.label());
      selectRadio(findMenu(settings, "Antialias"), antialias.label());
      selectRadio(findMenu(settings, "Charset Hex"), charsetFind);
      selectRadio(findMenu(settings, "Charset File"), charsetSave);
    }
  }

  private static JMenu findMenu(JMenuBar bar, String name) {
    if (bar == null) return null;
    for (int i = 0; i < bar.getMenuCount(); i++) {
      JMenu m = bar.getMenu(i);
      if (m != null && name.equals(m.getText())) return m;
    }
    return null;
  }

  private static JMenu findMenu(JMenu parent, String name) {
    if (parent == null) return null;
    for (int i = 0; i < parent.getItemCount(); i++) {
      JMenuItem it = parent.getItem(i);
      if (it instanceof JMenu && name.equals(it.getText())) return (JMenu) it;
    }
    return null;
  }

  /** Check the radio item whose text matches label (others in the group uncheck). */
  private static void selectRadio(JMenu m, String label) {
    if (m == null) return;
    for (int i = 0; i < m.getItemCount(); i++) {
      JMenuItem it = m.getItem(i);
      if (it instanceof JRadioButtonMenuItem) it.setSelected(label.equals(it.getText()));
    }
  }

  /** Menu override shown (AUTO = detect); does not itself change highlighting. */
  public void setLanguage(Language l) { this.language = l == null ? Language.AUTO : l; refreshMenuSelection(); }
  public Language getLanguage() { return language; }

  public ScreenGeometry getGeometry() { return geometry; }
  public FontSpec getFontSpec() { return fontSpec; }
  public JTextField getCmdRowField() { return cmdRowField; }
  public TabBar getTabBar() { return tabBar; }
  public TabModel getTabs() { return tabs; }
  public EditPanel getEditPanel() { return editPanel; }

  /** Pannelli ospitati nel CardLayout (uno per tab). */
  public List<EditPanel> getPanels() { return java.util.Collections.unmodifiableList(panels); }

  /**
   * Aggiunge un pannello al CardLayout senza mostrarlo. Geometria, font e
   * antialias sono quelli correnti della finestra; il controller gli attacca
   * key listener e callback del tab.
   */
  public EditPanel addPanel(EditPanel p) {
    if (p == null || panels.contains(p)) return p;
    panels.add(p);
    String key = cardKeys.next();
    cardNames.put(p, key);
    p.setFontSpec(fontSpec);
    p.setAntialias(antialias);
    if (geometry != null) p.setGeometry(geometry.cols(), geometry.dataLines());
    p.addFocusListener(focusTrack);
    cardsPanel.add(p, key);
    if (editPanel == null) editPanel = p;
    return p;
  }

  /** Mostra il pannello del tab attivo; gli altri restano nel CardLayout. */
  public void showPanel(EditPanel p) {
    if (p == null || !panels.contains(p)) return;
    // difesa: il pannello deve sempre seguire la geometria della finestra,
    // anche se e' stato costruito/ospitato in un altro momento
    if (geometry != null) p.setGeometry(geometry.cols(), geometry.dataLines());
    editPanel = p;
    cards.show(cardsPanel, cardNames.get(p));
    // header, status e tab bar li aggiorna il controller con il buffer del tab
  }

  /** Rimuove il pannello di un tab chiuso dal CardLayout. */
  public void removePanel(EditPanel p) {
    if (p == null) return;
    String key = cardNames.remove(p);
    if (key == null || !panels.remove(p)) return;
    cardsPanel.remove(p);
    if (editPanel == p) editPanel = panels.isEmpty() ? null : panels.get(0);
  }

  /**
   * Sincronizza la barra con l'elenco dei tab del controller (che e'
   * l'autorita'): struttura e tab attivo in un colpo solo.
   */
  public void syncTabs(List<TabModel.TabItem> items, int activeIndex) {
    tabs.setAll(items, activeIndex);
    tabBar.setTabs(tabs.items(), tabs.active());
    tabBar.scrollToActive();
  }

  /** Aggiunge un tab in coda alla barra senza attivarlo. */
  public void addTabItem(TabModel.TabItem item) {
    if (item == null) return;
    tabs.add(item);
    tabBar.setTabs(tabs.items(), tabs.active());
  }

  /** Rimuove un tab dalla barra (il modello rifiuta l'ultimo). */
  public void removeTabItem(int index) {
    if (tabs.remove(index) != null) tabBar.setTabs(tabs.items(), tabs.active());
  }

  /** Attiva un tab della barra e lo porta in vista. */
  public void selectTab(int index) {
    if (!tabs.select(index)) return;
    tabBar.setTabs(tabs.items(), tabs.active());
    tabBar.scrollToActive();
  }

  /** Porta in vista il tab attivo (dopo F9/Shift+F9). */
  public void scrollToActiveTab() { tabBar.scrollToActive(); }

  public CmdRowFilter getCmdRowFilter() { return cmdRowFilter; }
  public void setOnCmdViolation(Runnable r) { cmdRowFilter.setOnViolation(r); }
  /** Command field at its maximum length: a distinct keyboard-lock reason. */
  public void setOnCmdFull(Runnable r) { cmdRowFilter.setOnFull(r); }

  /** Logical command behind the window (full value, past the visible span). */
  public CmdText getCmdText() { return cmdText; }

  /** Command/scroll values (trimmed). */
  public String getCommandText() { return cmdText.text().trim(); }
  public String getScrollText() { return CmdRow.getScrollText(cmdRowField.getText(), geometry.cols()); }

  /** Rewrite the row preserving values (used on clear and geometry change). */
  public void setCmdRow(String cmd, String scroll) {
    cmdText.setText(cmd == null ? "" : cmd);
    cmdText.clampOffset(CmdRow.cmdW(geometry.cols()));
    renderCmdRow(scroll, CmdRow.cmdStart());
  }

  /** Re-render the visible window from the logical text and place the caret. */
  private void renderCmdRow(String scroll, int caretCell) {
    cmdRowFilter.render(scroll, caretCell);
  }

  /** HOME on the command row: back to the first character of the whole text. */
  public void commandHome() {
    cmdText.clearSelection();
    cmdText.setOffset(0);
    renderCmdRow(getScrollText(), CmdRow.cmdStart());
    cmdRowField.requestFocusInWindow();
  }

  /**
   * Ctrl+End in the command field: caret just after the last character of the
   * whole command ({@code cmdText.length()}), even when it is hidden (the
   * window scrolls there), as in a text editor. The labels and the Scroll
   * field are left alone; plain End keeps the ISPF erase-to-end-of-line.
   */
  public void commandCaretToEnd() {
    if (!CmdRow.inCmdArea(cmdRowField.getCaretPosition(), geometry.cols())) return;
    showCommandCaret(cmdText.length());
    cmdRowField.requestFocusInWindow();
  }

  /** Show the window around a logical caret (RETRIEVE and ERASE EOF). */
  public void showCommandCaret(int logical) {
    cmdText.clearSelection();
    int width = CmdRow.cmdW(geometry.cols());
    int off = cmdText.offsetForCaret(logical, width);
    cmdText.setOffset(off);
    int cell = Math.max(0, Math.min(width - 1, logical - off));
    renderCmdRow(getScrollText(), CmdRow.cmdStart() + cell);
  }

  /** Rewrite only the scroll value, leaving the command window and caret alone. */
  public void setScrollText(String scroll) {
    renderCmdRow(scroll, cmdRowField.getCaretPosition());
  }

  /** Ctrl+A on the command row, by caret area (command / scroll / labels). */
  public void commandSelectAll() { cmdRowFilter.selectAllByArea(); }

  /** Shift+Home on the command row: select to the start of the caret area. */
  public void commandSelectToStart() { cmdRowFilter.selectToEdge(false); }

  /** Shift+End on the command row: select to the end of the caret area. */
  public void commandSelectToEnd() { cmdRowFilter.selectToEdge(true); }

  /** Shift+Left/Right on the command row: extend the logical selection. */
  public void commandShift(boolean right) { cmdRowFilter.extendSelection(right); }

  /** Ctrl+C with a logical selection (the hidden text included). */
  public boolean commandCopy() { return cmdRowFilter.copySelection(); }

  /** Ctrl+X with a logical selection (the hidden text included). */
  public boolean commandCut() { return cmdRowFilter.cutSelection(); }

  /** Paste over the logical selection; false only on a result over 512 chars. */
  public boolean commandPasteSelection() { return cmdRowFilter.pasteOverSelection(); }

  /** Plain arrows with a selection collapse it to its start/end. */
  public void collapseCommandSelection(boolean toEnd) {
    cmdRowFilter.collapseSelection(toEnd);
  }

  /** Drop the command logical selection (navigation away, HOME, geometry). */
  public void clearCommandSelection() { cmdRowFilter.clearSelection(); }

  /**
   * RIGHT on the command row: move the logical caret one char, scrolling the
   * window when the next character is hidden. Returns {@code false} when the
   * caret is at the real end (the caller then lets {@code ScreenCursor} move
   * on to the label / scroll field).
   */
  public boolean commandRight() {
    if (cmdText.hasSelection()) { cmdRowFilter.collapseSelection(true); return true; }
    int width = CmdRow.cmdW(geometry.cols());
    int start = CmdRow.cmdStart();
    int cell = cmdRowField.getCaretPosition() - start;
    if (cell < 0 || cell >= width) return false;
    int logical = cmdText.offset() + cell;
    if (logical >= cmdText.length()) return false;
    commandCaretTo(logical + 1, width);
    return true;
  }

  /**
   * LEFT on the command row: same rules as {@link #commandRight()}; at the
   * first character of a window scrolled right it reveals the hidden text.
   */
  public boolean commandLeft() {
    if (cmdText.hasSelection()) { cmdRowFilter.collapseSelection(false); return true; }
    int width = CmdRow.cmdW(geometry.cols());
    int start = CmdRow.cmdStart();
    int cell = cmdRowField.getCaretPosition() - start;
    if (cell < 0 || cell >= width) return false;
    int logical = cmdText.offset() + cell;
    if (logical <= 0) return false;
    commandCaretTo(logical - 1, width);
    return true;
  }

  private void commandCaretTo(int logical, int width) {
    int start = CmdRow.cmdStart();
    int off = cmdText.offsetForCaret(logical, width);
    if (off == cmdText.offset()) {
      cmdRowField.setCaretPosition(start + (logical - off));
    } else {
      cmdText.setOffset(off);
      renderCmdRow(getScrollText(), start + (logical - off));
    }
  }

  /** Menu override shown; does not itself change key handling. */
  public void setKeymap(KbdMode k) { this.kbdMode = k == null ? KbdMode.PC : k; refreshMenuSelection(); }
  public KbdMode getKeymap() { return kbdMode; }
  public void setOnKeymap(Consumer<KbdMode> c) { this.onKeymap = c; }

  /** Settings &gt; Selection (Block/Text): menu check only, the controller applies it. */
  public void setSelectionMode(SelectionMode m) {
    this.selectionMode = m == null ? SelectionMode.BLOCK : m;
    refreshMenuSelection();
  }
  public SelectionMode getSelectionMode() { return selectionMode; }
  public void setOnSelectionMode(Consumer<SelectionMode> c) { this.onSelectionMode = c == null ? m -> {} : c; }

  /** Menu override shown; the frame does not itself repaint the grid (controller applies it). */
  public void setAntialias(Antialias a) { this.antialias = a == null ? Antialias.HRGB : a; refreshMenuSelection(); }
  public Antialias getAntialias() { return antialias; }
  public void setOnAntialias(Consumer<Antialias> c) { this.onAntialias = c; }

  /** Menu override shown; the engine does the X'..' decoding (controller applies it). */
  public void setCharsetFind(String name) {
    this.charsetFind = name == null || name.isEmpty() ? "ISO-8859-1" : name;
    refreshMenuSelection();
  }
  public String getCharsetFind() { return charsetFind; }
  public void setOnCharsetFind(Consumer<String> c) { this.onCharsetFind = c; }

  /**
   * Voce in piu' nel sotto-menu <i>Charset Hex</i>: il charset di apertura
   * ({@code --charset}) quando non e' fra quelli scelti. Non viene mai salvata
   * e il tooltip dice da dove viene; la ricostruzione del menu la toglie appena
   * non e' piu' l'attiva (o dopo un {@code Select...}).
   */
  public void setCharsetFindExtra(String name) {
    this.charsetFindExtra = name == null || name.isEmpty() ? null : name;
    rebuildCharsetSubmenu(CharsetContext.HEX);
  }
  public String getCharsetFindExtra() { return charsetFindExtra; }

  /** Menu override shown; it also recolours the read-charset tag (controller applies it). */
  public void setCharsetSave(String name) {
    this.charsetSave = name == null || name.isEmpty() ? "UTF-8" : name;
    refreshMenuSelection();
    refreshReadCharset();
  }
  public String getCharsetSave() { return charsetSave; }
  public void setOnCharsetSave(Consumer<String> c) { this.onCharsetSave = c; }

  /**
   * Voce in piu' nel sotto-menu <i>Charset File</i>: il charset scelto con
   * <i>Open Special</i> quando non e' fra quelli salvati. Vive quanto il tab e
   * non viene mai salvata; sparisce appena non e' piu' l'attiva.
   */
  public void setCharsetSaveExtra(String name) {
    this.charsetSaveExtra = name == null || name.isEmpty() ? null : name;
    rebuildCharsetSubmenu(CharsetContext.FILE);
  }
  public String getCharsetSaveExtra() { return charsetSaveExtra; }

  public void setOnSave(Runnable r) { this.onSave = r; }
  public void setOnNewWindow(Runnable r) { this.onNewWindow = r; }
  /** Empty tab in this window ({@code File > New Tab}, Ctrl+T, the {@code +} cell). */
  public void setOnNewTab(Runnable r) { this.onNewTab = r == null ? () -> {} : r; }
  public void setOnOpen(Runnable r) { this.onOpen = r; }
  public void setOnOpenOther(Runnable r) { this.onOpenOther = r; }
  /** File &gt; Open Special: file chooser with View/Fixed/charset/LRECL. */
  public void setOnOpenSpecial(Runnable r) { this.onOpenSpecial = r == null ? () -> {} : r; }
  /** A file dropped from the file manager (it opens like "Open..."). */
  public void setOnFileDrop(Consumer<java.nio.file.Path> c) {
    this.onFileDrop = c == null ? p -> {} : c;
  }
  public void setOnSaveAs(Runnable r) { this.onSaveAs = r; }
  public void setOnEnd(Runnable r) { this.onEnd = r; }
  public void setOnCancel(Runnable r) { this.onCancel = r; }
  public void setOnHelp(Runnable r) { this.onHelp = r; }
  public void setOnHelpPrefix(Runnable r) { this.onHelpPrefix = r; }
  public void setOnHelpPrimary(Runnable r) { this.onHelpPrimary = r; }
  public void setOnHelpExtensions(Runnable r) { this.onHelpExtensions = r; }
  public void setOnHelpAbout(Runnable r) { this.onHelpAbout = r; }
  public void setOnUndo(Runnable r) { this.onUndo = r; }
  public void setOnRedo(Runnable r) { this.onRedo = r; }
  public void setOnCut(Runnable r) { this.onCut = r; }
  public void setOnCopy(Runnable r) { this.onCopy = r; }
  public void setOnPaste(Runnable r) { this.onPaste = r; }
  public void setOnSelectAll(Runnable r) { this.onSelectAll = r; }
  public void setOnCloseRequest(Runnable r) { this.onCloseRequest = r; }
  public void setOnQuit(Runnable r) { this.onQuit = r; }
  public void setOnGeometry(Consumer<ScreenGeometry> c) { this.onGeometry = c; }
  public void setOnFont(Consumer<FontSpec> c) { this.onFont = c; }
  public void setOnLanguage(Consumer<Language> c) { this.onLanguage = c; }

  public void refreshHeader(Buffer b) {
    this.lastHeader = b;
    refreshTabBar();
    statusRight.setText(cursorPos(b));
    modeLabel.setText(editPanel.isInsertMode() ? "I" : "R");
    refreshReadCharset();
    refreshLrecl();
  }

  /**
   * True quando la finestra e' disattivata e {@code c} era l'ultimo componente
   * con il focus: il suo cursore resta congelato invece di sparire. Un
   * passaggio di focus interno alla finestra non lo mostra mai due volte.
   */
  boolean showsInactiveCursor(java.awt.Component c) {
    return CursorVisibility.show(false, windowActive, c != null && c == lastFocus);
  }

  /** Ripaint dei cursori dopo un cambio di focus della finestra. */
  private void repaintCursors() {
    cmdRowField.repaint();
    for (EditPanel p : panels) p.repaint();
  }

  private Buffer lastHeader; // last buffer shown, for the charset tag refresh
  /** Ultimo dei campi del terminale (comando o pannello) con il focus. */
  private java.awt.Component lastFocus;

  /** Record width (LRECL) shown on the right of the status bar. */
  private void refreshLrecl() {
    if (lastHeader == null) return;
    boolean fixed = lastHeader.isFixedLrecl();
    statusLrecl.setText(RecordWidth.label(lastHeader.getLrecl(), fixed));
    statusLrecl.setToolTipText(RecordWidth.tooltip(fixed));
  }

  /**
   * Double click on the LRECL label: change the record width (the maximum
   * number of characters per line), which is also the right limit of the
   * horizontal scroll. In a fixed-record VIEW the width is a file attribute
   * ({@code --lrecl}) and cannot be changed: only a message.
   */
  private void editLrecl() {
    if (lastHeader == null) return;
    if (lastHeader.isFixedLrecl()) {
      setStatus(RecordWidth.fixedMessage(lastHeader.getLrecl()), true);
      return;
    }
    Buffer b = lastHeader;
    int cur = b.getLrecl();
    while (true) {
      String input = AppIcon.digitsInput(this, Messages.get("lrecl.title"),
          Messages.get("lrecl.prompt"), Messages.get("lrecl.field"),
          String.valueOf(cur), RecordWidth.MAX_DIGITS);
      if (input == null) return; // cancelled
      int n = RecordWidth.parse(input);
      if (n < 0) {
        AppIcon.message(this, Messages.get("lrecl.title"),
            Messages.format("lrecl.invalid", Integer.MAX_VALUE),
            JOptionPane.WARNING_MESSAGE);
        continue; // back to the field with the value still there
      }
      b.setLrecl(n);
      b.getProfile().rightBound = Math.min(b.getProfile().rightBound, n);
      // una larghezza piu' stretta non deve lasciare la finestra oltre la fine
      b.setLeftCol(mvsedit.scroll.ScrollEngine.clampLeft(
          b.getLeftCol(), b, Math.max(1, editPanel.visibleCols())));
      refreshHeader(b);
      editPanel.repaint();
      return;
    }
  }

  /** Bold tag on the left of the status bar: charset the file was read with.
   *  Red when it differs from Settings > Charset File (the setting changed after
   *  the load, or the file was not valid in it). */
  private void refreshReadCharset() {
    if (lastHeader == null) return;
    String rc = lastHeader.getReadCharset();
    statusCharset.setText(rc == null || rc.isEmpty() ? " " : rc);
    boolean fixed = lastHeader.isFixedLrecl();
    boolean matches = rc != null && rc.equalsIgnoreCase(charsetSave);
    // un buffer fixed usa sempre il charset di lettura: il Charset File non
    // entra nel confronto, quindi il tag resta neutro e non rosso
    statusCharset.setForeground(fixed || matches ? Color.LIGHT_GRAY : ColorTheme3270.KEYWORD_RED);
    statusCharset.setToolTipText(fixed
        ? "read as " + rc + "  ·  fixed records keep this charset"
        : "read as " + rc + "  ·  Charset File = " + charsetSave);
  }

  /**
   * L'indicatore riga/colonna della status bar bassa: la posizione VERA sul
   * file (riga 1-based senza il troncamento a 6 cifre del prefisso, colonna
   * 1-based del record) oppure {@code —/—} fuori dal testo del file. Il
   * cursore sui marker, sulle righe virtuali ({@code =COLS>}, {@code =BNDS>}),
   * sulla riga dei messaggi di esclusione e sulle righe di servizio del
   * terminale (titolo, riga di comando) non ha una posizione sul file; nel
   * prefisso e sul separatore la riga c'e' ma la colonna no ({@code R/—}).
   */
  private String cursorPos(Buffer b) {
    PosReadout.Area area = readoutArea();
    if (area != PosReadout.Area.PREFIX && area != PosReadout.Area.SEPARATOR
        && area != PosReadout.Area.TEXT) return PosReadout.none();
    int row = editPanel.getGridRow();
    if (row < 0 || row >= b.size()) return PosReadout.none(); // nessuna riga del file
    int fileRow = mvsedit.prefix.InsertPending.displayNumber(b, row);
    if (area != PosReadout.Area.TEXT) return PosReadout.rowOnly(fileRow);
    return PosReadout.rowCol(fileRow, editPanel.getGridCol() + 1);
  }

  /** L'area del terminale in cui sta il cursore (per l'indicatore riga/colonna). */
  private PosReadout.Area readoutArea() {
    // l'ultimo campo ad avere il focus: requestFocusInWindow e' asincrono,
    // getFocusOwner() sarebbe ancora il campo precedente al momento del refresh
    if (lastFocus == cmdRowField) return PosReadout.Area.COMMAND;
    if (editPanel.isOnTopMarker() || editPanel.isOnBottomMarker()
        || editPanel.getBelowBottom() > 0) return PosReadout.Area.MARKER;
    if (editPanel.isOnRuler()) return PosReadout.Area.RULER;
    if (editPanel.isOnBnds()) return PosReadout.Area.BNDS;
    if (editPanel.isOnTabs()) return PosReadout.Area.TABS;
    if (editPanel.isOnMask()) return PosReadout.Area.MASK;
    if (editPanel.isOnPlace()) return PosReadout.Area.PLACE;
    if (editPanel.isInPrefix()) {
      return editPanel.getPrefixCol() >= EditPanel.PREFIX_SEP
          ? PosReadout.Area.SEPARATOR : PosReadout.Area.PREFIX;
    }
    return PosReadout.Area.TEXT;
  }

  public void setStatus(String s) { setStatus(s, false); }
  /** Sole message line (the data panel has no message row). */
  public void setStatus(String s, boolean err) {
    // a message may echo a file string (FIND X'..'): control characters have
    // no glyph, show the substitute square here too
    statusMsg.setText(s == null || s.isEmpty() ? " " : CtrlGlyphs.display(s));
    statusMsg.setForeground(err ? ColorTheme3270.KEYWORD_RED : Color.YELLOW);
  }

  /**
   * Ridisegna SUBITO la barra di stato. Serve all'avanzamento di FIND/CHANGE:
   * la scansione tiene occupato l'EDT, quindi il repaint asincrono arriverebbe
   * solo a comando finito e l'animazione non si vedrebbe.
   *
   * <p>Si ridisegna l'intero pannello, sfondo compreso, non il solo testo: la
   * {@link JLabel} non è opaca, e ridipingendo solo il rettangolo del testo su
   * alcuni look-and-feel resta visibile il glifo del frame precedente (si
   * vedevano due caratteri affiancati, es. {@code \/}).</p>
   *
   * <p>{@link Toolkit#sync()} forza inoltre la presentazione del frame: con
   * l'EDT occupato nessuno torna al ciclo degli eventi e senza sync i frame
   * intermedi dell'animazione {@code | / - \} possono restare nella coda
   * grafica, facendola sembrare ferma su due soli glifi.</p>
   */
  public void flushStatus() {
    if (!statusMsg.isShowing()) return;
    statusPanel.paintImmediately(0, 0, statusPanel.getWidth(), statusPanel.getHeight());
    Toolkit.getDefaultToolkit().sync();
  }
}
