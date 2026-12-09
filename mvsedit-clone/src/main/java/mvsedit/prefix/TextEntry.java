package mvsedit.prefix;

import mvsedit.model.Buffer;
import mvsedit.model.Line;

import java.util.ArrayList;
import java.util.List;

/**
 * ISPF {@code TE} (Text Entry): the marked line command inserts a continuous
 * blank area right below the marked line ("the editor inserts a single
 * continuous blank area for the specified number of lines or to the bottom of
 * the display"). The area is one logical line wrapped on the display: typing
 * past the right bound continues on the next row at the left bound, a blank row
 * starts a new paragraph and Enter ends the mode, flowing every paragraph into
 * real lines at word boundaries inside the current BOUNDS.
 *
 * <p>Enter after typed text leaves one blank line on the display (a new
 * paragraph) and moves the cursor two rows down; Enter on a blank row (or at
 * the last row of the area) ends text entry mode, exactly like the manual.
 *
 * <p>Pure data helper: no Swing, headless-testable. The area rows are session
 * only: they are pending insert lines (no line number, {@code ''''''} in the
 * prefix) and never reach the file while the mode is open.
 */
public final class TextEntry {
  private TextEntry() {}

  /** Outcome of an Enter inside a text entry area. */
  public static final class Enter {
    /** Caret row (0-based). */
    public final int row;
    /** Caret data column (0-based). */
    public final int col;
    /** True when the area was flowed and closed, false for a cursor move. */
    public final boolean ended;
    /** Status message (empty for a cursor move). */
    public final String message;
    /** Lines produced by the flow (0 when the area had no text). */
    public final int lines;

    Enter(int row, int col, boolean ended, String message, int lines) {
      this.row = row;
      this.col = col;
      this.ended = ended;
      this.message = message;
      this.lines = lines;
    }
  }

  /**
   * Inserts {@code count} blank entry rows right after {@code afterRow} and
   * returns the row of the first one. They are pending insert lines: they carry
   * no line number and Enter (see {@link #enter}) finalizes them.
   */
  public static int start(Buffer b, int afterRow, int count) {
    int at = Math.max(0, Math.min(afterRow + 1, b.size()));
    int n = Math.max(1, count);
    mvsedit.model.Mask mask = b.getProfile().mask;
    for (int i = 0; i < n; i++) {
      Line l = new Line("");
      l.setPendingInsert(true);
      l.setPendingMulti(true);
      l.setTextEntry(true);
      mask.applyTo(l, b.getLrecl()); // every entry row starts from the mask
      b.getLines().add(Math.min(at + i, b.size()), l);
    }
    return at;
  }

  /**
   * First and last row of the open text entry area, or null when there is none.
   *
   * <p>Ogni riga dell'area e' anche una riga pending-insert, quindi la ricerca
   * parte dall'indice cache {@link Buffer#pendingRows()} invece di scorrere
   * tutto il file: in EDIT su disco un Enter a meta' di un file da milioni di
   * righe non deve pagare una scansione completa a ogni pressione di tasto.
   */
  public static int[] area(Buffer b) {
    if (b == null) return null;
    int first = -1;
    for (int i : b.pendingRows()) {
      if (i < 0 || i >= b.size()) continue;
      if (b.line(i).isTextEntry()) { first = i; break; }
    }
    if (first < 0) return null;
    int last = first;
    while (last + 1 < b.size() && b.line(last + 1).isTextEntry()) last++;
    return new int[] {first, last};
  }

  /** True when {@code row} belongs to a text entry area. */
  public static boolean active(Buffer b, int row) {
    return b != null && row >= 0 && row < b.size() && b.line(row).isTextEntry();
  }

  /**
   * Where a character typed at {@code col} goes when it runs past the right
   * bound of the entry area: the next row, at the left bound. Null when the
   * caret is still inside the line or the area has no room left (the caller
   * locks the keyboard, as ISPF does when the display runs out of blanks).
   */
  public static int[] wrap(Buffer b, int row, int col, int leftBound, int rightBound) {
    if (!active(b, row)) return null;
    int left = Math.max(1, leftBound);
    int right = Math.max(left, rightBound);
    if (col < right) return null;
    int next = row + 1;
    if (next < b.size() && b.line(next).isTextEntry()) return new int[] {next, left - 1};
    return null;
  }

  /**
   * Enter inside the entry area: after typed text (a typed space counts too)
   * it opens a new paragraph (the cursor advances two rows, leaving one blank
   * line); on a never-typed row, at the last row or outside the area it ends
   * text entry mode and flows the text.
   */
  public static Enter enter(Buffer b, int caretRow, int leftBound, int rightBound) {
    int[] a = area(b);
    if (a == null) return null;
    int left = Math.max(1, leftBound);
    int right = Math.max(left, rightBound);
    // With a mask the entry rows are fixed templates: Enter always ends the
    // area (no paragraph reflow, the mask would be destroyed).
    if (b.getProfile().mask.isDefined()) return finish(b, left, right);
    if (caretRow >= a[0] && caretRow <= a[1]
        && !b.line(caretRow).getText().isEmpty()) {
      int target = caretRow + 2; // a new paragraph leaves one blank line
      if (target > a[1]) target = caretRow + 1;
      if (target <= a[1]) return new Enter(target, left - 1, false, "", 0);
    }
    return finish(b, left, right);
  }

