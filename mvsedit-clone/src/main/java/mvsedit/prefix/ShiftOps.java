package mvsedit.prefix;

/**
 * Pure implementation of the four ISPF shift line commands, restricted to the
 * current BOUNDS window:
 *
 * <ul>
 *   <li>{@code (} / {@code )} column shift: moves every character inside the
 *       bounds without altering their relative spacing; the characters pushed
 *       past the opposite bound are deleted and blanks are inserted at the
 *       source bound.</li>
 *   <li>{@code <} / {@code >} data shift: moves the <em>body</em> of the
 *       program statement, leaving the label and the comments where they are.
 *       The body is moved as a rigid block (its inner spacing is never
 *       altered) and only the part that lies inside the bounds takes part in
 *       the shift: the columns outside the bounds are copied unchanged.</li>
 * </ul>
 *
 * <p>The data shift rules:
 * <ul>
 *   <li>the line type is decided by the first non-blank <em>inside</em> the
 *       window: a comment marker there means the whole line is a comment and
 *       is never shifted;</li>
 *   <li>the fixed prefix (a label in column 1, or a marker lying outside the
 *       window - the COBOL {@code *} in column 7) never moves;</li>
 *   <li>the body ends at the inline comment, recognized by its marker
 *       ({@code *>}, {@code /*}, {@code //}, {@code --}) and not by a run of
 *       blanks: a run of blanks inside a statement (a title, for instance) is
 *       part of the body and is never eaten;</li>
 *   <li>shifting right with no room stops without moving anything and reports
 *       {@code incomplete}; shifting left stops at the left bound and reports
 *       {@code incomplete} too (partial shift).</li>
 * </ul>
 *
 * <p>The record is variable length: the shift window is the part of the line
 * between the bounds, and the text outside it is copied unchanged. The record
 * width (LRECL) is the outer limit: a shift never pushes a character past it.
 * The class is headless: no Swing, no Buffer dependency.
 */
public final class ShiftOps {
  private ShiftOps() {}

  /** Result of a data shift. */
  public static final class DataResult {
    public final String text;
    /** True when the requested amount could not be applied completely. */
    public final boolean incomplete;

    DataResult(String text, boolean incomplete) {
      this.text = text == null ? "" : text;
      this.incomplete = incomplete;
    }
  }

  /**
   * Column shift inside {@code [leftBound,rightBound]} (1-based, inclusive).
   *
   * @param amount number of columns (default 2 is chosen by the caller)
   * @param right  true for {@code )}, false for {@code (}
   * @param recordWidth record width of the file (the LRECL): the outer limit
   */
  public static String columnShift(String text, int leftBound, int rightBound,
      int amount, boolean right, int recordWidth) {
    String src = text == null ? "" : text;
    int width = Math.max(1, recordWidth);
    int l = clamp(leftBound - 1, 0, width);
    int r = clamp(rightBound, 0, width);
    int n = Math.max(0, amount);
    if (r <= l || n == 0) return src;
    int winEnd = Math.min(r, src.length()); // end of the content inside the window
    if (winEnd <= l) return src;            // nothing to shift
    String win = src.substring(l, winEnd);
    int cap = r - l;                        // window width
    n = Math.min(n, cap);
    String moved;
    if (right) {
      // the characters pushed past the right bound are deleted
      int keep = Math.min(win.length(), cap - n);
      moved = " ".repeat(n) + win.substring(0, keep);
    } else {
      // the characters pushed past the left bound are deleted
      int drop = Math.min(n, win.length());
      moved = win.substring(drop) + " ".repeat(n);
    }
    if (moved.length() > cap) moved = moved.substring(0, cap);
    return src.substring(0, l) + moved + src.substring(winEnd);
  }

