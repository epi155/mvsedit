package mvsedit.prefix;

/**
 * ISPF {@code TS} (Text Split): moves part or all of a line of text to the
 * following line. The line is cut at the cursor and the two halves become two
 * lines, with the requested number of blank lines between them.
 *
 * <p>Pure data helper: no Swing, headless-testable.
 */
public final class TextSplit {
  private TextSplit() {}

  /** The two halves produced by a text split. */
  public static final class Split {
    /** Text before the split point: it stays on the marked line. */
    public final String head;
    /** Text from the split point on: it moves to the following line. */
    public final String tail;

    Split(String head, String tail) {
      this.head = head;
      this.tail = tail;
    }
  }

  /**
   * Cuts {@code text} at {@code col}. The column is clamped to the text length,
   * so a column at or before 0 moves the whole line down and a column at or
   * past the end leaves the line as it is (the tail is empty).
   */
  public static Split split(String text, int col) {
    String t = text == null ? "" : text;
    int c = Math.max(0, Math.min(col, t.length()));
    return new Split(t.substring(0, c), t.substring(c));
  }
}
