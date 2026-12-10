package mvsedit.prefix;

/**
 * Parses prefix-area content, e.g. "C3", "CC", ">>", "A", "B2", "X", "I5", "D",
 * "COLS", "HX3", "HXX", "UC3", "UCC", "LCLC".
 * Result: op (uppercased base) + count + isBlock (doubled form).
 */
public class PrefixParser {
  public static class Parsed {
    public String op = "";
    public int count = 0;      // 0 = none given (default 1 where applicable)
    public boolean block = false;
    public boolean valid = false;
    public String name = "";   // LABELDEF (.name) label text
    public boolean hasCount;   // trailing digits were typed (I1 is explicit, I is not)
  }

  public static Parsed parse(String raw) {
    Parsed p = new Parsed();
    if (raw == null) return p;
    String s = raw.trim().toUpperCase();
    if (s.isEmpty()) return p;
    // label definition (.name): bookmark, not a command
    if (s.startsWith(".")) {
      String name = s.substring(1);
      if (name.matches("[A-Z][A-Z0-9_]*")) { p.op = "LABELDEF"; p.name = name; p.valid = true; }
      return p;
    }
    // split trailing digits
    int i = s.length();
    while (i > 0 && Character.isDigit(s.charAt(i - 1))) i--;
    String head = s.substring(0, i);
    String tail = s.substring(i);
    if (head.isEmpty()) return p;
    // block form: doubled char, e.g. CC MM RR DD XX SS OO << >> (( )) // \\
    if (head.length() == 2 && head.charAt(0) == head.charAt(1)) {
      char c = head.charAt(0);
      if ("CMRDXSO<>()\\/".indexOf(c) >= 0 || head.equals("OO") || head.equals("SS")) {
        p.block = true; p.op = String.valueOf(c) + c;
        if (head.equals("OO")) p.op = "OO";
        if (head.equals("SS")) p.op = "SS";
        if (head.equals("<<") || head.equals(">>") || head.equals("//") || head.equals("\\\\")
            || head.equals("((") || head.equals("))")) p.op = head;
        p.valid = true;
      } else return p;
    } else if (head.length() == 1) {
      char c = head.charAt(0);
      if ("CDMRA BSXFLUC OITE<>()".replace(" ", "").indexOf(c) >= 0) {
        p.op = String.valueOf(c);
        p.valid = true;
      } else if (head.equals(":")) { p.op = ":"; p.valid = true; }
      else return p;
    } else {
      // multi-letter: COLS MASK TABS/TAB BNDS/BOUNDS TE TF TS UC LC UCC/UCUC
      // LCC/LCLC HX HXX
      if (head.equals("COLS") || head.equals("MASK") || head.equals("TABS")
          || head.equals("TAB")
          || isBounds(head)
          || head.equals("TE") || head.equals("TF") || head.equals("TS")
          || head.equals("UC") || head.equals("LC")
          || head.equals("UCC") || head.equals("UCUC")
          || head.equals("LCC") || head.equals("LCLC")
          || head.equals("HX") || head.equals("HXX")) {
        p.op = isBounds(head) ? "BOUNDS" : head.equals("TAB") ? "TABS" : head;
        // the block forms have two spellings each (IBM: LCC or LCLC, UCC or
        // UCUC on both the first and the last line of the block)
        if (head.equals("UCUC")) { p.op = "UCC"; p.block = true; }
        if (head.equals("LCLC")) { p.op = "LCC"; p.block = true; }
        if (head.equals("UCC") || head.equals("LCC")) p.block = true;
        p.valid = true;
      } else return p;
    }
    if (!tail.isEmpty()) {
      try { p.count = Integer.parseInt(tail); p.hasCount = true; } catch (NumberFormatException e) { p.valid = false; }
    }
    return p;
  }

  /**
   * The BOUNDS line command and its ISPF abbreviations (BOUNDS, BOUND, BNDS,
   * BND, BOU): they all mean the same thing, the boundary definition line.
   */
  static boolean isBounds(String head) {
    return head.equals("BOUNDS") || head.equals("BOUND") || head.equals("BNDS")
        || head.equals("BND") || head.equals("BOU");
  }
}
