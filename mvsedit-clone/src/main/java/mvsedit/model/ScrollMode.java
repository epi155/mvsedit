package mvsedit.model;

/** Scroll amount selector (field Scroll ===>). */
public class ScrollMode {
  public enum Kind { CSR, PAGE, HALF, DATA, MAX, FIXED }
  private Kind kind = Kind.CSR;
  private int fixed = 1;

  public Kind getKind() { return kind; }
  public int getFixed() { return fixed; }

  public static ScrollMode parse(String s) {
    try {
      return parseStrict(s);
    } catch (IllegalArgumentException e) {
      return new ScrollMode(); // lenient legacy: garbage means CSR
    }
  }

  /**
   * Strict parse: full names, unique prefixes (P/PAG, C/CS, H/HAL, D/DAT,
   * M/MA), legacy aliases ("", CRS, CURSOR) and positive integers.
   * Anything else throws IllegalArgumentException (invalid partials error out).
   */
  public static ScrollMode parseStrict(String s) {
    ScrollMode m = new ScrollMode();
    if (s == null) throw new IllegalArgumentException("Invalid scroll amount");
    s = s.trim().toUpperCase();
    if (s.isEmpty() || s.equals("CRS") || s.equals("CURS") || s.equals("CURSO")
        || s.equals("CURSOR")) { m.kind = Kind.CSR; return m; }
    Kind found = null;
    for (Kind k : new Kind[] {Kind.CSR, Kind.PAGE, Kind.HALF, Kind.DATA, Kind.MAX}) {
      if (k.name().startsWith(s)) {
        if (found != null) throw new IllegalArgumentException("Invalid scroll amount '" + s + "'");
        found = k;
      }
    }
    if (found != null) { m.kind = found; return m; }
    try {
      m.fixed = Integer.parseInt(s);
      if (m.fixed < 1) m.fixed = 1;
      m.kind = Kind.FIXED;
      return m;
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("Invalid scroll amount '" + s + "'");
    }
  }

  /**
   * Canonical full value of a valid (also partial) scroll text, or {@code null}
   * when the text cannot be parsed. Used to complete P/H/C/... when the field
   * is confirmed (Enter, PF key or focus loss).
   */
  public static String complete(String s) {
    try { return parseStrict(s).toString(); }
    catch (IllegalArgumentException e) { return null; }
  }

  @Override public String toString() {
    switch (kind) {
      case CSR: return "CSR";
      case PAGE: return "PAGE";
      case HALF: return "HALF";
      case DATA: return "DATA";
      case MAX: return "MAX";
      default: return String.valueOf(fixed);
    }
  }
}
