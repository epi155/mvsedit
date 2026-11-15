package mvsedit.edit;

import mvsedit.highlight.Language;

/**
 * The word under a double click: the characters that make up a word depend on
 * the language of the text (pure, headless-testable).
 *
 * <p>Letters, digits and {@code '_'} are word characters everywhere — that is
 * the {@code \w} used when the language is <b>Off</b> ({@link Language#NONE}).
 * Each language then adds the punctuation its own names may contain: the
 * <b>hyphen</b> in COBOL ({@code W-DT-OGGI-MM} is one name, not three), the dots
 * of a JCL dataset, the {@code $} of a Java identifier, and so on.
 */
public final class WordSelect {
  private WordSelect() {}

  /** A character of {@code \w}: letters, digits and '_' only. */
  static boolean isRegexWord(char c) {
    return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
        || (c >= '0' && c <= '9') || c == '_';
  }

  /**
   * Extra characters (besides letters, digits and {@code '_'}) that belong to a
   * word of this language.
   *
   * @return the punctuation allowed inside a name ("" when there is none)
   */
  public static String extras(Language lang) {
    if (lang == null) return "";
    switch (lang) {
      case COBOL: return "-";          // W-DT-OGGI-MM is one name
      case BMS: return "-";            // map/field names
      case ISPF_PANEL: return "-";     // panel names and variables
      case JCL: return "-.@#$";        // MY.PDS.NAME, STEP-01, #TEMP
      case BATCH: return "-.@#$";      // labels and variables
      case REXX: return ".!?@#$";      // REXX symbols (A.B, X!Y)
      case XML: case HTML: return "-:."; // tag names (my-tag, ns:tag)
      case CSS: case PROPERTIES: case YAML: return "-"; // font-size, my-key
      case C: case JAVA: case JAVASCRIPT: case TYPESCRIPT: case JSON:
        return "$";                    // $name is one identifier in all of them
      case LATEX: return "\\-:@";      // \section, fig:1, \eqref{eq-1}, \@ifnextchar
      case SQL: return "#$";           // Oracle #TAB, HOST $ variables
      default: return "";              // \w only
    }
  }

  /** True when the character is part of a word of this language. */
  public static boolean isWordChar(char c, Language lang) {
    if (lang == null || lang == Language.NONE || lang == Language.AUTO) {
      return isRegexWord(c);           // Language Off: plain \w
    }
    if (Character.isLetterOrDigit(c) || c == '_') return true;
    return extras(lang).indexOf(c) >= 0;
  }

  /**
   * The word that contains the data column {@code col} of the line.
   *
   * @param text the line, without the prefix area
   * @param col  0-based column of the click
   * @param lang the language shown in the panel
   * @return {@code {start, end}} with {@code end} exclusive, or null when the
   *         column is not on a word (blank, punctuation, past the end)
   */
  public static int[] wordAt(String text, int col, Language lang) {
    if (text == null || col < 0 || col >= text.length()) return null;
    if (!isWordChar(text.charAt(col), lang)) return null;
    int start = col;
    int end = col + 1;
    while (start > 0 && isWordChar(text.charAt(start - 1), lang)) start--;
    while (end < text.length() && isWordChar(text.charAt(end), lang)) end++;
    // a run of punctuation only (a lone COBOL hyphen, JCL dot...) is not a word
    for (int i = start; i < end; i++) if (isRegexWord(text.charAt(i))) return new int[] { start, end };
    return null;
  }
}
