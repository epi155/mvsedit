package mvsedit.primary;

import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Parsed FIND/EXCLUDE/CHANGE operands, following the IBM ISPF syntax:
 *
 * <pre>
 * FIND  string [.labela .labelb] [NEXT|ALL|FIRST|LAST|PREV]
 *              [CHARS|PREFIX|SUFFIX|WORD] [X|NX] [start_col | left_col right_col]
 * CHANGE string1 string2 [same operands]
 * </pre>
 *
 * <b>Anything can come in any order</b>: a bare keyword (ALL, X, PREFIX…) is an
 * operand even when it sits where the string is expected, so the manual examples
 * {@code FIND ALL MIMIC} and {@code CHANGE ALL XYZ ABC} work. To search a keyword
 * as text, quote it: {@code FIND 'ALL'}. The first non-operand token becomes the
 * string (the second one string2 for CHANGE).
 *
 * String kinds: plain/delimited text (case-insensitive), {@code C'..'} exact,
 * {@code X'..'} bytes decoded with the Find charset, {@code P'..'} picture,
 * {@code R'..'}/{@code RC'..'} regular expression. Every kind accepts the type
 * letter before or after the quoted body ({@code 'ABC'C}, {@code '4142'X}).
 *
 * Pure data + validation, no Swing (headless-testable). The label range is kept
 * as names and resolved by the engine against the buffer.
 */
public class FindSpec {
  public enum Dir { NEXT, ALL, FIRST, LAST, PREV }
  public enum Match { CHARS, PREFIX, SUFFIX, WORD }
  public enum Kind { TEXT, CHAR, HEX, PICTURE, REGEX }

  /** Search string, decoded (hex pairs for X'...'); for P/R the raw pattern. */
  public String needle = "";
  /** How the string was typed, for messages. */
  public String display = "";
  /** Which string type was used. */
  public Kind kind = Kind.TEXT;
  /** Picture / regex pattern (inner text, without the type letter and quotes). */
  public String pattern = "";
  /** C'...' / X'...' / RC'...': exact, case-sensitive match. */
  public boolean caseSensitive = false;
  /** X'4142': the needle is the decoded byte string. */
  public boolean hex = false;
  /** EXCLUDE ALL with no search string: every line of the range matches. */
  public boolean matchAll = false;
  /** Range labels without the dot; ZFIRST/ZLAST mean start/end of data. */
  public String labela, labelb;
  public Dir dir = Dir.NEXT;
  public Match match = Match.CHARS;
  public boolean xonly, nxonly;
  /** Exact 1-based start column (-1 = anywhere), or window [leftCol, rightCol]. */
  public int startCol = -1, leftCol = 1, rightCol = -1;
  /** Validation error, or null when the operands are well formed. */
  public String error;
  /** Operand list with '*' already expanded: handed back for RFIND/RCHANGE. */
  public List<String> resolvedArgs = List.of();

  /**
   * Regex compilata per questo comando (cache pigra): una scansione FIND R'..'
   * su N righe non deve compilare la stessa espressione N volte (prima
   * {@link RegexMatcher#lengthAt} la ricompilava a ogni riga e a ogni match).
   */
  private transient Pattern regexCompiled;
  private transient boolean regexCompiledSet;

  /** A fixed-length kind (everything but a regex) knows the match length up front. */
  public boolean isFixed() { return kind != Kind.REGEX; }
  /** Regular expression string: the match length depends on the hit. */
  public boolean isRegex() { return kind == Kind.REGEX; }
  /** Fixed match length, or -1 for a regex (length depends on the hit). */
  public int fixedLength() { return kind == Kind.REGEX ? -1 : needle.length(); }

