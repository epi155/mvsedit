package mvsedit.control;

/** Pure 6-char prefix field edits (headless-testable). */
public final class PrefixField {
  private PrefixField() {}

  private static char[] cells(String cur) {
    String s = (cur == null ? "" : cur.toUpperCase()) + "      ";
    return s.substring(0, 6).toCharArray();
  }
  private static String trim(char[] a) {
    int end = 6;
    while (end > 0 && a[end - 1] == ' ') end--;
    return new String(a, 0, end);
  }

  /** Overwrite cell col (0-5), uppercase like the 3270. */
  public static String writeAt(String cur, int col, char ch) {
    if (col < 0 || col > 5) return cur == null ? "" : cur;
    char[] a = cells(cur);
    a[col] = Character.toUpperCase(ch);
    return trim(a);
  }

  /** Blank cell col (Delete key). */
  public static String deleteAt(String cur, int col) {
    if (col < 0 || col > 5) return cur == null ? "" : cur;
    char[] a = cells(cur);
    a[col] = ' ';
    return trim(a);
  }

  /** Blank cells col..5 (mainframe ERASE EOF on a prefix field). */
  public static String eraseFrom(String cur, int col) {
    if (col < 0) col = 0;
    if (col > 5) return cur == null ? "" : cur;
    char[] a = cells(cur);
    for (int i = col; i < 6; i++) a[i] = ' ';
    return trim(a);
  }
}
