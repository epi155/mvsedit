package mvsedit.view;

import mvsedit.cobol.CobolTree;
import mvsedit.cobol.TreeText;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.util.function.IntConsumer;
import javax.swing.JFrame;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTree;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.MutableTreeNode;
import javax.swing.tree.TreePath;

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

  /** Open the window (always on the EDT). */
  public static void show(CobolTree.Node root, String title, boolean interactive,
      IntConsumer gotoLine) {
    SwingUtilities.invokeLater(() -> build(root, title, interactive, gotoLine));
  }

  private static void build(CobolTree.Node root, String title, boolean interactive,
      IntConsumer gotoLine) {
    JFrame frame = new JFrame(title == null || title.trim().isEmpty() ? "TREE" : title.trim());
    frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    if (interactive) {
      JScrollPane sp = new JScrollPane(buildTree(root, gotoLine));
      sp.getViewport().setBackground(Color.WHITE);
      frame.setContentPane(sp);
    } else {
      JTextArea area = new JTextArea(TreeText.render(root));
      area.setEditable(false); // read only, but selectable and copyable
      area.setLineWrap(false);
      area.setFont(Fonts.grid()); // the terminal font
      area.setForeground(Color.BLACK);
      area.setBackground(Color.WHITE);
      area.setCaretColor(Color.BLACK);
      area.setSelectionColor(new Color(0, 120, 215));
      area.setSelectedTextColor(Color.WHITE);
      JScrollPane sp = new JScrollPane(area);
      sp.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
      frame.setContentPane(sp);
    }
    frame.setSize(new Dimension(900, 600));
    frame.setLocationByPlatform(true);
    frame.setVisible(true);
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
    JTree tree = new JTree(new DefaultTreeModel(toNode(root)));
    tree.setRootVisible(true);
    tree.setShowsRootHandles(true); // every PERFORM can be closed and opened
    tree.setFont(Fonts.grid());
    tree.setForeground(Color.BLACK);
    tree.setBackground(Color.WHITE);
    tree.collapsePath(tree.getPathForRow(0)); // the tree starts closed
    installTreeMenu(tree, gotoLine);
    return tree;
  }

  /** The tree without GOTO (tests, previews). */
  static JTree buildTree(CobolTree.Node root) {
    return buildTree(root, null);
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
