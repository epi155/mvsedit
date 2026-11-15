package mvsedit.model;

/**
 * Mask defined on the virtual {@code =MASK>} row (the MASK line command).
 *
 * <p>The mask is the text typed on the row: it is copied into every new line
 * created by {@code I}, {@code TE} and {@code TS} (and into the first line of
 * an empty data set). The row is never part of the file and never dirties the
 * buffer; the definition lives in the session {@link Profile} and survives the
 * removal of the row, exactly like the tab definitions of {@code =TABS>}.
 *
 * <p>{@link #draft()} is what the row shows while it is displayed: pressing
 * Enter confirms it into {@link #defined()}. Removing the row without Enter
 * discards the draft and keeps the previous definition.
 *
 * <p>Pure and headless-testable: columns are 0-based data columns, the model
 * never sees the buffer or the screen.
 */
public class Mask {
  /** Confirmed mask (what new lines get). */
  private String defined = "";
  /** Text shown on the =MASK> row: edits are confirmed by Enter. */
  private String draft = "";

  public String defined() { return defined; }
  public String draft() { return draft; }

  /** True when a mask has been confirmed (an all-blank mask is no mask). */
  public boolean isDefined() { return !defined.isEmpty(); }

  /** Show the confirmed mask again (MASK line command, row re-displayed). */
  public void show() { draft = defined; }

  /** Enter: the text currently on the row becomes the mask. */
  public boolean commit() {
    String next = stripTrailing(draft);
    boolean changed = !next.equals(defined);
    defined = next;
    draft = defined;
    return changed;
  }

  /** Drop the edits and keep the confirmed definition (D/RESET without Enter). */
  public void resetDraft() { draft = defined; }

  /** Replace the draft text (typing, tests). */
  public void setDraft(String t) { draft = t == null ? "" : t; }

  public void copyFrom(Mask other) {
    if (other == null || other == this) return;
    defined = other.defined;
    draft = other.draft;
  }

  /**
   * The mask as a new line: the confirmed text, cut at the record width.
   * Empty when no mask is defined.
   */
  public String template(int lrecl) {
    String t = defined;
    if (lrecl > 0 && t.length() > lrecl) t = t.substring(0, lrecl);
    return t;
  }

  /**
   * Apply the mask to a new line. A line created by {@code I}/{@code I[n]} is
   * blank, so the text becomes the mask; the cursor goes to its first non-blank
   * character (see {@link #firstNonBlank(String)}).
   */
  public void applyTo(Line line, int lrecl) {
    if (line == null) return;
    String t = template(lrecl);
    if (!t.isEmpty()) line.setTextSilent(t);
  }

  /**
   * Apply the mask to a new line and then write {@code text} over it starting
   * at column {@code at} (TS: the moved tail keeps its columns). The mask stays
   * as the template of the columns the tail does not cover.
   */
  public void applyOver(Line line, int at, int lrecl) {
    if (line == null) return;
    String tpl = template(lrecl);
    if (tpl.isEmpty()) return;
    String moved = line.getText();
    int start = Math.max(0, at);
    StringBuilder sb = new StringBuilder(tpl);
    while (sb.length() < start + moved.length()) sb.append(' ');
    if (!moved.isEmpty()) sb.replace(start, start + moved.length(), moved);
    String out = sb.toString();
    if (lrecl > 0 && out.length() > lrecl) out = out.substring(0, lrecl);
    line.setTextSilent(out);
  }

  /** First non-blank column of a mask (0-based), or -1 when it is all blanks. */
  public static int firstNonBlank(String text) {
    if (text == null) return -1;
    for (int i = 0; i < text.length(); i++) if (text.charAt(i) != ' ') return i;
    return -1;
  }

  private static String stripTrailing(String s) {
    if (s == null) return "";
    int n = s.length();
    while (n > 0 && s.charAt(n - 1) == ' ') n--;
    return s.substring(0, n);
  }

  /** Write {@code ch} at a 0-based data column (the draft grows with blanks). */
  public void writeAt(int col, char ch) {
    if (col < 0) return;
    StringBuilder sb = new StringBuilder(draft);
    while (sb.length() <= col) sb.append(' ');
    sb.setCharAt(col, ch);
    draft = sb.toString();
  }

  /** Backspace ({@code delta = -1}) / Delete ({@code delta = 0}) on the draft. */
  public void deleteAt(int col, int delta) {
    int at = col + delta;
    if (at < 0 || at >= draft.length()) return;
    StringBuilder sb = new StringBuilder(draft);
    sb.deleteCharAt(at);
    draft = sb.toString();
  }

  /** Erase to end of the draft from a 0-based column. */
  public void eraseFrom(int col) {
    if (col <= 0) { draft = ""; return; }
    if (col >= draft.length()) return;
    draft = draft.substring(0, col);
  }
}
