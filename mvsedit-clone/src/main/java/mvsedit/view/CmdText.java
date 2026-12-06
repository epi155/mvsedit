package mvsedit.view;

/**
 * Logical text of the {@code Command ===>} field: up to {@link #MAX}
 * characters while the row always shows only a fixed-width window of them.
 *
 * <p>The on-screen row stays a true 3270 row (labels in place, total length
 * {@code cols}); this class holds the part that does not fit and the first
 * logical index ({@link #offset()}) shown by the window. A document cell maps
 * to a logical index as {@code offset + cell}, so the caret keeps working on
 * screen columns and {@code ScreenCursor} needs no change.
 *
 * <p>It also keeps the <b>logical selection</b> ({@link #selAnchor()} /
 * {@link #selCaret()}, {@code -1} = none). The Swing document only shows the
 * visible projection of it, so the hidden text stays selectable and
 * copy/cut/replace work on the whole command.
 *
 * <p>Pure and headless-testable: no Swing, no component.
 */
public final class CmdText {
  /** Maximum number of characters the command accepts (clone extension). */
  public static final int MAX = 512;

  private final StringBuilder buf = new StringBuilder();
  private int offset;
  private int anchor = -1; // logical selection, -1 = none
  private int caret = -1;

  public String text() { return buf.toString(); }
  public int length() { return buf.length(); }
  public int offset() { return offset; }
  public void setOffset(int o) { offset = Math.max(0, o); }
  public boolean isEmpty() { return buf.length() == 0; }

  /**
   * Logical index of the last non-blank character (the same rule as
   * Ctrl+End in the data area: trailing blanks do not count). An empty
   * command gives 0; a command of blanks gives its last character.
   */
  public int lastChar() {
    if (buf.length() == 0) return 0;
    for (int i = buf.length() - 1; i >= 0; i--)
      if (!Character.isWhitespace(buf.charAt(i))) return i;
    return buf.length() - 1;
  }

  // ---- logical selection ----

  public boolean hasSelection() { return anchor >= 0 && anchor != caret; }
  public int selAnchor() { return anchor; }
  public int selCaret() { return caret; }

  /** Inclusive start of the selection (the lower logical index). */
  public int selStart() { return hasSelection() ? Math.min(anchor, caret) : caret; }
  /** Exclusive end of the selection (the higher logical index). */
  public int selEnd() { return hasSelection() ? Math.max(anchor, caret) : caret; }

  /** Selected text, or {@code ""} when there is no selection. */
  public String selected() {
    return hasSelection() ? buf.substring(selStart(), selEnd()) : "";
  }

  /** Set the logical selection; equal ends clear it. Indices are clamped. */
  public void setSelection(int anchor, int caret) {
    int len = buf.length();
    int a = Math.max(0, Math.min(anchor, len));
    int c = Math.max(0, Math.min(caret, len));
    if (a == c) { clearSelection(); return; }
    this.anchor = a;
    this.caret = c;
  }

  /** Select the whole logical text (no selection when it is empty). */
  public void selectAll() {
    if (buf.length() == 0) { clearSelection(); return; }
    anchor = 0;
    caret = buf.length();
  }

  public void clearSelection() { anchor = -1; caret = -1; }

  /**
   * Visible slice of the selection for the current window, clipped to
   * {@code [0, width)}. {@code null} when nothing of it is on screen.
   */
  public int[] visibleSelection(int width) {
    if (!hasSelection() || width <= 0) return null;
    int lo = Math.max(0, selStart() - offset);
    int hi = Math.min(width, selEnd() - offset);
    return hi > lo ? new int[] { lo, hi } : null;
  }

  /** Delete the selected range.
   *  @return the new caret, or {@code -1} without a selection */
  public int deleteSelection() {
    return hasSelection() ? replaceRange(selStart(), selEnd(), "") : -1;
  }

