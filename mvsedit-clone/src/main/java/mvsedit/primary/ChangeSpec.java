package mvsedit.primary;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Parsed CHANGE operands, following the IBM ISPF syntax:
 *
 * <pre>
 * CHANGE string1 string2 [.labela .labelb] [NEXT|ALL|FIRST|LAST|PREV]
 *                         [CHARS|PREFIX|SUFFIX|WORD] [X|NX]
 *                         [start_col | left_col right_col]
 * </pre>
 *
 * Both strings may appear before or after the operands (the manual examples
 * {@code CHANGE ALL XYZ ABC} and {@code c all mimic willy} work). string1 plus
 * every option go through {@link FindSpec}, so the whole FIND rule set is
 * inherited (labels, columns/BOUNDS, word rules, X/NX, picture and regex).
 * string2 accepts the same string types except a regular expression; a picture
 * string2 (=, &gt;, &lt;) must be as long as string1 and builds the replacement
 * from the matched text. {@code ''} deletes the match.
 *
 * <p>When string1 is a {@code R'..'}/{@code RC'..'} regular expression, a
 * text/char string2 may reference capture groups as {@code $1}..{@code $n}
 * ({@code $0} = whole match, {@code $$} = literal {@code $}); the references
 * are validated here against the pattern, so a typo is an error before any
 * row is touched. See {@link RegexTemplate}.
 *
 * Pure data + validation, no Swing (headless-testable).
 */
public class ChangeSpec {
  /** Operands handed to FindSpec: string1 first, then every option (string2 removed). */
  public final List<String> findArgs;
  /** Search side: string, range, direction, word rule, columns, X/NX. */
  public final FindSpec find;
  /** Replacement text (decoded, may be empty); for a picture string2, its pattern. */
  public final String to;
  /** How string2 was typed, for messages. */
  public final String toDisplay;
  /** string2 was P'..': {@code = / > / <} build the replacement from the matched text. */
  public final boolean toPicture;
  /** Picture replacement pattern when {@link #toPicture} is true. */
  public final String toPattern;
  /**
   * string2 e' un template con riferimenti {@code $n}: va espanso con i gruppi
   * del match. Vale solo con una string1 regex e una string2 testo/C'..';
   * altrimenti resta testo letterale come sempre.
   */
  public final boolean toGroups;
  /** Validation error, or null when the operands are well formed. */
  public final String error;
  /** Full operand list with '*' expanded, kept for RFIND/RCHANGE repeats. */
  public final List<String> resolvedArgs;

  private ChangeSpec(List<String> findArgs, FindSpec find, String to, String toDisplay,
                     boolean toPicture, String toPattern, boolean toGroups, String error,
                     List<String> resolvedArgs) {
    this.findArgs = findArgs;
    this.find = find;
    this.to = to;
    this.toDisplay = toDisplay;
    this.toPicture = toPicture;
    this.toPattern = toPattern;
    this.toGroups = toGroups;
    this.error = error;
    this.resolvedArgs = resolvedArgs;
  }

  /** Operands that follow the verb; X'..' decoded with ISO-8859-1 (the Find default). */
  public static ChangeSpec parse(List<String> args) {
    return parse(args, StandardCharsets.ISO_8859_1, null, null);
  }

  /** Same, decoding X'..' with the given charset (Settings > Charset Hex). */
  public static ChangeSpec parse(List<String> args, Charset cs) {
    return parse(args, cs, null, null);
  }

  /** Same, resolving '*' to the last search / last replacement strings. */
  public static ChangeSpec parse(List<String> args, Charset cs, String last1, String last2) {
    FindSpec.Toks t = FindSpec.classify(args, 2, "CHANGE");
    String err = t.error;
    if (err == null) {
      String se = FindSpec.applyStars(t, last1, last2);
      if (se != null) err = se;
    }
    if (err == null && t.strings.size() < 2) err = "CHANGE needs string1 and string2";

    List<String> fa = new ArrayList<>();
    if (!t.strings.isEmpty()) fa.add(t.strings.get(0));
    fa.addAll(t.operands);
    FindSpec f = FindSpec.parse(fa, cs);
    if (err == null) {
      if ("Nothing to find".equals(f.error)) err = "Nothing to change";
      else if (f.error != null) err = f.error.replace("FIND", "CHANGE");
    }

    String to = "", toDisplay = "", toPattern = "";
    boolean toPicture = false, toGroups = false;
    if (t.strings.size() >= 2) {
      FindSpec r = new FindSpec();
      FindSpec.readNeedle(r, t.strings.get(1), cs);
      toDisplay = r.display;
      to = r.kind == FindSpec.Kind.PICTURE ? r.pattern : r.needle;
      toPicture = r.kind == FindSpec.Kind.PICTURE;
      toPattern = r.pattern;
      if (err == null) {
        if (r.error != null) err = r.error;
        else if (r.kind == FindSpec.Kind.REGEX) err = "Regular expressions cannot be used for string2";
        else if (toPicture) {
          if (!f.isFixed()) err = "Picture string2 needs a fixed-length string1";
          else if (toPattern.length() != f.needle.length())
            err = "Picture string2 length must equal string1 length";
        } else if (f.isRegex() && (r.kind == FindSpec.Kind.TEXT || r.kind == FindSpec.Kind.CHAR)) {
          java.util.regex.Pattern p = f.regexPattern();
          if (p != null) {
            String ge = RegexTemplate.error(to, p.matcher("").groupCount());
            if (ge != null) err = ge;
            else toGroups = RegexTemplate.hasRefs(to);
          }
        }
      }
    }

    return new ChangeSpec(List.copyOf(fa), f, to, toDisplay, toPicture, toPattern, toGroups,
        err, List.copyOf(FindSpec.resolve(t)));
  }

  /** ALL replaces every occurrence in the range in one pass. */
  public boolean isAll() { return find.dir == FindSpec.Dir.ALL; }
}
