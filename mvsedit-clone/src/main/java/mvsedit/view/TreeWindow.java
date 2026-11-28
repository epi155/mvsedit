package mvsedit.view;

import mvsedit.cobol.CobolTree;
import mvsedit.cobol.TreeText;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.MutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.util.function.IntConsumer;

/**
 * Output window of the TREE / JTREE commands: the PERFORM call tree of a
 * COBOL program.
 *
 * <p>TREE shows the tree as text (like the {@code tree} command) in a
 * read-only text area: fixed font, black on white, vertical scrollbar when
 * the tree is taller than the window, text selectable and copyable.
 * JTREE shows the same tree as a {@link JTree}: it starts <b>completely
 * closed</b> (only the root is visible) and the mouse keeps the standard
 * Swing behaviour — the left click selects a node, the handle opens one level
 * at a time — plus a small context menu (right click) with <i>Expand</i>,
 * <i>Collapse</i> (open or close the whole subtree of the clicked node) and
 * <i>GOTO</i> (locate the line of the clicked label in the editor).
 */
public final class TreeWindow {
  private TreeWindow() {}

  /**
   * Character cells added by one nesting level of the Swing tree (handle plus
   * gap). Roughly 20 px at the tree font, i.e. about three cells.
   */
  static final int TREE_INDENT_CELLS = 3;
  /** Window width limits and space for borders, scrollbar and margins. */
  static final int MIN_WIDTH = 320;
  static final int MAX_WIDTH = 900;
  static final int WIDTH_PADDING = 48;
  /** Fixed window height (the tree scrolls). */
  static final int HEIGHT = 600;

  /** Open the window (always on the EDT) with the default font. */
  public static void show(CobolTree.Node root, String title, boolean interactive,
      IntConsumer gotoLine) {
    show(root, title, interactive, gotoLine, null);
  }

  /**
   * Open the window (always on the EDT).
   *
   * @param font the editor font: the tree uses its family at the menu size
   *             ({@link FontSpec#treeSize()}), so it follows Settings > Font;
   *             null means the default
   */
  public static void show(CobolTree.Node root, String title, boolean interactive,
      IntConsumer gotoLine, FontSpec font) {
    FontSpec spec = font == null ? new FontSpec(Fonts.pickMono(), FontSpec.DEFAULT_SIZE) : font;
    SwingUtilities.invokeLater(() -> build(root, title, interactive, gotoLine, spec));
  }

  private static void build(CobolTree.Node root, String title, boolean interactive,
      IntConsumer gotoLine, FontSpec spec) {
    JFrame frame = new JFrame(title == null || title.trim().isEmpty() ? "TREE" : title.trim());
    frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    Font font = Fonts.tree(spec);
    Component content;
    if (interactive) {
      JTree tree = buildTree(root, gotoLine, spec);
      JScrollPane sp = new JScrollPane(tree);
      sp.getViewport().setBackground(Color.WHITE);
      content = tree;
      frame.setContentPane(sp);
    } else {
      JTextArea area = new JTextArea(TreeText.render(root));
      area.setEditable(false); // read only, but selectable and copyable
      area.setLineWrap(false);
      area.setFont(font);
      area.setForeground(Color.BLACK);
      area.setBackground(Color.WHITE);
      area.setCaretColor(Color.BLACK);
      area.setSelectionColor(new Color(0, 120, 215));
      area.setSelectedTextColor(Color.WHITE);
      JScrollPane sp = new JScrollPane(area);
      sp.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
      content = area;
      frame.setContentPane(sp);
    }
    // The window is only as wide as the deepest line (a COBOL label plus the
    // nesting), never the old fixed 900 px; it still grows to that cap only.
    frame.setSize(new Dimension(widthOf(content, columns(root, interactive)), HEIGHT));
    frame.setLocationByPlatform(true);
    frame.setVisible(true);
  }

  /** Pixel width for the given content: {@link #windowWidth} with its font. */
  private static int widthOf(Component content, int columns) {
    FontMetrics fm = content.getFontMetrics(content.getFont());
    return windowWidth(columns, fm.charWidth('M'));
  }