  /**
   * Replace the selected range with {@code ins} atomically. On success the
   * selection is cleared and the new caret is returned; the text and the
   * selection are left untouched when the result would pass {@link #MAX}
   * ({@code -1}).
   */
  public int replaceSelection(String ins) {
    return hasSelection() ? replaceRange(selStart(), selEnd(), ins) : -1;
  }

  private int replaceRange(int from, int to, String ins) {
    String s = sanitize(ins == null ? "" : ins);
    int f = Math.max(0, Math.min(from, buf.length()));
    int t = Math.max(f, Math.min(to, buf.length()));
    if (buf.length() - (t - f) + s.length() > MAX) return -1;
    buf.replace(f, t, s);
    clearSelection();
    return f + s.length();
  }

  // ---- window helpers ----

  /** Replace the whole content (newlines/tabs become spaces, like typing). */
  public void setText(String s) {
    buf.setLength(0);
    if (s != null) buf.append(sanitize(s));
    if (buf.length() > MAX) buf.setLength(MAX);
    offset = 0;
    clearSelection();
  }

  public void clear() {
    buf.setLength(0);
    offset = 0;
    clearSelection();
  }

  /**
   * Visible slice of the window, exactly {@code width} characters (space
   * padded). The offset is clamped first, so the window is always valid.
   */
  public String window(int width) {
    if (width <= 0) return "";
    clampOffset(width);
    int end = Math.min(buf.length(), offset + width);
    String s = offset >= buf.length() ? "" : buf.substring(offset, end);
    return ChromePad.padToWidth(s, width);
  }

  /**
   * Insert {@code ins} at logical index {@code at}; in overwrite mode the
   * characters under the caret are replaced. Positions past the end are
   * space-padded, so typing at a clicked cell keeps its place.
   *
   * @return {@code false} when the result would exceed {@link #MAX}; the text
   *         is left untouched.
   */
  public boolean insert(int at, String ins, boolean overwrite) {
    if (ins == null || ins.isEmpty()) return true;
    String s = sanitize(ins);
    StringBuilder next = new StringBuilder(buf);
    padTo(next, Math.max(0, at));
    if (overwrite) {
      int cut = Math.min(s.length(), next.length() - at);
      next.replace(at, at + cut, s);
    } else {
      next.insert(at, s);
    }
    if (next.length() > MAX) return false;
    buf.setLength(0);
    buf.append(next);
    clearSelection();
    return true;
  }

  /** Remove {@code len} characters starting at logical index {@code at}. */
  public void remove(int at, int len) {
    if (len <= 0 || at < 0 || at >= buf.length()) return; // padding is not text
    buf.delete(at, Math.min(buf.length(), at + len));
    clearSelection();
  }

  /** ERASE EOF: drop everything from {@code at} on. */
  public void eraseToEnd(int at) {
    int pos = Math.max(0, Math.min(at, buf.length()));
    if (pos < buf.length()) {
      buf.setLength(pos);
      clearSelection();
    }
  }

  /**
   * Offset that keeps logical index {@code caret} inside a {@code width}-cell
   * window, moving the window as little as possible from the current offset.
   */
  public int offsetForCaret(int caret, int width) {
    if (width <= 0) return 0;
    int c = Math.max(0, caret);
    int o = offset;
    if (c - o >= width) o = c - width + 1;
    if (c < o) o = c;
    return Math.max(0, Math.min(o, maxOffset(buf.length(), width)));
  }

  /** Clamp the current offset so the window stays valid for {@code width}. */
  public void clampOffset(int width) {
    offset = Math.max(0, Math.min(offset, maxOffset(buf.length(), width)));
  }

  /** Largest offset whose window still holds the caret at the end of the text. */
  public static int maxOffset(int len, int width) {
    return Math.max(0, len - width + 1);
  }

  private static void padTo(StringBuilder b, int len) {
    while (b.length() < len) b.append(' ');
  }

  private static String sanitize(String text) {
    return text.replaceAll("[\\r\\n\\t]", " ");
  }
}