  /**
   * Data shift inside {@code [leftBound,rightBound]} (1-based, inclusive).
   *
   * <p>The body of the statement is moved as a rigid block and only inside the
   * bounds: the text outside them (label, comment marker, tail of the line) is
   * copied unchanged. Shifting right with no room until the right bound stops
   * without moving anything; shifting left stops at the left bound and the
   * amount actually applied may be smaller than requested.
   *
   * @param amount number of columns (default 2 is chosen by the caller)
   * @param right  true for {@code >}, false for {@code <}
   * @param recordWidth record width of the file (the LRECL): the outer limit
   */
  public static DataResult dataShift(String text, int leftBound, int rightBound,
      int amount, boolean right, int recordWidth) {
    String src = text == null ? "" : text;
    int width = Math.max(1, recordWidth);
    int l = clamp(leftBound - 1, 0, width);   // first column inside the window
    int r = clamp(rightBound, 0, width);      // one past the last column
    int n = Math.max(0, amount);
    if (r <= l || n == 0) return new DataResult(src, false);
    int winEnd = Math.min(r, src.length());  // end of the content inside the window
    if (winEnd <= l) return new DataResult(src, false);

    // 1. the line type: the first non-blank INSIDE the window decides. A comment
    //    marker there means the whole line is a comment: it is never shifted.
    int wf = firstNonBlank(src, l, winEnd);
    if (wf < 0) return new DataResult(src, false);          // only blanks in the window
    if (isCommentOnly(src, wf, winEnd)) return new DataResult(src, false);

    // 2. the fixed prefix: a label at the left bound (or in column 1), or a
    //    marker lying OUTSIDE the window (the COBOL '*' in column 7)
    int fixedEnd = l;
    boolean labelled = false;
    if (src.length() > l && src.charAt(l) != ' ') {
      fixedEnd = labelEnd(src, l);     // ISPF: a non-blank at the left bound is a label
      labelled = true;
    } else {
      int all = firstNonBlank(src, 0, src.length());
      if (all == 0) {
        fixedEnd = labelEnd(src, 0);
        labelled = true;
      } else if (all > 0 && all < l) {
        fixedEnd = all + 1;            // the marker stays where it is
      }
    }

    // 3. the body: after the fixed prefix, up to the inline comment
    int dataStart = firstNonBlank(src, fixedEnd, src.length());
    if (dataStart < 0) return new DataResult(src, false);   // only a label
    if (isCommentOnly(src, dataStart, src.length())) return new DataResult(src, false);
    int comment = inlineComment(src, dataStart, src.length());
    int dataEnd = comment >= 0
        ? lastNonBlank(src, dataStart, comment)
        : lastNonBlank(src, dataStart, src.length());
    if (dataEnd < dataStart) return new DataResult(src, false);

    // 4. the movable block: the body clipped to the bounds window
    int blockStart = Math.max(dataStart, l);
    int blockEnd = Math.min(dataEnd, r - 1);
    if (blockEnd < blockStart) return new DataResult(src, false);  // the body is outside

    return right
        ? dataRight(src, width, r, blockStart, blockEnd, n)
        : dataLeft(src, l, fixedEnd, labelled, blockStart, blockEnd, n);
  }

  /**
   * Data shift right: the body moves right, the blanks right after it are
   * taken back so the inline comment stays where it is. When there is no room
   * until the right bound (or the record width) nothing moves at all and the
   * shift is reported as incomplete.
   */
  private static DataResult dataRight(String src, int width, int r,
      int blockStart, int blockEnd, int n) {
    int limit = Math.min(r - 1, width - 1);   // the right bound and the record width
    int k = Math.min(n, Math.max(0, limit - blockEnd));
    if (k <= 0) return new DataResult(src, true);   // no room: nothing moves
    StringBuilder sb = new StringBuilder(src);
    sb.insert(blockStart, " ".repeat(k));            // the body moves right
    int after = blockEnd + k + 1;                    // the cell right after the body
    int cut = blanksAt(sb, after, k);
    // the tail must not be pushed past the record width
    int growth = k - cut;
    if (growth > 0 && src.length() + growth > width) {
      k = Math.max(0, k - (src.length() + growth - width));
      if (k <= 0) return new DataResult(src, true);
      sb = new StringBuilder(src);
      sb.insert(blockStart, " ".repeat(k));
      after = blockEnd + k + 1;
      cut = blanksAt(sb, after, k);
    }
    if (cut > 0) sb.delete(after, after + cut);      // the tail stays where it was
    return new DataResult(sb.toString(), k < n);
  }

