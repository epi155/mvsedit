package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.model.Mask;
import mvsedit.model.TabStops;
import java.util.List;

/**
 * ISPF insert sequences. A bare {@code I} inserts one live pending line
 * (six apostrophes, {@link #MARK}, in the line-command field); Enter commits it
 * and opens the next one (single-line continuation). {@code I[n]} with n &gt; 1
 * inserts n pending lines; the next Enter finalizes the whole batch: empty
 * rows are removed, rows with text keep it and get their line number, and no
 * new pending row is opened.
 *
 * <p>Pure data helper: no Swing, headless-testable. The pending flags live on
 * {@link Line} (session only, never written to the file).
 */
public final class InsertPending {
  private InsertPending() {}

  /** Text shown in the 6-cell line-command field of a pending inserted line. */
  public static final String MARK = "''''''";

  /** Outcome of committing one pending line. */
  public static final class Result {
    /** Caret row (0-based): the new pending line, or the committed one when the
     *  sequence ended. */
    public final int row;
    /** Caret data column (0-based). */
    public final int col;
    /** The line that just left the pending state. */
    public final int committedRow;
    /** True when a new pending line was opened below. */
    public final boolean continued;

    Result(int row, int col, int committedRow, boolean continued) {
      this.row = row;
      this.col = col;
      this.committedRow = committedRow;
      this.continued = continued;
    }
  }

  /** Outcome of finalizing an I[n] (n &gt; 1) batch. */
  public static final class MultiResult {
    /** Caret row after finalization. */
    public final int row;
    /** Caret data column after finalization. */
    public final int col;
    /** Pending rows that had text and became normal lines. */
    public final int kept;
    /** Empty pending rows that were removed. */
    public final int removed;

    MultiResult(int row, int col, int kept, int removed) {
      this.row = row;
      this.col = col;
      this.kept = kept;
      this.removed = removed;
    }

    /** Status-bar message: "2 lines inserted, 3 deleted" / "4 lines deleted". */
    public String message() {
      if (kept == 0) return removed + (removed == 1 ? " line deleted" : " lines deleted");
      String s = kept + (kept == 1 ? " line inserted" : " lines inserted");
      if (removed > 0) s += ", " + removed + " deleted";
      return s;
    }
  }

  /** First data column that is not a space, or -1 when the text is all blanks. */
  public static int firstNonBlank(String text) {
    if (text == null) return -1;
    for (int i = 0; i < text.length(); i++) if (text.charAt(i) != ' ') return i;
    return -1;
  }

  /**
   * True when a pending line was never given any content: the text is empty,
   * or it still holds exactly the mask template. A typed space makes the text
   * non-empty, so the line counts as content and is consolidated instead of
   * being removed.
   */
  public static boolean untouched(String text, String template) {
    if (text == null || text.isEmpty()) return true;
    return template != null && !template.isEmpty()
        && text.stripTrailing().equals(template.stripTrailing());
  }

  /**
   * Caret column (0-based) of the first software tab of a pending line, or
   * -1 when no software tab is defined. With tabs the caret of a fresh insert
   * starts on the first tab field, exactly like the ISPF sequence.
   */
  public static int firstTabColumn(TabStops tabs, String text) {
    if (tabs == null) return -1;
    int[] field = tabs.softwareFieldAfter(0);
    return field == null ? -1 : TabStops.fieldTarget(field, text == null ? "" : text) - 1;
  }

  /**
   * Caret column (0-based) of the first software tab <b>strictly right</b> of
   * {@code fromCol} (0-based), or -1 when the caret is already on the last
   * tab. No wrap-around: Enter at the last tab ends the insert sequence.
   */
  public static int nextTabColumn(TabStops tabs, String text, int fromCol) {
    if (tabs == null) return -1;
    int[] field = tabs.softwareFieldAfter(Math.max(0, fromCol) + 1);
    return field == null ? -1 : TabStops.fieldTarget(field, text == null ? "" : text) - 1;
  }

  /**
   * Caret column (0-based) of a newly created pending line: the first software
   * tab when tabs are defined, otherwise the first non-blank of the mask (one
   * column past it, so typing overwrites the template), otherwise column 0.
   */
  public static int initialCaret(Buffer b, Line line) {
    String text = line == null ? "" : line.getText();
    int tab = b == null ? -1 : firstTabColumn(b.getProfile().tabs, text);
    if (tab >= 0) return tab;
    int nb = Mask.firstNonBlank(text);
    return nb >= 0 ? nb + 1 : 0;
  }

  /**
   * 1-based line number shown in the prefix. Pending lines have no number and
   * do not consume one: the lines after them keep their numbers until the
   * pending line is committed (as in the ISPF insert sequence).
   *
   * <p>The buffer caches the pending rows: counting them row by row was O(file)
   * at every repaint.
   */
  public static int displayNumber(Buffer b, int row) {
    if (b == null) return Math.max(1, row + 1);
    return b.displayNumber(row);
  }