  /**
   * Espressione compilata (una sola volta per spec), oppure null se non
   * compila. La cache vive quanto il comando: una nuova FIND/RFIND riparte da
   * una spec nuova.
   */
  public Pattern regexPattern() {
    if (!regexCompiledSet) {
      regexCompiledSet = true;
      try {
        regexCompiled = Pattern.compile(pattern, caseSensitive ? 0
            : (Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
      } catch (PatternSyntaxException e) {
        regexCompiled = null;
      }
    }
    return regexCompiled;
  }

  /** Token classification result: string slots, operands and their positions. */
  public static final class Toks {
    public final List<String> all = new ArrayList<>();
    public final List<String> strings = new ArrayList<>();
    public final List<String> operands = new ArrayList<>();
    public final List<Integer> stringIdx = new ArrayList<>();
    public boolean allKeyword;
    public String error;
  }

  public static FindSpec parse(List<String> args) {
    return parse(args, StandardCharsets.ISO_8859_1, null);
  }

  /** Same, decoding X'..' with the given charset (Settings > Charset Hex). */
  public static FindSpec parse(List<String> args, Charset cs) {
    return parse(args, cs, null);
  }

  /** Same, resolving a bare {@code *} to the last search string (may be null). */
  public static FindSpec parse(List<String> args, Charset cs, String last1) {
    FindSpec s = new FindSpec();
    Toks t = classify(args, 1, "FIND");
    if (t.error != null) { s.error = t.error; return s; }
    String se = applyStars(t, last1, null);
    if (se != null) { s.error = se; return s; }
    s.resolvedArgs = resolve(t);
    if (t.strings.isEmpty()) { s.error = "Nothing to find"; return s; }
    readNeedle(s, t.strings.get(0), cs);
    if (s.error != null) return s;
    operands(s, t.operands);
    if (s.error == null && s.needle.isEmpty()) s.error = "Nothing to find";
    return s;
  }

  /**
   * EXCLUDE takes <b>no search string</b> when the ALL operand is present
   * (z/OS ISPF: "Unlike FIND and CHANGE, it does not require a search string if
   * you use the ALL operand"). Without a string and without ALL the command
   * needs one, exactly like FIND.
   */
  public static FindSpec parseExclude(List<String> args, Charset cs) {
    return parseExclude(args, cs, null);
  }

  public static FindSpec parseExclude(List<String> args, Charset cs, String last1) {
    FindSpec s = new FindSpec();
    Toks t = classify(args, 1, "EXCLUDE");
    if (t.error != null) { s.error = t.error; return s; }
    if (t.strings.isEmpty() && t.allKeyword) {
      s.matchAll = true;
      s.dir = Dir.ALL;
      s.display = "ALL";
      s.resolvedArgs = resolve(t);
      operands(s, t.operands);
      if (s.error == null && (s.startCol >= 1 || s.rightCol >= 1))
        s.error = "EXCLUDE ALL takes no column operands";
      return s;
    }
    String se = applyStars(t, last1, null);
    if (se != null) { s.error = se; return s; }
    s.resolvedArgs = resolve(t);
    if (t.strings.isEmpty()) { s.error = "Nothing to find"; return s; }
    readNeedle(s, t.strings.get(0), cs);
    if (s.error != null) return s;
    operands(s, t.operands);
    if (s.error == null && s.needle.isEmpty()) s.error = "Nothing to find";
    return s;
  }

  /**
   * Splits the tokens into string slots and operands. A bare keyword, a label
   * (.x), a column number or a comma pair (1,72) is always an operand; a quoted
   * or type-prefixed token is always a string. A plain token fills the next
   * string slot, or is reported as an invalid operand when the slots are full.
   */
  public static Toks classify(List<String> args, int maxStrings, String verb) {
    Toks t = new Toks();
    if (args == null) return t;
    for (String tok : args) {
      if (tok == null || tok.isEmpty()) continue;
      int idx = t.all.size();
      t.all.add(tok);
      String up = tok.toUpperCase(Locale.ROOT);
      if (isStringToken(tok)) {
        if (t.strings.size() >= maxStrings) { t.error = "Invalid " + verb + " operand '" + tok + "'"; return t; }
        t.strings.add(tok); t.stringIdx.add(idx); continue;
      }
      if (tok.charAt(0) == '.') { t.operands.add(tok); continue; }
      if (isKeyword(up)) { if (up.equals("ALL")) t.allKeyword = true; t.operands.add(tok); continue; }
      if (tok.matches("\\d+,\\d+")) { t.operands.add(tok); continue; }
      if (tok.matches("\\d+")) {
        if (t.strings.size() < maxStrings) { t.strings.add(tok); t.stringIdx.add(idx); }
        else t.operands.add(tok);
        continue;
      }
      if (t.strings.size() < maxStrings) { t.strings.add(tok); t.stringIdx.add(idx); }
      else { t.error = "Invalid " + verb + " operand '" + tok + "'"; return t; }
    }
    return t;
  }

  /** '*' placeholders become the previous search (slot 1) / replacement (slot 2). */
  static String applyStars(Toks t, String last1, String last2) {
    for (int k = 0; k < t.strings.size(); k++) {
      if ("*".equals(t.strings.get(k))) {
        String rep = k == 0 ? last1 : last2;
        if (rep == null) return k == 0 ? "No previous search string" : "No previous replacement string";
        t.strings.set(k, rep);
      }
    }
    return null;
  }

  /** Operand list (string slots in place) with '*' expanded, for repeats. */
  static List<String> resolve(Toks t) {
    List<String> out = new ArrayList<>(t.all);
    for (int k = 0; k < t.stringIdx.size(); k++) out.set(t.stringIdx.get(k), t.strings.get(k));
    return out;
  }

  static boolean isStringToken(String tok) {
    char c0 = tok.charAt(0);
    if (c0 == '\'' || c0 == '"') return true;
    int q = firstQuote(tok);
    if (q <= 0) return false;
    return isType(tok.substring(0, q).toUpperCase(Locale.ROOT));
  }

  static boolean isType(String t) {
    return t.equals("C") || t.equals("X") || t.equals("P") || t.equals("R") || t.equals("RC");
  }

  static boolean isKeyword(String up) {
    switch (up) {
      case "NEXT": case "ALL": case "FIRST": case "LAST": case "PREV":
      case "CHARS": case "PREFIX": case "SUFFIX": case "WORD":
      case "PRE": case "SUF": case "CHAR":
      case "X": case "NX":
        return true;
      default:
        return false;
    }
  }

  static int firstQuote(String tok) {
    for (int i = 0; i < tok.length(); i++) {
      char c = tok.charAt(i);
      if (c == '\'' || c == '"') return i;
    }
    return -1;
  }

  /** Labels, scope/match words, X/NX and column operands (everything but the strings). */
  private static void operands(FindSpec s, List<String> args) {
    List<Integer> cols = new ArrayList<>();
    for (int k = 0; k < args.size() && s.error == null; k++) {
      String t = args.get(k);
      if (t.isEmpty()) continue;
      if (t.charAt(0) == '.') { readLabel(s, t); continue; }
      String u = t.toUpperCase(Locale.ROOT);
      if (u.equals("NEXT")) s.dir = Dir.NEXT;
      else if (u.equals("ALL")) s.dir = Dir.ALL;
      else if (u.equals("FIRST")) s.dir = Dir.FIRST;
      else if (u.equals("LAST")) s.dir = Dir.LAST;
      else if (u.equals("PREV")) s.dir = Dir.PREV;
      else if (u.equals("CHARS") || u.equals("CHAR")) s.match = Match.CHARS;
      else if (u.equals("PREFIX") || u.equals("PRE")) s.match = Match.PREFIX;
      else if (u.equals("SUFFIX") || u.equals("SUF")) s.match = Match.SUFFIX;
      else if (u.equals("WORD")) s.match = Match.WORD;
      else if (u.equals("X")) s.xonly = true;
      else if (u.equals("NX")) s.nxonly = true;
      else if (t.matches("\\d+,\\d+")) {
        String[] cp = t.split(",");
        int a = Integer.parseInt(cp[0]), b = Integer.parseInt(cp[1]);
        if (a == 0 || b == 0) { s.error = "Invalid column '0'"; return; }
        cols.add(a); cols.add(b);
      } else if (t.matches("\\d+")) {
        try {
          int v = Integer.parseInt(t);
          if (v == 0) { s.error = "Invalid column '0'"; return; }
          cols.add(v);
        } catch (NumberFormatException e) { s.error = "Invalid column '" + t + "'"; return; }
      } else { s.error = "Invalid FIND operand '" + t + "'"; return; }
    }
    if (s.xonly && s.nxonly) { s.error = "X and NX cannot be combined"; return; }
    if (cols.size() > 2) { s.error = "FIND takes at most two column operands"; return; }
    if (cols.size() == 1) s.startCol = cols.get(0);
    else if (cols.size() == 2) {
      s.leftCol = cols.get(0); s.rightCol = cols.get(1);
      if (s.leftCol > s.rightCol) { s.error = "Invalid column range " + s.leftCol + " " + s.rightCol; }
    }
  }

  /**
   * String operand. The type letter may precede or follow the quoted body:
   * C'..'/'..'C exact, X'..'/'..'X bytes (decoded with the Find charset),
   * P'..'/'..'P picture, R'..'/'..'R regex, RC'..'/..'RC case-sensitive regex.
   * X'..' holds raw <b>bytes</b>: X'40' is a space in IBM037 and '@' in
   * ISO-8859-1. Bytes that do not exist in that charset are reported as an
   * error instead of being guessed. Package-private: ChangeSpec decodes string2
   * the same way.
   */
  static void readNeedle(FindSpec s, String tok, Charset cs) {
    s.regexCompiledSet = false; // la stringa sta per cambiare: la cache non vale piu'
    s.regexCompiled = null;
    s.display = tok;
    int q = firstQuote(tok);
    if (q < 0) { s.needle = tok; s.kind = Kind.TEXT; return; }
    char quote = tok.charAt(q);
    String prefix = tok.substring(0, q).toUpperCase(Locale.ROOT);
    int close = tok.indexOf(quote, q + 1);
    if (close < 0) { s.error = "Invalid string '" + tok + "'"; s.needle = tok; return; }
    String inner = tok.substring(q + 1, close);
    String suffix = tok.substring(close + 1).toUpperCase(Locale.ROOT);
    if (!prefix.isEmpty() && !suffix.isEmpty()) { s.error = "Invalid string '" + tok + "'"; s.needle = inner; return; }
    String type = prefix.isEmpty() ? suffix : prefix;
    if (!type.isEmpty() && !isType(type)) { s.error = "Invalid string '" + tok + "'"; s.needle = inner; return; }
    switch (type) {
      case "":
        s.needle = inner; s.kind = Kind.TEXT; break;
      case "C":
        s.needle = inner; s.caseSensitive = true; s.kind = Kind.CHAR; break;
      case "X":
        decodeHex(s, tok, inner, cs); break;
      case "P":
        s.pattern = inner; s.needle = inner; s.kind = Kind.PICTURE; break;
      case "R":
      case "RC":
        s.pattern = inner; s.needle = inner; s.kind = Kind.REGEX;
        s.caseSensitive = type.equals("RC");
        if (s.regexPattern() == null)
          s.error = "Invalid regular expression '" + inner + "'";
        break;
      default:
        s.error = "Invalid string '" + tok + "'"; s.needle = inner;
    }
  }

  private static void decodeHex(FindSpec s, String tok, String inner, Charset cs) {
    String hex = inner.replace(" ", "");
    if (hex.isEmpty() || hex.length() % 2 != 0 || !hex.matches("[0-9A-Fa-f]+")) {
      s.error = "Invalid hex string '" + tok + "'"; s.needle = inner; return;
    }
    byte[] bytes = new byte[hex.length() / 2];
    for (int i = 0; i < bytes.length; i++)
      bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
    Charset use = cs == null ? StandardCharsets.ISO_8859_1 : cs;
    try {
      s.needle = use.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
    } catch (CharacterCodingException e) {
      s.error = "Invalid hex string '" + tok + "' in " + use.name();
      s.needle = new String(bytes, StandardCharsets.ISO_8859_1);
    }
    s.caseSensitive = true; s.hex = true; s.kind = Kind.HEX;
  }

  private static void readLabel(FindSpec s, String t) {
    String lab = t.substring(1).trim().toUpperCase(Locale.ROOT);
    if (lab.isEmpty()) { s.error = "Invalid label '.'"; return; }
    if (s.labela == null) s.labela = lab;
    else if (s.labelb == null) s.labelb = lab;
    else s.error = "FIND takes at most two labels";
  }

  /** True when the match at idx (0-based) satisfies the word rule. */
  public boolean wordOk(String hay, int idx) { return wordOk(hay, idx, needle.length()); }

  /** Same, with the actual match length (regex matches vary). */
  public boolean wordOk(String hay, int idx, int n) {
    boolean left = idx == 0 || !Character.isLetterOrDigit(hay.charAt(idx - 1));
    boolean right = idx + n >= hay.length() || !Character.isLetterOrDigit(hay.charAt(idx + n));
    switch (match) {
      case PREFIX: return left;
      case SUFFIX: return right;
      case WORD:   return left && right;
      default:     return true;
    }
  }
}
