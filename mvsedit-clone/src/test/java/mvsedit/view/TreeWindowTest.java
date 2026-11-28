package mvsedit.view;

import mvsedit.cobol.CobolTree;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.tree.TreePath;
import java.awt.*;

import static org.junit.jupiter.api.Assertions.*;

/** The JTREE window: the tree starts closed, the menu opens/closes a subtree. */
public class TreeWindowTest {

  /** A -> B -> C, with B -> D. */
  private static CobolTree.Node tree() {
    CobolTree.Node a = new CobolTree.Node("A", false, false);
    CobolTree.Node b = new CobolTree.Node("B", false, false);
    CobolTree.Node c = new CobolTree.Node("C", false, false);
    CobolTree.Node d = new CobolTree.Node("D", false, false);
    a.children.add(b);
    b.children.add(c);
    b.children.add(d);
    return a;
  }

  /** A -> B -> C, with B -> D, every label on a known line. */
  private static CobolTree.Node treeWithLines() {
    CobolTree.Node a = new CobolTree.Node("A", false, false, false, null, 10);
    CobolTree.Node b = new CobolTree.Node("B", false, false, false, null, 20);
    CobolTree.Node c = new CobolTree.Node("C", false, false, false, null, 30);
    CobolTree.Node d = new CobolTree.Node("D", false, false, false, null, 40);
    a.children.add(b);
    b.children.add(c);
    b.children.add(d);
    return a;
  }

  /** A (line 10) with a CALL of an external program: that node has no line. */
  private static CobolTree.Node callTree() {
    CobolTree.Node a = new CobolTree.Node("A", false, false, false, null, 10);
    a.children.add(new CobolTree.Node("BTIO0032", false, false, false, CobolTree.CallKind.CALL));
    return a;
  }

  /** The tree of {@link #tree()} with a size, so the row bounds are meaningful. */
  private static JTree laidOut() {
    JTree t = TreeWindow.buildTree(tree());
    t.setSize(600, 400);
    t.doLayout();
    return t;
  }

  private static JTree laidOut(CobolTree.Node root, java.util.function.IntConsumer gotoLine) {
    JTree t = TreeWindow.buildTree(root, gotoLine);
    t.setSize(600, 400);
    t.doLayout();
    return t;
  }

  private static TreeWindow.TreeMenu menuOf(JTree t) {
    return (TreeWindow.TreeMenu) t.getComponentPopupMenu();
  }

  /** The centre of the row, where the user clicks. */
  private static void resolveOnRow(TreeWindow.TreeMenu menu, JTree t, int row) {
    Rectangle r = t.getRowBounds(row);
    menu.resolve(r.x + 5, r.y + r.height / 2);
  }

  @Test public void theTreeStartsClosed() {
    JTree t = TreeWindow.buildTree(tree());
    assertEquals(1, t.getRowCount(), "only the root is visible");
  }

  @Test public void theHandlesAreThereToOpenTheBranches() {
    JTree t = TreeWindow.buildTree(tree());
    assertTrue(t.getShowsRootHandles(), "the handles open the branches");
    assertTrue(t.isRootVisible(), "the root is visible");
  }

  @Test public void theContextMenuHasExpandCollapseAndGoto() {
    JTree t = TreeWindow.buildTree(tree());
    javax.swing.JPopupMenu menu = (javax.swing.JPopupMenu) t.getComponentPopupMenu();
    assertNotNull(menu, "the tree has a context menu");
    java.awt.Component[] items = menu.getComponents();
    assertEquals(3, items.length);
    assertEquals("Expand", ((javax.swing.JMenuItem) items[0]).getText());
    assertEquals("Collapse", ((javax.swing.JMenuItem) items[1]).getText());
    assertEquals("GOTO", ((javax.swing.JMenuItem) items[2]).getText());
  }

  @Test public void expandAndCollapseWorkOnTheWholeSubtree() {
    JTree t = TreeWindow.buildTree(tree());
    TreePath root = t.getPathForRow(0);
    TreeWindow.setSubtree(t, root, true);
    assertEquals(4, t.getRowCount(), "A, B, C and D are visible");
    TreeWindow.setSubtree(t, root, false);
    assertEquals(1, t.getRowCount(), "everything is closed again");
    TreeWindow.setSubtree(t, root, true);
    assertEquals(4, t.getRowCount(), "the subtree opens as it was");
  }

  @Test public void expandActsOnTheRowUnderTheCursor() {
    JTree t = laidOut();
    TreeWindow.TreeMenu menu = menuOf(t);
    resolveOnRow(menu, t, 0); // the root, the only visible row
    assertEquals(t.getPathForRow(0), menu.target(), "the node under the cursor");
    ((JMenuItem) menu.getComponent(0)).doClick();
    assertEquals(4, t.getRowCount(), "A, B, C and D are visible");
  }

