package mvsedit.view;

import mvsedit.charset.CharsetCatalog;
import mvsedit.charset.CharsetContext;
import mvsedit.charset.CharsetEntry;
import mvsedit.charset.CharsetFamily;
import mvsedit.charset.CharsetPicker;
import mvsedit.charset.CharsetSelection;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import mvsedit.i18n.Messages;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.ListSelectionModel;
import javax.swing.UIManager;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;

/**
 * Il popup <i>Select...</i> dei charset: a sinistra l'albero di tutti i charset
 * disponibili (raggruppati per famiglia e chiusi all'apertura), in mezzo i
 * bottoni {@code Add}/{@code Del}, a destra la lista dei charset scelti, che
 * sono quelli che compariranno nel menu.
 *
 * <p>Doppio click su una foglia = Add, doppio click sulla lista = Del. Il charset
 * attivo (quello col pallino nel menu) e' in grassetto e non si puo' togliere:
 * toglierlo lascerebbe il menu senza pallino. Le modifiche valgono solo premendo
 * <b>Ok</b>; Annulla (o Esc) lascia tutto com'e'.
 *
 * <p>Tutta la logica (catalogo, famiglie, filtro per contesto, validazione e
 * persistenza della lista) sta in {@code mvsedit.charset}, che e' testabile
 * senza display: qui c'e' solo l'assemblaggio dei widget.
 */
public final class CharsetSelectDialog extends JDialog {
  private final CharsetContext ctx;
  private final CharsetSelection original;
  private final CharsetPicker picker;
  private final DefaultListModel<String> listModel = new DefaultListModel<>();
  private final JList<String> list = new JList<>(listModel);
  private final JButton add = new JButton(Messages.get("charset.select.add"));
  private final JButton del = new JButton(Messages.get("charset.select.del"));
  /** Varianti legacy x-*: solo visualizzazione, non si salva (default off). */
  private final JCheckBox legacy = new JCheckBox(Messages.get("charset.select.legacy"));
  /** Solo EBCDIC biunivoci: solo visualizzazione, non si salva (default off). */
  private final JCheckBox oneToOne = new JCheckBox(Messages.get("charset.select.onetoone"));
  private final JTree tree;
  private CharsetSelection result; // null = Annulla

