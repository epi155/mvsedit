package mvsedit.view;

import javax.swing.JTextField;

/**
 * Title row as one true full-width 3270 row: the <b>mode tag</b> on the far
 * left, then the dataset name, and the Columns indicator RIGHT-ALIGNED one
 * blank column before the window border, so caret columns match screen columns
 * exactly (same grid font, field spanning the whole row).
 *
 * <pre>
 * EDIT  filename                                   Columns 00001 00072
 * ^^^^  ^^^^^^^^__ dataset name (all the space up to the indicator)
 *   \________________ EDIT or VIEW: the file is writable or read-only
 * </pre>
 *
 * <p>The mode tag replaces the hostname shown by the mainframe emulator: on a
 * PC it told nothing useful, while EDIT/VIEW is what the user needs at a
 * glance. It is four characters in both cases, so the dataset always starts at
 * the same screen column and comes two blanks after the tag.
 *
 * <p>The indicator is right-aligned like on the mainframe: the group
 * {@code "Columns 00001 00072"} ends one column before the right edge, and
 * the dataset name on the left is truncated (with an ellipsis) when there is
 * not enough room.
 */
public final class TitleLine {
  private TitleLine() {}

  /** Mode tag of a writable file. */
  public static final String EDIT = "EDIT";
  /** Mode tag of a read-only (VIEW) file. */
  public static final String VIEW = "VIEW";
  /** Blanks between the mode tag and the dataset name. */
  public static final int GAP = 2;

  /** The mode tag for the buffer state: {@code EDIT} or {@code VIEW}. */
  public static String mode(boolean readOnly) { return readOnly ? VIEW : EDIT; }

  /** Exactly {@code cols} chars: left part + Columns indicator at the end. */
  public static String format(String dataset, int leftCol, int dataWidth, int cols) {
    return build(dataset, false, false, leftCol, dataWidth, cols, 72).text;
  }

  /** Same row, with a trailing {@code *} on the dataset when {@code dirty}. */
  public static String format(String dataset, boolean dirty, int leftCol, int dataWidth, int cols) {
    return build(dataset, dirty, false, leftCol, dataWidth, cols, 72).text;
  }

  /** Row text plus the index of the painted {@code *} (or -1 when absent/truncated). */
  public static Title build(String dataset, boolean dirty, int leftCol, int dataWidth, int cols) {
    return build(dataset, dirty, false, leftCol, dataWidth, cols, 72);
  }

  /**
   * Same row, but the last visible column is the one the panel really shows
   * (the record width may be narrower than the screen): the indicator never
   * points past the end of the record.
   *
   * <p>The indicator is RIGHT-ALIGNED to the right edge of the row: its last
   * digit sits one blank column before the window border (like the SCROLL
   * block of the command row), on every geometry, wide or narrow.
   */
  public static Title build(String dataset, boolean dirty, int leftCol, int dataWidth,
      int cols, int visibleCols) {
    return build(dataset, dirty, false, leftCol, dataWidth, cols, visibleCols);
  }

  /**
   * Come sopra, con il tag {@code EDIT} o {@code VIEW} in testa: {@code EDIT}
   * per un file modificabile, {@code VIEW} per uno aperto in sola lettura.
   */
  public static Title build(String dataset, boolean dirty, boolean readOnly, int leftCol,
      int dataWidth, int cols, int visibleCols) {
    if (cols <= 0) return new Title("", -1);
    int l = leftCol + 1;
    int r = (int) Math.min((long) Math.max(0, dataWidth),
        (long) l + Math.max(1, visibleCols) - 1);
    String right = "Columns " + columnsField(l) + " " + columnsField(r);
    if (cols <= right.length()) return new Title(right.substring(0, cols), -1);
    String tag = mode(readOnly);
    String ds = dataset == null ? "" : dataset;
    int star = tag.length() + GAP + ds.length(); // right after the dataset name
    String left = tag + " ".repeat(GAP) + ds + (dirty ? "*" : "");
    // right-aligned to the window edge (0-based column): the indicator ends
    // one blank column before the border, like the SCROLL value field; the
    // dataset name is truncated when there is not enough room
    int edge = CmdRow.viewEdge(cols);
    int leftW = Math.max(1, edge - right.length() - 1);
    if (left.length() > leftW) left = left.substring(0, Math.max(0, leftW - 1)) + "~";
    StringBuilder b = new StringBuilder(left);
    while (b.length() < leftW) b.append(' ');
    return new Title(ChromePad.padToWidth(b.append(right).toString(), cols),
        dirty && star < left.length() ? star : -1);
  }

  /**
   * Uno dei due campi a 5 cifre di {@code Columns}: oltre 99999 si mostrano
   * <b>solo le 5 cifre meno significative</b> ({@code col mod 100000}), come i
   * campi numerici a larghezza fissa del 3270 (100000 -&gt; {@code 00000}).
   * Cosi' l'indicatore non si allarga su un record lunghissimo (un file js/css
   * minimizzato puo' avere righe da milioni di colonne).
   */
  public static String columnsField(int col) {
    return String.format("%05d", Math.floorMod(col, 100000));
  }

  /** Title row text and the dirty-marker column (view may paint that char in red). */
  public static final class Title {
    public final String text;
    public final int star;
    private Title(String text, int star) { this.text = text; this.star = star; }
  }

  /** Rewrite field text without moving the caret (used on every refresh). */
  public static void setPreservingCaret(JTextField f, String text) {
    if (f.getText().equals(text)) return;
    int dot = f.getCaretPosition();
    int mark = f.getCaret().getMark();
    f.setText(text);
    int len = f.getText().length();
    f.setCaretPosition(Math.max(0, Math.min(len, dot)));
    f.getCaret().moveDot(Math.max(0, Math.min(len, mark)));
  }
}