  /**
   * Commit the single-I pending line at {@code row}. Text on the line opens
   * the next pending line below, with the caret under its first non-blank
   * character; a blank line is removed and ends the sequence (typing nothing
   * must not insert an empty line).
   *
   * <p>With a mask the pending line starts pre-filled with the mask template
   * and every continuation line is pre-filled the same way. A line left
   * untouched (still the template, or erased to blanks) is removed as well.
   *
   * @return null when {@code row} is not a bare-I pending line (I[n] batches
   *         go through {@link #finalizeMulti})
   */
  public static Result commit(Buffer b, int row) {
    if (b == null || row < 0 || row >= b.size()) return null;
    Line l = b.line(row);
    if (!l.isPendingInsert() || l.isPendingMulti()) return null;
    String text = l.getText();
    String tpl = b.getProfile().mask.template(b.getLrecl());
    boolean masked = !tpl.isEmpty();
    int first = firstNonBlank(text);
    boolean untouched = untouched(text, tpl);
    l.setPendingInsert(false);
    l.setPendingMulti(false);
    if (untouched) { // nothing typed: drop the row, end the sequence
      b.getLines().remove(row);
      int at = Math.min(row, Math.max(0, b.size() - 1));
      b.setCursorRow(at);
      b.setCursorCol(0);
      b.clamp();
      return new Result(at, 0, row, false);
    }
    Line next = new Line("");
    b.getProfile().mask.applyTo(next, b.getLrecl()); // continuation starts from the mask
    next.setPendingInsert(true);
    int at = row + 1;
    b.getLines().add(at, next);
    // With tabs the new pending line starts on its first software tab; with a
    // mask the caret goes to its first non-blank character, exactly like the
    // initial I; without either it stays under the typed text.
    int tab = firstTabColumn(b.getProfile().tabs, next.getText());
    int col = tab >= 0
        ? Math.min(tab, Math.max(0, b.dataWidth() - 1))
        : masked
            ? Math.max(0, Mask.firstNonBlank(next.getText()) + 1)
            : Math.min(first, Math.max(0, b.dataWidth() - 1));
    b.setCursorRow(at);
    b.setCursorCol(col);
    b.touch(); // the new pending line is a real change (the initial I already snapshotted)
    b.clamp();
    return new Result(at, col, row, true);
  }

  /**
   * Row index of the single (bare-{@code I}) pending line, or -1 when there is
   * none. {@code I[n]} batches are not returned: they finalize as a whole.
   */
  public static int singlePendingRow(Buffer b) {
    if (b == null) return -1;
    List<Line> lines = b.getLines();
    for (int i = 0; i < lines.size(); i++) {
      Line l = lines.get(i);
      if (l.isPendingInsert() && !l.isPendingMulti()) return i;
    }
    return -1;
  }

  /**
   * Caret row after committing the pending line at {@code pendingRow} while the
   * caret sits on another row: the caret keeps the same logical line, shifted
   * when that line is removed or when a new pending line is opened below it.
   */
  public static int awayCaretRow(int caretRow, int pendingRow, boolean continued) {
    if (caretRow <= pendingRow) return Math.max(0, caretRow); // pending line below the caret
    return continued ? caretRow + 1 : Math.max(0, caretRow - 1);
  }

  /** True when at least one pending batch is still open (I[n] with n &gt; 1, or
   *  the blank rows of a TS text split). */
  public static boolean hasMulti(Buffer b) {
    if (b == null) return false;
    for (Line l : b.getLines()) if (l.isPendingInsert() && l.isPendingMulti()) return true;
    return false;
  }

  /**
   * Finalize every pending I[n] (n &gt; 1) line: empty rows are removed, rows
   * with text keep it and lose the pending flag (so the line number shows).
   * No new pending line is created. The caret stays on the line under it when
   * that line survives; otherwise it moves to the nearest row after the
   * removed blanks, or to the insertion point when the whole block is gone.
   *
   * @return null when there is no pending multi line
   */
  public static MultiResult finalizeMulti(Buffer b, int cursorRow, int cursorCol) {
    if (b == null) return null;
    Line cursorLine = (cursorRow >= 0 && cursorRow < b.size()) ? b.line(cursorRow) : null;
    List<Line> lines = b.getLines();
    String tpl = b.getProfile().mask.template(b.getLrecl());
    int first = Integer.MAX_VALUE, kept = 0, removed = 0;
    for (int i = lines.size() - 1; i >= 0; i--) {
      Line l = lines.get(i);
      if (!l.isPendingInsert() || !l.isPendingMulti()) continue;
      first = Math.min(first, i);
      String text = l.getText();
      // With a mask a row that still holds only the template counts as empty,
      // exactly like a blank row of a plain insert batch. A typed space makes
      // the text non-empty, so it is kept and numbered.
      boolean empty = untouched(text, tpl);
      if (empty) { // nothing typed: the row disappears
        lines.remove(i);
        removed++;
      } else {                              // typed text: keep it, show the number
        l.setPendingInsert(false);
        l.setPendingMulti(false);
        kept++;
      }
    }
    if (kept == 0 && removed == 0) return null;
    int row, col = Math.max(0, cursorCol);
    if (cursorLine != null) {
      int idx = lines.indexOf(cursorLine);
      if (idx >= 0) {
        row = idx; // the caret stays on its line (kept text or a real line below/above)
      } else {
        row = Math.min(Math.max(0, cursorRow), Math.max(0, lines.size() - 1));
        col = 0; // its blank pending row was removed: nearest row at/after it
      }
    } else {
      row = Math.min(Math.max(0, first), Math.max(0, lines.size() - 1));
      col = 0;
    }
    if (lines.isEmpty()) row = 0;
    b.setCursorRow(row);
    b.setCursorCol(col);
    if (removed > 0) b.touch(); // deleting empty rows is a real change
    b.clamp();
    return new MultiResult(row, col, kept, removed);
  }
}