  /**
   * How many character cells the window must show: the longest rendered line
   * of {@link TreeText} for TREE, or the deepest node ({@code depth *
   * TREE_INDENT_CELLS} plus its text) for JTREE. Pure, headless-testable.
   */
  public static int columns(CobolTree.Node root, boolean interactive) {
    if (root == null) return 0;
    if (!interactive) {
      int max = 0;
      for (String line : TreeText.render(root).split("\n"))
        max = Math.max(max, cells(line));
      return max;
    }
    return treeColumns(root, 0);
  }

  private static int treeColumns(CobolTree.Node node, int depth) {
    int max = depth * TREE_INDENT_CELLS + cells(node.display());
    for (CobolTree.Node child : node.children) max = Math.max(max, treeColumns(child, depth + 1));
    return max;
  }

  /** Code points (one character = one cell, as in the editor grid). */
  private static int cells(String s) {
    return s == null ? 0 : s.codePointCount(0, s.length());
  }

  /** Window width in pixels, clamped to [{@link #MIN_WIDTH}, {@link #MAX_WIDTH}]. */
  public static int windowWidth(int columns, int charWidth) {
    long w = (long) Math.max(1, columns) * Math.max(1, charWidth) + WIDTH_PADDING;
    return (int) Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, w));
  }

  /**
   * What a node of the Swing tree carries: the text TREE prints and the line of
   * the label in the source. The line is used by {@code GOTO} and is never
   * displayed.
   */
  static final class Item {
    final String text;
    final int line; // 0-based, -1 when the label is not in this file

    Item(String text, int line) { this.text = text; this.line = line; }

    @Override public String toString() { return text; } // the line is not shown
  }

  /** Swing tree out of the call tree (same text as the TREE output). */
  static DefaultMutableTreeNode toNode(CobolTree.Node node) {
    DefaultMutableTreeNode out = new DefaultMutableTreeNode(new Item(node.display(), node.line));
    for (CobolTree.Node child : node.children) out.add(toNode(child));
    return out;
  }

  /** 0-based source line carried by the node of the path, -1 when it has none. */
  static int lineOf(TreePath path) {
    if (path == null) return -1;
    Object last = path.getLastPathComponent();
    if (!(last instanceof DefaultMutableTreeNode)) return -1;
    Object user = ((DefaultMutableTreeNode) last).getUserObject();
    return user instanceof Item ? ((Item) user).line : -1;
  }

  /**
   * The interactive tree: it starts <b>closed</b> (only the root is visible),
   * the user opens the branches of interest with the handles. The mouse keeps
   * the standard Swing behaviour, plus the small context menu.
   *
   * @param gotoLine locates a line of the buffer (JTREE's {@code GOTO}), or
   *                 null when the window must not offer it
   */
  static JTree buildTree(CobolTree.Node root, IntConsumer gotoLine) {
    return buildTree(root, gotoLine, null);
  }

  /**
   * The interactive tree with the editor font (family of the grid, menu size).
   *
   * @param spec editor font, or null for the default
   */
  static JTree buildTree(CobolTree.Node root, IntConsumer gotoLine, FontSpec spec) {
    JTree tree = new JTree(new DefaultTreeModel(toNode(root)));
    tree.setRootVisible(true);
    tree.setShowsRootHandles(true); // every PERFORM can be closed and opened
    tree.setFont(spec == null ? Fonts.tree() : Fonts.tree(spec));
    tree.setForeground(Color.BLACK);
    tree.setBackground(Color.WHITE);
    tree.collapsePath(tree.getPathForRow(0)); // the tree starts closed
    installTreeMenu(tree, gotoLine);
    return tree;
  }

  /** The tree without GOTO (tests, previews). */
  static JTree buildTree(CobolTree.Node root) {
    return buildTree(root, null, null);
  }

  /**
   * The context menu of the tree: <i>Expand</i> and <i>Collapse</i> open or
   * close the whole subtree of the node the menu was opened on.
   *
   * <p>The menu is installed with {@code setComponentPopupMenu}: the popup (and
   * the right click itself) is handled by the look and feel, which shows the
   * menu and consumes the mouse event, so no mouse listener of the tree sees
   * it. The node is therefore resolved in {@link TreeMenu#show}, the single
   * point through which both the mouse and the keyboard popup pass.
   */
  static void installTreeMenu(JTree tree, IntConsumer gotoLine) {
    tree.setComponentPopupMenu(buildTreeMenu(tree, gotoLine));
  }

  /** The entries of the context menu; the target is resolved on show. */
  static TreeMenu buildTreeMenu(JTree tree, IntConsumer gotoLine) {
    TreeMenu menu = new TreeMenu(tree, gotoLine);
    menu.add(menuItem("Expand", menu, true));
    menu.add(menuItem("Collapse", menu, false));
    menu.add(menu.gotoItem());
    return menu;
  }

  private static JMenuItem menuItem(String text, TreeMenu menu, boolean expand) {
    JMenuItem mi = new JMenuItem(text);
    mi.addActionListener(e -> setSubtree(menu.tree(), menu.target(), expand));
    return mi;
  }

  /**
   * The node the context menu must act on: the row under the cursor, else the
   * selection (menu opened from the keyboard), else the root of the tree.
   *
   * @param x horizontal position in the coordinates of the tree
   * @param y vertical position in the coordinates of the tree
   * @return the path, or null only for an empty tree
   */
  static TreePath targetPath(JTree tree, int x, int y) {
    TreePath path = tree.getPathForLocation(x, y);
    if (path == null) path = tree.getSelectionPath();
    if (path == null && tree.getRowCount() > 0) path = tree.getPathForRow(0);
    return path;
  }

  /**
   * The popup of the tree. It remembers the node it was opened on: the click
   * is consumed by the look and feel before reaching the tree, so a mouse
   * listener could never record it (see {@link #installTreeMenu}).
   *
   * <p>{@code GOTO} runs the LOCATE command on the line of the label; it is
   * enabled only for the nodes that are definition lines of this file
   * (paragraphs, sections, loops back to an ancestor and the root).
   */
  static final class TreeMenu extends JPopupMenu {
    private final JTree tree;
    private final IntConsumer gotoLine;
    private final JMenuItem gotoItem;
    private TreePath target;

    TreeMenu(JTree tree, IntConsumer gotoLine) {
      this.tree = tree;
      this.gotoLine = gotoLine;
      this.gotoItem = new JMenuItem("GOTO");
      gotoItem.addActionListener(e -> go());
    }

    @Override public void show(Component invoker, int x, int y) {
      resolve(x, y);
      if (target != null && invoker == tree) tree.setSelectionPath(target);
      super.show(invoker, x, y);
    }

    /** Locates the line of the node the menu was opened on. */
    void go() {
      int line = lineOf(target);
      if (gotoLine != null && line >= 0) gotoLine.accept(line);
    }

    /** Resolves the node at these tree coordinates and enables GOTO for it. */
    void resolve(int x, int y) {
      target = targetPath(tree, x, y);
      gotoItem.setEnabled(gotoLine != null && lineOf(target) >= 0);
    }

    /** The node the menu was opened on (null only for an empty tree). */
    TreePath target() { return target; }

    /** The GOTO entry, enabled only when the node is a line of this file. */
    JMenuItem gotoItem() { return gotoItem; }

    JTree tree() { return tree; }
  }

  /**
   * Opens (or closes) the whole subtree of a node. When closing, the children
   * are collapsed first, so that opening it again shows the same shape.
   */
  static void setSubtree(JTree tree, TreePath path, boolean expanded) {
    if (path == null) return;
    MutableTreeNode node = (MutableTreeNode) path.getLastPathComponent();
    if (!expanded) {
      for (int i = 0; i < node.getChildCount(); i++) {
        setSubtree(tree, path.pathByAddingChild(node.getChildAt(i)), false);
      }
      tree.collapsePath(path);
      return;
    }
    tree.expandPath(path);
    for (int i = 0; i < node.getChildCount(); i++) {
      setSubtree(tree, path.pathByAddingChild(node.getChildAt(i)), true);
    }
  }
}
