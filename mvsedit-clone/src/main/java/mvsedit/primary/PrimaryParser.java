package mvsedit.primary;

import java.util.ArrayList;
import java.util.List;

/** Tokenizes primary command line, honouring quoted strings. */
public class PrimaryParser {
  public static class Cmd {
    public String verb = "";
    public List<String> args = new ArrayList<>();
    public String raw = "";
  }

  public static Cmd parse(String line) {
    Cmd c = new Cmd();
    c.raw = line == null ? "" : line.trim();
    if (c.raw.isEmpty()) return c;
    List<String> toks = split(c.raw);
    if (toks.isEmpty()) return c;
    c.verb = toks.get(0).toUpperCase();
    // '=' repeats last command (handled by controller)
    c.args = toks.subList(1, toks.size());
    return c;
  }

  /**
   * Splits a command line into the primary commands of a {@code ;} sequence
   * (clone extension). A semicolon inside a quoted operand ({@code FIND 'A;B'},
   * a quoted path) belongs to the operand and never separates commands. Empty
   * segments are dropped, so a trailing or doubled semicolon is not an error.
   *
   * @return the trimmed, non-empty commands in the order they were typed
   */
  public static List<String> splitCommands(String line) {
    List<String> out = new ArrayList<>();
    if (line == null) return out;
    StringBuilder cur = new StringBuilder();
    boolean inQ = false;
    char q = 0;
    for (int i = 0; i < line.length(); i++) {
      char ch = line.charAt(i);
      if (inQ) {
        cur.append(ch);
        if (ch == q) inQ = false;
      } else if (ch == '\'' || ch == '"') {
        inQ = true;
        q = ch;
        cur.append(ch);
      } else if (ch == ';') {
        addCommand(out, cur);
        cur.setLength(0);
      } else {
        cur.append(ch);
      }
    }
    addCommand(out, cur);
    return out;
  }

  private static void addCommand(List<String> out, StringBuilder cur) {
    String s = cur.toString().trim();
    if (!s.isEmpty()) out.add(s);
  }

  static List<String> split(String s) {
    List<String> out = new ArrayList<>();
    StringBuilder cur = new StringBuilder();
    boolean inQ = false;
    char q = 0;
    for (int i = 0; i < s.length(); i++) {
      char ch = s.charAt(i);
      if (inQ) {
        cur.append(ch);
        // the closing quote ends the quoted body but not the token: a type
        // suffix may follow with no blank ('ABC'C, '4142'X, '='P)
        if (ch == q) inQ = false;
      } else if (ch == '\'' || ch == '"') { inQ = true; q = ch; cur.append(ch); }
      else if (Character.isWhitespace(ch)) { if (cur.length() > 0) { out.add(cur.toString()); cur.setLength(0); } }
      else cur.append(ch);
    }
    if (cur.length() > 0) out.add(cur.toString());
    return out;
  }

  public static String unquote(String s) {
    if (s != null && s.length() >= 2 && ((s.startsWith("'") && s.endsWith("'")) || (s.startsWith("\"") && s.endsWith("\""))))
      return s.substring(1, s.length() - 1);
    return s;
  }
}