  private CharsetSelectDialog(Window owner, CharsetContext ctx, CharsetSelection current) {
    super(owner, ctx.title(), ModalityType.APPLICATION_MODAL);
    this.ctx = ctx;
    this.original = current;
    this.picker = new CharsetPicker(current);
    AppIcon.apply(this);

    // i pannelli del popup usano il font di default del look and feel, come i
    // bottoni e i titoli dei due riquadri: il font del terminale (monospazio,
    // scelto in Settings > Font) resta nella griglia dell'editor
    for (String n : picker.names()) listModel.addElement(n);
    this.tree = new JTree(buildTreeModel(false, false));
    tree.setRootVisible(false);
    tree.setShowsRootHandles(true);
    tree.setVisibleRowCount(SelectDialogLayout.ROWS);

    // colonna di sinistra: albero di tutti i charset, famiglie chiuse.
    // La larghezza nasce dal nodo piu' lungo del catalogo (codice e descrizione:
    // senza la descrizione, aprendo una famiglia comparirebbe la barra
    // orizzontale) e poi segue la finestra.
    JScrollPane treeScroll = new JScrollPane(tree);
    treeScroll.setBorder(BorderFactory.createTitledBorder(Messages.get("charset.select.available")));

    // colonna di destra: i charset scelti (solo il codice), attivo in grassetto
    list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    list.setCellRenderer(new ActiveAwareListRenderer());
    list.setVisibleRowCount(SelectDialogLayout.ROWS);
    JScrollPane listScroll = new JScrollPane(list);
    listScroll.setBorder(BorderFactory.createTitledBorder(Messages.get("charset.select.menu")));

    int scrollbar = uiInt("ScrollBar.width", 16);
    int indent = uiInt("Tree.leftChildIndent", 8) + uiInt("Tree.rightChildIndent", 8);
    FontMetrics fm = tree.getFontMetrics(tree.getFont());
    // La larghezza deve bastare a tutte le modalita' dell'albero, non solo a
    // quella iniziale: le varianti -B e le varianti legacy possono aggiungere
    // nomi piu' lunghi di quelli visibili all'apertura.
    List<String> fams = new ArrayList<>(), entries = new ArrayList<>();
    for (CharsetCatalog.Family f : CharsetCatalog.families(ctx, true)) {
      fams.add(familyLabel(f));
      for (CharsetEntry e : f.entries()) entries.add(e.label());
    }
    // il conto sui testi da' il minimo ragionevole, la misura delle celle
    // disegnate (icone e maniglie comprese) evita la barra orizzontale
    int treePx = Math.max(
        SelectDialogLayout.treeWidth(fm, fams, entries, indent, scrollbar),
        widestRow(tree, indent, scrollbar));
    sizeColumn(treeScroll, treePx, SelectDialogLayout.TREE_MIN);
    sizeColumn(listScroll, SelectDialogLayout.listWidth(fm, picker.names(), scrollbar),
        SelectDialogLayout.LIST_MIN);

    // Add porta la freccia a destra del testo, Del quella a sinistra: l'icona
    // e' scalata all'altezza del testo, cosi' il bottone non cresce
    ButtonIcons.iconRight(add, ButtonIcons.RIGHT);
    ButtonIcons.iconLeft(del, ButtonIcons.LEFT);

    JPanel middle = new JPanel();
    middle.setLayout(new BoxLayout(middle, BoxLayout.Y_AXIS));
    middle.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
    add.setAlignmentX(Component.CENTER_ALIGNMENT);
    del.setAlignmentX(Component.CENTER_ALIGNMENT);
    middle.add(Box.createVerticalGlue());
    middle.add(add);
    middle.add(Box.createVerticalStrut(8));
    middle.add(del);
    middle.add(Box.createVerticalGlue());

    // tre colonne elastiche: albero e lista crescono con la finestra (pesi 3:1)
    // e si fermano al loro minimo; i bottoni restano della loro larghezza
    JPanel center = new JPanel(new GridBagLayout());
    GridBagConstraints gc = new GridBagConstraints();
    gc.gridy = 0;
    gc.weighty = 1;
    gc.insets = new Insets(0, 0, 0, SelectDialogLayout.COLUMN_GAP);
    gc.gridx = 0;
    gc.weightx = SelectDialogLayout.TREE_WEIGHT;
    gc.fill = GridBagConstraints.BOTH;
    center.add(treeScroll, gc);
    gc.gridx = 1;
    gc.weightx = 0;
    gc.fill = GridBagConstraints.VERTICAL;
    center.add(middle, gc);
    gc.gridx = 2;
    gc.weightx = SelectDialogLayout.LIST_WEIGHT;
    gc.fill = GridBagConstraints.BOTH;
    gc.insets = new Insets(0, 0, 0, 0);
    center.add(listScroll, gc);

    JButton ok = new JButton(Messages.get("dialog.button.ok"));
    JButton cancel = new JButton(Messages.get("dialog.button.cancel"));
    JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
    buttons.add(ok);
    buttons.add(cancel);

    JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    filters.add(legacy);
    // Nel contesto Charset File non ci sono EBCDIC: la casella non avrebbe
    // effetto e resterebbe fuori posto.
    if (ctx == CharsetContext.HEX) {
      oneToOne.setToolTipText(Messages.get("charset.select.onetoone.tooltip"));
      filters.add(oneToOne);
    }
    JPanel south = new JPanel(new BorderLayout());
    south.add(filters, BorderLayout.WEST);
    south.add(buttons, BorderLayout.EAST);
    south.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

    JPanel content = new JPanel(new BorderLayout(0, 8));
    content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
    content.add(center, BorderLayout.CENTER);
    content.add(south, BorderLayout.SOUTH);
    setContentPane(content);

    legacy.addActionListener(e -> rebuildTree());
    oneToOne.addActionListener(e -> rebuildTree());
    add.addActionListener(e -> addSelected());
    del.addActionListener(e -> removeSelected());
    ok.addActionListener(e -> accept());
    cancel.addActionListener(e -> dispose());
    tree.addMouseListener(new MouseAdapter() {
      @Override public void mouseClicked(MouseEvent e) {
        if (e.getClickCount() != 2) return;
        javax.swing.tree.TreePath p = tree.getPathForLocation(e.getX(), e.getY());
        if (p == null) return;
        tree.setSelectionPath(p);
        addSelected();
      }
    });
    tree.addTreeSelectionListener(e -> updateButtons());
    list.addListSelectionListener(e -> updateButtons());
    list.addMouseListener(new MouseAdapter() {
      @Override public void mouseClicked(MouseEvent e) {
        if (e.getClickCount() != 2 || list.locationToIndex(e.getPoint()) < 0) return;
        removeSelected();
      }
    });
    getRootPane().setDefaultButton(ok);
    getRootPane().registerKeyboardAction(e -> dispose(),
        javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
        javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);

    updateButtons();
    pack();
    // la finestra si puo' rimpicciolire, ma non oltre i minimi delle colonne
    Insets ci = content.getInsets();
    setMinimumSize(new Dimension(
        SelectDialogLayout.minimumWidth(middle.getPreferredSize().width, ci.left + ci.right),
        Math.max(240, getPreferredSize().height / 2)));
    setLocationRelativeTo(owner);
  }