  @Test public void collapseActsOnTheClickedNodeNotOnTheRoot() {
    JTree t = laidOut();
    TreeWindow.setSubtree(t, t.getPathForRow(0), true);
    TreePath b = t.getPathForRow(1);
    TreeWindow.TreeMenu menu = menuOf(t);
    resolveOnRow(menu, t, 1);
    assertEquals(b, menu.target(), "the row of B");
    ((JMenuItem) menu.getComponent(1)).doClick();
    assertEquals(2, t.getRowCount(), "A and B stay visible, C and D are closed");
  }

  @Test public void theMenuFallsBackToTheSelection() {
    // the menu can be opened from the keyboard (Shift+F10) or in the empty
    // area under the rows: it must act on the selected node, not on nothing
    JTree t = laidOut();
    TreeWindow.setSubtree(t, t.getPathForRow(0), true);
    TreePath b = t.getPathForRow(1);
    t.setSelectionPath(b);
    TreeWindow.TreeMenu menu = menuOf(t);
    menu.resolve(999, 999); // no row there
    assertEquals(b, menu.target());
    ((JMenuItem) menu.getComponent(1)).doClick();
    assertEquals(2, t.getRowCount(), "B is collapsed, as if it was clicked");
  }

  @Test public void theMenuFallsBackToTheRootWhenNothingIsSelected() {
    JTree t = laidOut();
    t.clearSelection();
    TreeWindow.TreeMenu menu = menuOf(t);
    menu.resolve(999, 999);
    assertEquals(t.getPathForRow(0), menu.target());
    ((JMenuItem) menu.getComponent(0)).doClick();
    assertEquals(4, t.getRowCount(), "the whole tree opens");
  }

  @Test public void gotoReportsTheLineOfTheClickedLabel() {
    final int[] got = { -1 };
    JTree t = laidOut(treeWithLines(), line -> got[0] = line);
    TreeWindow.TreeMenu menu = menuOf(t);
    resolveOnRow(menu, t, 0); // the root of treeWithLines (line 10)
    assertTrue(menu.gotoItem().isEnabled(), "the root is a line of this file");
    menu.gotoItem().doClick();
    assertEquals(10, got[0], "0-based line of the clicked label");
  }

  @Test public void gotoOnADeeperNodeUsesItsOwnLine() {
    final int[] got = { -1 };
    JTree t = laidOut(treeWithLines(), line -> got[0] = line);
    TreeWindow.setSubtree(t, t.getPathForRow(0), true);
    TreeWindow.TreeMenu menu = menuOf(t);
    resolveOnRow(menu, t, 2); // A, B, C: the third row is C (line 30)
    menu.gotoItem().doClick();
    assertEquals(30, got[0]);
  }

  @Test public void gotoIsDisabledForAnExternalCall() {
    final int[] got = { -1 };
    JTree t = laidOut(callTree(), line -> got[0] = line);
    TreeWindow.setSubtree(t, t.getPathForRow(0), true);
    TreeWindow.TreeMenu menu = menuOf(t);
    resolveOnRow(menu, t, 1); // >> BTIO0032 (call)
    assertFalse(menu.gotoItem().isEnabled(), "an external program has no line here");
    menu.gotoItem().doClick();
    assertEquals(-1, got[0], "a disabled GOTO locates nothing");
  }

  @Test public void theLineOfTheLabelIsNeverShown() {
    JTree t = TreeWindow.buildTree(treeWithLines());
    assertEquals("A", String.valueOf(t.getModel().getRoot()), "only the label is displayed");
  }

  @Test public void treeColumnsFollowTheDeepestRenderedLine() {
    assertEquals(9, TreeWindow.columns(tree(), false), "the widest TREE line");
    assertEquals(7, TreeWindow.columns(tree(), true), "depth * indent + label");
    assertEquals(21, TreeWindow.columns(callTree(), true), "the call text is the widest node");
    assertEquals(0, TreeWindow.columns(null, true));
  }

  @Test public void windowWidthIsClampedToTheContent() {
    assertEquals(TreeWindow.MIN_WIDTH, TreeWindow.windowWidth(0, 7));
    assertEquals(398, TreeWindow.windowWidth(50, 7));
    assertEquals(TreeWindow.MAX_WIDTH, TreeWindow.windowWidth(500, 7));
    assertEquals(TreeWindow.MIN_WIDTH, TreeWindow.windowWidth(-3, -1));
  }

  @Test public void theTreeUsesTheTerminalFamilyAtTheMenuSize() {
    FontSpec spec = new FontSpec("Monospaced", 26);
    JTree t = TreeWindow.buildTree(tree(), null, spec);
    assertEquals("Monospaced", t.getFont().getFamily());
    assertEquals(23, t.getFont().getSize(), "menu size, below the terminal grid");
    assertEquals(10, TreeWindow.buildTree(tree(), null, new FontSpec("Monospaced", 12))
        .getFont().getSize(), "never below 10 px");
  }
}