  /**
   * Ends text entry mode: every paragraph of the area (blank rows separate
   * them) is flowed at word boundaries inside the bounds and becomes real
   * lines; unused blank rows are dropped. The caret goes to the first flowed
   * line, or back to the marked line when nothing was typed.
   */
  static Enter finish(Buffer b, int leftBound, int rightBound) {
    int[] a = area(b);
    if (a == null) return null;
    int from = a[0], to = a[1];
    if (b.getProfile().mask.isDefined())
      return finishMasked(b, from, to, b.getProfile().mask, leftBound, rightBound);
    int width = Math.max(1, rightBound - leftBound + 1);
    List<String> out = new ArrayList<>();
    List<String> outSource = new ArrayList<>(); // prefix/tail source of every flowed line
    List<String> paragraph = new ArrayList<>();
    String paragraphSource = null; // first line of the paragraph: its indent and tail
    for (int i = from; i <= to; i++) {
      String text = b.line(i).getText();
      // A never-typed row is the paragraph separator. A row that holds only
      // typed spaces is content: it is consolidated into an (empty) line
      // instead of disappearing with the unused blank rows.
      if (text.isEmpty()) {
        flush(paragraph, paragraphSource, out, outSource, width);
        paragraphSource = null;
      } else {
        if (paragraph.isEmpty()) paragraphSource = text;
        paragraph.add(TextFlow.segment(text, leftBound, rightBound));
      }
    }
    flush(paragraph, paragraphSource, out, outSource, width);
    // the area lines keep their position: the first ones are rewritten (a label
    // or any other line attribute set while typing survives), the extra flowed
    // lines are inserted after them and the unused blank rows are removed.
    // Every flowed row is put back in its BOUNDS window: the indentation of the
    // paragraph (text before the left bound) and the tail after the right bound
    // survive, so the result is aligned exactly like the display area.
    int oldCount = to - from + 1;
    for (int i = 0; i < out.size(); i++) {
      String content = out.get(i);
      String src = outSource.get(i) == null ? "" : outSource.get(i);
      String text = content.isEmpty() ? "" : TextFlow.rebuild(content, src, leftBound, rightBound);
      if (i < oldCount) {
        Line l = b.line(from + i);
        b.setText(from + i, text);
        l.setPendingInsert(false);
        l.setPendingMulti(false);
        l.setTextEntry(false);
      } else {
        b.getLines().add(from + i, new Line(text));
      }
    }
    // Le righe dell'area sono contigue: un solo intervallo invece di una
    // `getLines().remove` per riga (quadratico su un file grande).
    if (out.size() < oldCount)
      b.removeRows(from + out.size(), oldCount - out.size());
    int row = out.isEmpty() ? Math.max(0, from - 1) : from;
    String message = out.isEmpty() ? "Text entry ended"
        : "Text entry ended: " + out.size() + (out.size() == 1 ? " line" : " lines");
    return new Enter(row, Math.max(0, leftBound - 1), true, message, out.size());
  }

  /**
   * Finalization under a mask: no reflow. Every non-blank row keeps its text
   * exactly as typed (the mask template included); rows that still hold only
   * the mask are dropped, like the unused blank rows of a plain entry area.
   */
  private static Enter finishMasked(Buffer b, int from, int to,
      mvsedit.model.Mask mask, int leftBound, int rightBound) {
    String tpl = mask.template(b.getLrecl());
    List<String> kept = new ArrayList<>();
    for (int i = from; i <= to; i++) {
      String t = b.line(i).getText();
      if (t.isEmpty()) continue; // never typed
      if (!tpl.isEmpty() && t.equals(tpl)) continue; // nothing typed over the mask
      kept.add(t);
    }
    int oldCount = to - from + 1;
    for (int i = 0; i < kept.size(); i++) {
      Line l;
      if (i < oldCount) {
        l = b.line(from + i);
      } else {
        l = new Line("");
        b.getLines().add(from + i, l);
      }
      b.setText(from + i, kept.get(i));
      l.setPendingInsert(false);
      l.setPendingMulti(false);
      l.setTextEntry(false);
    }
    // Le righe dell'area sono contigue: anche qui un solo intervallo.
    if (kept.size() < oldCount) {
      int at = from + kept.size();
      int count = Math.min(oldCount - kept.size(), Math.max(0, b.size() - at));
      if (count > 0) b.removeRows(at, count);
    }
    // any remaining entry row (unlikely) must not stay pending
    for (int i = from; i < b.size() && i < from + kept.size(); i++) {
      b.line(i).setPendingInsert(false);
      b.line(i).setPendingMulti(false);
      b.line(i).setTextEntry(false);
    }
    int row = kept.isEmpty() ? Math.max(0, from - 1) : from;
    String message = kept.isEmpty() ? "Text entry ended"
        : "Text entry ended: " + kept.size() + (kept.size() == 1 ? " line" : " lines");
    return new Enter(row, Math.max(0, leftBound - 1), true, message, kept.size());
  }

  private static void flush(List<String> paragraph, String source, List<String> out,
      List<String> outSource, int width) {
    if (paragraph.isEmpty()) return;
    if (!out.isEmpty()) { out.add(""); outSource.add(""); } // one blank line between paragraphs
    List<String> lines = TextFlow.wrap(TextFlow.joinWrapped(paragraph, width), width);
    if (lines.isEmpty()) { // a paragraph made only of typed blanks still gets its line
      out.add("");
      outSource.add(source);
    } else {
      for (String line : lines) {
        out.add(line);
        outSource.add(source);
      }
    }
    paragraph.clear();
  }
}
