package mvsedit.view;

/**
 * Display-only substitute for the control characters.
 *
 * <p>A C0 control (U+0000..U+001F), DEL (U+007F), a C1 control
 * (U+0080..U+009F) or the soft hyphen (U+00AD) has no reliable glyph: most
 * fonts draw nothing, a notdef box, or a mark that changes the advance and
 * breaks the 3270 grid. Every one of them is therefore painted as
 * {@link #GLYPH} (U+25A1 WHITE SQUARE).
 *
 * <p>The character of the file is never touched: the mapping is one character
 * to one character, so the screen columns, the block cursor, the selections
 * and the FIND marks stay where they were, while the model, SAVE, the
 * CUT/PASTE buffers and the hexadecimal rows keep reading the original value
 * (a NUL is still a NUL, saved as the byte 0x00).
 *
 * <p>Pure and headless-testable: {@link #display(String)} returns the same
 * string instance when there is nothing to substitute, so the paint path pays
 * nothing for the rows without control characters.
 */
public final class CtrlGlyphs {
  /** The character painted in place of a control character. */
  public static final char GLYPH = '\u25A1';

  private CtrlGlyphs() {}

  /** True for the characters painted as {@link #GLYPH}: C0 00-1F, DEL 7F,
   *  C1 80-9F and the soft hyphen AD. */
  public static boolean isControl(char c) {
    return c < 0x20 || c == 0x7F || (c >= 0x80 && c <= 0x9F) || c == 0xAD;
  }

  /** The character to paint: the character itself, or {@link #GLYPH}. */
  public static char display(char c) {
    return isControl(c) ? GLYPH : c;
  }

  /**
   * The text to paint for {@code s}: control characters replaced by
   * {@link #GLYPH}, everything else (including surrogate pairs) unchanged.
   *
   * @return the same instance when {@code s} has no control character
   */
  public static String display(String s) {
    if (s == null) return "";
    int n = s.length();
    for (int i = 0; i < n; i++) if (isControl(s.charAt(i))) return substitute(s, i);
    return s;
  }

  /**
   * Same as {@link #display(String)} but only the window {@code [from,to)}
   * (the columns that really land on the screen) is checked: painting a row of
   * a minified js/css file (one line of a few million characters) then costs
   * the visible columns, not the whole record. The indices of the result stay
   * absolute (when the window is clean it is the same instance; when it is
   * not, the substitution covers the rest of the line, since a visible
   * control character is rare).
   */
  public static String display(String s, int from, int to) {
    if (s == null) return "";
    int b = Math.max(0, Math.min(from, s.length()));
    int e = Math.max(b, Math.min(to, s.length()));
    for (int i = b; i < e; i++) if (isControl(s.charAt(i))) return substitute(s, i);
    return s;
  }

  /** Copy from the first control character on (the prefix is already clean). */
  private static String substitute(String s, int first) {
    char[] out = s.toCharArray();
    for (int i = first; i < out.length; i++) out[i] = display(out[i]);
    return new String(out);
  }
}
