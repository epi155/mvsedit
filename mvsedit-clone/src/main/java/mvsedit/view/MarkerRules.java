package mvsedit.view;

/**
 * Pure rules for conditional Top/Bottom of Data markers (headless-testable).
 * Top shows only before line 1 (topLine==0); Bottom only after the last line
 * when it fits on screen.
 */
public final class MarkerRules {
  private MarkerRules() {}

  /** Message row reclaimed: messages live in the status bar; panel holds only markers + data. */
  public static final int MESSAGE_ROW = 0;

  public static class Result {
    public final boolean showTop;
    public final int drawn; // data lines drawn
    public final boolean showBottom;
    Result(boolean t, int d, boolean b) { showTop = t; drawn = d; showBottom = b; }
  }

  public static boolean showTop(int topLine) { return topLine <= 0; }

  public static Result compute(int topLine, int rows, int size) {
    boolean top = showTop(topLine);
    // message row is always reserved; hidden top marker frees one data row
    int capacity = Math.max(0, rows - (top ? 1 : 0) - MESSAGE_ROW);
    int avail = Math.max(0, size - Math.max(0, topLine));
    int drawn = Math.min(avail, capacity);
    boolean bottom = (Math.max(0, topLine) + drawn >= size) && (drawn + (top ? 1 : 0) + 1 + MESSAGE_ROW <= rows);
    return new Result(top, drawn, bottom);
  }

  /** Data lines addressable without scrolling (message row never holds data). */
  public static int pageCapacity(int rows, int topLine) {
    return Math.max(1, rows - (showTop(topLine) ? 1 : 0) - MESSAGE_ROW);
  }

  /** First data row baseline factor: 2 with top marker, 1 without. */
  public static int cursorBaseOffset(boolean showTop) { return showTop ? 2 : 1; }

  public static int cursorRowToY(int rel, int ch, boolean showTop) {
    return (rel + cursorBaseOffset(showTop)) * ch;
  }
}
