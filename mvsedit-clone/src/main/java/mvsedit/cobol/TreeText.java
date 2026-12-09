package mvsedit.cobol;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Renders a {@link CobolTree.Node} the way the {@code tree} command does:
 * the root alone, then every child under a branch made of the box drawing
 * characters (├──, └──, │).
 *
 * <p>Pure, so the layout can be checked headless. The traversal is iterative:
 * a very deep tree cannot overflow the stack. Beyond
 * {@link CobolTree#MAX_DEPTH} levels the rendering stops with a truncation
 * note, so a pathological chain cannot build a multi-megabyte text either.
 */
public final class TreeText {
  /**
   * Tetto di caratteri del testo renderizzato: con 20.000 nodi e una catena
   * profonda il prefisso di ogni riga cresce, e un albero patologico non deve
   * costruire una stringa enorme (la finestra la terrebbe tutta in memoria).
   */
  public static final int MAX_CHARS = 4 * 1024 * 1024;

  /** Nota finale quando il testo supera {@link #MAX_CHARS}. */
  static final String TRUNCATED = "... (output truncated)\n";

  private TreeText() {}

  /** One level of the explicit stack: node, its prefix and the next child. */
  private static final class Frame {
    final CobolTree.Node node;
    final String prefix;
    final int depth;
    int next;
    Frame(CobolTree.Node node, String prefix, int depth) {
      this.node = node;
      this.prefix = prefix;
      this.depth = depth;
    }
  }

  /** The whole tree as text, one node per line, ending with a newline. */
  public static String render(CobolTree.Node root) {
    return render(root, MAX_CHARS);
  }

  /** Come {@link #render(CobolTree.Node)} con un tetto esplicito (test). */
  static String render(CobolTree.Node root, int maxChars) {
    StringBuilder sb = new StringBuilder();
    if (root == null) return "";
    int limit = Math.max(1, maxChars);
    sb.append(root.display()).append('\n');
    Deque<Frame> stack = new ArrayDeque<>();
    stack.push(new Frame(root, "", 0));
    while (!stack.isEmpty()) {
      Frame f = stack.peek();
      int n = f.node.children.size();
      if (f.next >= n) {
        stack.pop();
        continue;
      }
      int i = f.next++;
      CobolTree.Node child = f.node.children.get(i);
      boolean last = i == n - 1;
      String line = f.prefix + (last ? "└── " : "├── ") + child.display() + '\n';
      if (sb.length() + line.length() > limit) {
        sb.append(TRUNCATED);
        break;
      }
      sb.append(line);
      if (child.children.isEmpty()) continue;
      String childPrefix = f.prefix + (last ? "    " : "│   ");
      if (f.depth + 1 >= CobolTree.MAX_DEPTH) {
        String note = childPrefix + "... (tree truncated)\n";
        if (sb.length() + note.length() <= limit) sb.append(note);
        else sb.append(TRUNCATED);
      } else {
        stack.push(new Frame(child, childPrefix, f.depth + 1));
      }
    }
    return sb.toString();
  }
}