  /**
   * La riga piu' larga dell'albero come la disegna il look and feel: la misura
   * del componente del renderer (icona e maniglia comprese) piu' il rientro del
   * livello, la barra e il respiro delle celle. Guarda tutte le voci del model,
   * anche quelle dentro le famiglie chiuse, perche' la larghezza deve bastare
   * anche dopo averle aperte. Ferma al tetto: oltre si scorre.
   */
  private static int widestRow(JTree tree, int indentPerLevel, int scrollbar) {
    int w = 0;
    javax.swing.tree.TreeModel m = tree.getModel();
    Object root = m.getRoot();
    for (int i = 0; i < m.getChildCount(root); i++) {
      Object fam = m.getChild(root, i);
      w = Math.max(w, rowWidth(tree, fam, 0, indentPerLevel));
      for (int j = 0; j < m.getChildCount(fam); j++)
        w = Math.max(w, rowWidth(tree, m.getChild(fam, j), 1, indentPerLevel));
    }
    int total = w + Math.max(0, scrollbar) + SelectDialogLayout.CELL_PAD;
    return Math.min(SelectDialogLayout.TREE_MAX, total);
  }

  /** Larghezza disegnata di un nodo (0 = famiglia, 1 = charset): la radice non si vede ma conta. */
  private static int rowWidth(JTree tree, Object node, int level, int indentPerLevel) {
    Component c = tree.getCellRenderer().getTreeCellRendererComponent(
        tree, node, false, false, true, 0, false);
    return c.getPreferredSize().width + (level + 1) * Math.max(0, indentPerLevel);
  }

  /**
   * Fissa la larghezza di partenza di una colonna (testo + barra + bordo) e il
   * minimo entro cui il ridimensionamento la stringe. Il bordo titolato mangia
   * una parte della larghezza: si somma qui, cosi' il testo resta intero.
   */
  private static void sizeColumn(JScrollPane pane, int width, int minimum) {
    Insets in = pane.getInsets();
    int total = Math.max(minimum, width + in.left + in.right);
    pane.setPreferredSize(new Dimension(total, pane.getPreferredSize().height));
    pane.setMinimumSize(new Dimension(minimum, 80));
  }

  /** Valore intero del look and feel, col ripiego per i temi che non lo danno. */
  private static int uiInt(String key, int fallback) {
    int v = UIManager.getInt(key);
    return v > 0 ? v : fallback;
  }

  /**
   * Mostra il popup (modale) e torna la nuova selezione.
   *
   * @return la selezione confermata con Ok, o null se Annulla/Esc
   */
  public static CharsetSelection show(Window owner, CharsetContext ctx, CharsetSelection current) {
    CharsetSelectDialog d = new CharsetSelectDialog(owner, ctx, current);
    d.setVisible(true); // modale: si sblocca alla chiusura
    d.dispose();
    return d.result;
  }

  private void accept() {
    result = original.withNames(picker.names());
    dispose();
  }

  private void addSelected() {
    String name = highlightedTreeEntry();
    if (name == null || !picker.add(name)) { updateButtons(); return; }
    listModel.addElement(name);
    list.setSelectedIndex(listModel.size() - 1);
    updateButtons();
  }

