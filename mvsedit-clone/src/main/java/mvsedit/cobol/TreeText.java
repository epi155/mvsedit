package mvsedit.cobol;

/**
 * Renders a {@link CobolTree.Node} the way the {@code tree} command does:
 * the root alone, then every child under a branch made of the box drawing
 * characters (├──, └──, │).
 *
 * <p>Pure, so the layout can be checked headless.
 */
public final class TreeText {
  private TreeText() {}

  /** The whole tree as text, one node per line, ending with a newline. */
  public static String render(CobolTree.Node root) {
    StringBuilder sb = new StringBuilder();
    if (root == null) return "";
    sb.append(root.display()).append('\n');
    children(sb, root, "");
    return sb.toString();
  }

  private static void children(StringBuilder sb, CobolTree.Node node, String prefix) {
    int n = node.children.size();
    for (int i = 0; i < n; i++) {
      CobolTree.Node child = node.children.get(i);
      boolean last = i == n - 1;
      sb.append(prefix).append(last ? "└── " : "├── ").append(child.display()).append('\n');
      children(sb, child, prefix + (last ? "    " : "│   "));
    }
  }
}