  /**
   * Data shift left: the blanks before the body are removed and the same
   * number of blanks is put back right after it, so the tail (the inline
   * comment) does not move. The body may not cross the left bound: the amount
   * actually applied can be smaller than requested.
   */
  private static DataResult dataLeft(String src, int l, int fixedEnd, boolean labelled,
      int blockStart, int blockEnd, int n) {
    int leftLimit = Math.max(l, fixedEnd);
    int space = blockStart - leftLimit;
    int removable = blanksBefore(src, fixedEnd, blockStart) - (labelled ? 1 : 0);
    int k = Math.min(n, Math.max(0, Math.min(space, removable)));
    if (k <= 0) return new DataResult(src, true);   // no room: nothing moves
    StringBuilder sb = new StringBuilder(src);
    sb.delete(blockStart - k, blockStart);           // the body moves left
    sb.insert(blockEnd - k + 1, " ".repeat(k));      // the tail stays where it was
    return new DataResult(sb.toString(), k < n);
  }

  /**
   * End of the label token starting at {@code from}: up to the first blank
   * (the ':' of a JCL label belongs to the label).
   */
  private static int labelEnd(String s, int from) {
    int e = from;
    while (e < s.length() && s.charAt(e) != ' ') e++;
    return e;
  }

  /** First nonblank at/after {@code from}, or -1. */
  private static int firstNonBlank(String s, int from, int end) {
    for (int i = Math.max(0, from); i < end && i < s.length(); i++)
      if (s.charAt(i) != ' ') return i;
    return -1;
  }

  /** Last nonblank in {@code [from,end)}, or -1. */
  private static int lastNonBlank(String s, int from, int end) {
    for (int i = Math.min(end, s.length()) - 1; i >= from; i--)
      if (s.charAt(i) != ' ') return i;
    return -1;
  }

  /** Number of blanks right before {@code to} (at most from..to). */
  private static int blanksBefore(String s, int from, int to) {
    int n = 0;
    for (int i = to - 1; i >= from && i >= 0; i--) {
      if (s.charAt(i) != ' ') break;
      n++;
    }
    return n;
  }

  /** Number of blanks starting at {@code from} (at most {@code max}). */
  private static int blanksAt(StringBuilder sb, int from, int max) {
    int n = 0;
    while (n < max && from + n < sb.length() && sb.charAt(from + n) == ' ') n++;
    return n;
  }

  /**
   * First inline comment marker ({@code *>} COBOL, {@code /*} C, {@code //}
   * C++, {@code --} SQL) outside a quoted string, or -1.
   */
  private static int inlineComment(String s, int from, int end) {
    boolean quoted = false;
    char quote = 0;
    for (int i = Math.max(0, from); i < end && i < s.length(); ) {
      char c = s.charAt(i);
      if (quoted) {
        if (c == quote) quoted = false;
        i++;
        continue;
      }
      if (c == '\'' || c == '"') {
        quoted = true;
        quote = c;
        i++;
        continue;
      }
      if (c == '*' && i + 1 < end && s.charAt(i + 1) == '>') return i;   // COBOL
      if (c == '/' && i + 1 < end && s.charAt(i + 1) == '*') return i;   // C
      if (c == '/' && i + 1 < end && s.charAt(i + 1) == '/'
          && (i + 2 >= end || s.charAt(i + 2) == ' ' || s.charAt(i + 2) == '/'
              || s.charAt(i + 2) == '*')) return i;                      // C++
      if (c == '-' && i + 1 < end && s.charAt(i + 1) == '-') return i;   // SQL
      i++;
    }
    return -1;
  }

  /** A line whose first nonblank starts a comment is left alone. */
  private static boolean isCommentOnly(String s, int start, int end) {
    char c = s.charAt(start);
    if (c == '*') return true; // COBOL column-7 comments (and a leading C block comment)
    if (c == '/' && start + 1 < end) {
      char next = s.charAt(start + 1);
      if (next == '*') return true; // /* ... */
      // // starts a C++ comment, but "//STEP" is normal JCL: only skip a
      // slash comment when the third char is blank, another slash or a star.
      if (next == '/' && (start + 2 >= end || s.charAt(start + 2) == ' '
          || s.charAt(start + 2) == '/' || s.charAt(start + 2) == '*')) return true;
    }
    if (c == '-' && start + 1 < end && s.charAt(start + 1) == '-') return true; // SQL --
    return false;
  }

  private static int clamp(int v, int lo, int hi) {
    return Math.max(lo, Math.min(hi, v));
  }
}