  private void removeSelected() {
    int i = list.getSelectedIndex();
    if (i < 0) return;
    String name = listModel.get(i);
    if (!picker.remove(name)) return; // l'attivo (o un nome non valido) resta dov'e'
    listModel.remove(i);
    if (!listModel.isEmpty()) list.setSelectedIndex(Math.min(i, listModel.size() - 1));
    updateButtons();
  }

  private String highlightedTreeEntry() {
    javax.swing.tree.TreePath p = tree.getSelectionPath();
    if (p == null) return null;
    Object o = p.getLastPathComponent();
    if (!(o instanceof DefaultMutableTreeNode)) return null;
    Object u = ((DefaultMutableTreeNode) o).getUserObject();
    return u instanceof CharsetEntry ? ((CharsetEntry) u).name() : null;
  }

  private void updateButtons() {
    String pick = highlightedTreeEntry();
    add.setEnabled(pick != null && !picker.contains(pick));
    int i = list.getSelectedIndex();
    del.setEnabled(i >= 0 && !picker.isActive(listModel.get(i)));
  }

  private DefaultTreeModel buildTreeModel(boolean showLegacy, boolean showOneToOne) {
    DefaultMutableTreeNode root = new DefaultMutableTreeNode("charset");
    for (CharsetCatalog.Family f : CharsetCatalog.treeFamilies(ctx, showLegacy, showOneToOne)) {
      DefaultMutableTreeNode fam = new DefaultMutableTreeNode(familyLabel(f));
      for (CharsetEntry e : f.entries()) fam.add(new DefaultMutableTreeNode(e));
      root.add(fam);
    }
    return new DefaultTreeModel(root);
  }

  /**
   * L'etichetta del nodo di famiglia: le sigle tecniche (ISO, DOS, EBCDIC, ...)
   * restano invariate, "OTHER" e' l'unica da tradurre.
   */
  private static String familyLabel(CharsetCatalog.Family f) {
    return f.family() == CharsetFamily.OTHER
        ? Messages.get("charset.select.other") : f.label();
  }

  /**
   * Ricostruisce l'albero quando cambia una delle due caselle di sola
   * visualizzazione, riaprendo le famiglie che erano aperte (la selezione
   * invece si perde: il nodo potrebbe non esserci piu').
   */
  private void rebuildTree() {
    Set<String> open = new HashSet<>();
    for (int i = 0; i < tree.getRowCount(); i++) {
      javax.swing.tree.TreePath p = tree.getPathForRow(i);
      if (p != null && p.getPathCount() == 2 && tree.isExpanded(p))
        open.add(String.valueOf(p.getLastPathComponent()));
    }
    tree.setModel(buildTreeModel(legacy.isSelected(), oneToOne.isSelected()));
    for (int i = 0; i < tree.getRowCount(); i++) {
      javax.swing.tree.TreePath p = tree.getPathForRow(i);
      if (p != null && p.getPathCount() == 2 && open.contains(String.valueOf(p.getLastPathComponent())))
        tree.expandPath(p);
    }
    updateButtons();
  }

  /**
   * Il charset attivo in grassetto (nel menu ha il pallino). Famiglia e
   * dimensione sono quelle di default della lista; lo stile e' esplicito
   * (normale / grassetto) perche' certi look and feel, Metal per esempio,
   * danno alla lista un font gia' grasso e l'attivo non si distinguerebbe.
   */
  private final class ActiveAwareListRenderer extends DefaultListCellRenderer {
    private Font plain;
    private Font bold;
    @Override public Component getListCellRendererComponent(JList<?> l, Object value, int index,
                                                           boolean selected, boolean focus) {
      super.getListCellRendererComponent(l, value, index, selected, focus);
      String name = value == null ? "" : value.toString();
      setText(name);
      Font base = l == null ? null : l.getFont();
      if (base == null) base = getFont();
      if (plain == null) {
        plain = base.deriveFont(Font.PLAIN);
        bold = base.deriveFont(Font.BOLD);
      }
      boolean active = original.isActive(name);
      setFont(active ? bold : plain);
      setToolTipText(active ? Messages.get("charset.select.active.tooltip") : null);
      return this;
    }
  }
}
