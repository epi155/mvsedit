package mvsedit.primary;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Filtro ridotto {@code INCLUDE(...)} / {@code OMIT(...)} del DFSORT, applicato
 * alle righe originali del range prima di {@code INREC} e dello ordinamento.
 *
 * <pre>
 * INCLUDE(condizione) / OMIT(condizione)
 * or      := and (OR and)*
 * and     := atom (AND atom)*
 * atom    := '(' or ')' | comparison
 * comparison := start,len,op,'literal'
 * op      := EQ | NE | LT | LE | GT | GE
 * </pre>
 *
 * <p>Le colonne sono 1-based sul record originale; i campi corti e le righe
 * corte vengono completati con spazi fino a {@code len}. Il confronto usa gli
 * stessi byte del <i>Charset Hex</i> di {@code SortKey}, quindi l'ordine e'
 * quello del mainframe come per i campi di ordinamento. Parole chiave e
 * operatori sono ignorati nei case; gli spazi fuori dai letterali sono ignorati.
 * Il letterale tra apici conserva spazi, virgole, parentesi e case; un apice si
 * scrive {@code ''} e la sua lunghezza deve essere uguale a {@code len}.
 * {@code AND} lega piu' stretto di {@code OR}; {@code NOT} non esiste.
 *
 * <p>Puro e headless-testabile: il parsing, la validazione delle colonne e la
 * compilazione dei letterali nel charset sono separati dalla valutazione.
 */
public final class RecordCondition {
  /** Modalita': INCLUDE tiene le righe vere, OMIT tiene quelle false. */
  public enum Mode { INCLUDE, OMIT }

  private enum Op { EQ, NE, LT, LE, GT, GE }

  /** Una comparazione parsata (colonne, operatore e letterale decodificato). */
  private static final class Def {
    final int start;
    final int len;
    final Op op;
    final String literal;

    Def(int start, int len, Op op, String literal) {
      this.start = start;
      this.len = len;
      this.op = op;
      this.literal = literal;
    }
  }

  /** Nodo dell'albero booleano; le foglie indicano l'indice in {@link #defs}. */
  private static abstract class Expr {
    abstract boolean eval(String text, Def[] defs, int[][] keys, Charset cs);
  }

  private static final class OrExpr extends Expr {
    final Expr left, right;

    OrExpr(Expr left, Expr right) {
      this.left = left;
      this.right = right;
    }

    @Override boolean eval(String text, Def[] defs, int[][] keys, Charset cs) {
      return left.eval(text, defs, keys, cs) || right.eval(text, defs, keys, cs);
    }
  }

  private static final class AndExpr extends Expr {
    final Expr left, right;

    AndExpr(Expr left, Expr right) {
      this.left = left;
      this.right = right;
    }

    @Override boolean eval(String text, Def[] defs, int[][] keys, Charset cs) {
      return left.eval(text, defs, keys, cs) && right.eval(text, defs, keys, cs);
    }
  }

  private static final class LeafExpr extends Expr {
    final int index;

    LeafExpr(int index) { this.index = index; }

    @Override boolean eval(String text, Def[] defs, int[][] keys, Charset cs) {
      Def d = defs[index];
      String s = text == null ? "" : text;
      int from = d.start - 1;
      String field;
      if (from >= s.length()) {
        field = " ".repeat(d.len);
      } else {
        int to = Math.min(from + d.len, s.length());
        field = s.substring(from, to);
        if (field.length() < d.len) field = field + " ".repeat(d.len - field.length());
      }
      int c = SortKey.compare(SortKey.encode(field, cs), keys[index]);
      switch (d.op) {
        case EQ: return c == 0;
        case NE: return c != 0;
        case LT: return c < 0;
        case LE: return c <= 0;
        case GT: return c > 0;
        case GE: return c >= 0;
        default: return false;
      }
    }
  }

  /** Modalita' dell'operando. */
  public final Mode mode;
  /** Errore di parsing, oppure null. */
  public final String error;
  private final Expr root;
  private final Def[] defs;

  private RecordCondition(Mode mode, Expr root, List<Def> defs, String error) {
    this.mode = mode;
    this.error = error;
    this.root = root;
    this.defs = defs == null ? new Def[0] : defs.toArray(new Def[0]);
  }

  private static RecordCondition fail(Mode mode, String error) {
    return new RecordCondition(mode, null, null, error);
  }

  /** Nome dell'operando ({@code INCLUDE} o {@code OMIT}). */
  public String token() { return mode == null ? "" : mode.name(); }

  /**
   * Parsa un operando {@code INCLUDE(...)} / {@code OMIT(...)}. I letterali
   * vengono preservati character per character.
   */
  public static RecordCondition parseOperand(String raw) {
    String shown = raw == null ? "" : raw.trim();
    String up = shown.toUpperCase(Locale.ROOT);
    Mode mode;
    if (up.startsWith("INCLUDE")) mode = Mode.INCLUDE;
    else if (up.startsWith("OMIT")) mode = Mode.OMIT;
    else return fail(null, "Invalid SORT condition operand '" + shown + "'");
    int p = mode.name().length();
    while (p < shown.length() && Character.isWhitespace(shown.charAt(p))) p++;
    if (p >= shown.length() || shown.charAt(p) != '(') {
      return fail(mode, "Invalid SORT " + mode + " operand '" + shown + "'");
    }
    p++;
    Parser parser = new Parser(shown, p, mode);
    Expr root = parser.parseOr();
    if (root == null) return fail(mode, parser.error);
    parser.skipWs();
    if (parser.pos >= shown.length() || shown.charAt(parser.pos) != ')') {
      return fail(mode, "Invalid SORT " + mode + " operand '" + shown
          + "': missing closing parenthesis");
    }
    parser.pos++;
    parser.skipWs();
    if (parser.pos != shown.length()) {
      return fail(mode, "Invalid SORT " + mode + " operand '" + shown + "'");
    }
    return new RecordCondition(mode, root, parser.defs, null);
  }

  /**
   * Valida le colonne sorgente contro la larghezza del record originale.
   *
   * @return messaggio di errore, oppure null quando tutte le colonne stanno nel
   *         record
   */
  public String sourceError(int recordWidth, String name) {
    String verb = name == null ? token() : name.toUpperCase(Locale.ROOT);
    for (Def d : defs) {
      long end = (long) d.start + d.len - 1L;
      if (end > recordWidth) {
        return "SORT " + verb + " field " + d.start + "," + d.len
            + " exceeds record length " + recordWidth;
      }
    }
    return null;
  }

  /** Compila i letterali nel charset dato una sola volta per comando. */
  public Compiled compile(Charset charset) {
    if (error != null) throw new IllegalStateException(error);
    int[][] keys = new int[defs.length][];
    for (int i = 0; i < defs.length; i++) {
      keys[i] = SortKey.encode(defs[i].literal, charset);
    }
    return new Compiled(mode, root, defs, keys, charset);
  }

  /** Condizione pronta per valutare molte righe nello stesso charset. */
  public static final class Compiled {
    private final Mode mode;
    private final Expr root;
    private final Def[] defs;
    private final int[][] keys;
    private final Charset charset;

    private Compiled(Mode mode, Expr root, Def[] defs, int[][] keys, Charset charset) {
      this.mode = mode;
      this.root = root;
      this.defs = defs;
      this.keys = keys;
      this.charset = charset;
    }

    /** True quando la riga sopravvive al filtro (INCLUDE vera, OMIT falsa). */
    public boolean keeps(String record) {
      boolean v = root.eval(record, defs, keys, charset);
      return mode == Mode.INCLUDE ? v : !v;
    }

    /** Valore della condizione scritta, senza l'effetto di INCLUDE/OMIT. */
    public boolean matches(String record) {
      return root.eval(record, defs, keys, charset);
    }
  }

  /** Parser ricorsivo discendente, quote-aware sui letterali. */
  private static final class Parser {
    final String s;
    final Mode mode;
    final List<Def> defs = new ArrayList<>();
    int pos;
    String error;

    Parser(String s, int pos, Mode mode) {
      this.s = s;
      this.pos = pos;
      this.mode = mode;
    }

    void skipWs() {
      while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
    }

    Expr parseOr() {
      Expr left = parseAnd();
      if (left == null) return null;
      while (true) {
        skipWs();
        if (!consumeKeyword("OR")) break;
        Expr right = parseAnd();
        if (right == null) return null;
        left = new OrExpr(left, right);
      }
      return left;
    }

    Expr parseAnd() {
      Expr left = parseAtom();
      if (left == null) return null;
      while (true) {
        skipWs();
        if (!consumeKeyword("AND")) break;
        Expr right = parseAtom();
        if (right == null) return null;
        left = new AndExpr(left, right);
      }
      return left;
    }

    Expr parseAtom() {
      skipWs();
      if (pos >= s.length()) {
        error = "SORT " + mode + ": missing condition";
        return null;
      }
      if (s.charAt(pos) == '(') {
        pos++;
        Expr n = parseOr();
        if (n == null) return null;
        skipWs();
        if (pos >= s.length() || s.charAt(pos) != ')') {
          error = "SORT " + mode + ": missing closing parenthesis";
          return null;
        }
        pos++;
        return n;
      }
      return parseComparison();
    }

    Expr parseComparison() {
      skipWs();
      long startL = parseNumber();
      if (startL < 0) return null;
      if (!expectChar(',')) return null;
      long lenL = parseNumber();
      if (lenL < 0) return null;
      if (!expectChar(',')) return null;
      skipWs();
      int opStart = pos;
      while (pos < s.length() && Character.isLetter(s.charAt(pos))) pos++;
      String opName = s.substring(opStart, pos).toUpperCase(Locale.ROOT);
      Op op;
      switch (opName) {
        case "EQ": op = Op.EQ; break;
        case "NE": op = Op.NE; break;
        case "LT": op = Op.LT; break;
        case "LE": op = Op.LE; break;
        case "GT": op = Op.GT; break;
        case "GE": op = Op.GE; break;
        default:
          error = "Invalid SORT " + mode + " operator '" + opName + "'";
          return null;
      }
      if (!expectChar(',')) return null;
      skipWs();
      if (pos >= s.length() || s.charAt(pos) != '\'') {
        error = "SORT " + mode + ": expected a quoted literal";
        return null;
      }
      pos++;
      StringBuilder lit = new StringBuilder();
      boolean closed = false;
      while (pos < s.length()) {
        char c = s.charAt(pos++);
        if (c == '\'') {
          if (pos < s.length() && s.charAt(pos) == '\'') {
            lit.append('\'');
            pos++;
          } else {
            closed = true;
            break;
          }
        } else {
          lit.append(c);
        }
      }
      if (!closed) {
        error = "SORT " + mode + ": unterminated literal";
        return null;
      }
      if (startL < 1 || startL > Integer.MAX_VALUE
          || lenL < 1 || lenL > Integer.MAX_VALUE
          || startL + lenL - 1L > Integer.MAX_VALUE) {
        error = "SORT " + mode + ": invalid columns " + startL + "," + lenL;
        return null;
      }
      if (lit.length() != lenL) {
        error = "SORT " + mode + ": literal length " + lit.length()
            + " does not match field length " + lenL;
        return null;
      }
      int index = defs.size();
      defs.add(new Def((int) startL, (int) lenL, op, lit.toString()));
      return new LeafExpr(index);
    }

    private long parseNumber() {
      skipWs();
      int begin = pos;
      while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
      if (pos == begin) {
        error = "SORT " + mode + ": expected a number";
        return -1;
      }
      String n = s.substring(begin, pos);
      try {
        return Long.parseLong(n);
      } catch (NumberFormatException e) {
        error = "SORT " + mode + ": number out of range " + n;
        return -1;
      }
    }

    private boolean expectChar(char c) {
      skipWs();
      if (pos >= s.length() || s.charAt(pos) != c) {
        error = "SORT " + mode + ": expected '" + c + "'";
        return false;
      }
      pos++;
      return true;
    }

    /** Riconosce una parola chiave rispettando il limite di parola. */
    private boolean consumeKeyword(String kw) {
      int end = pos + kw.length();
      if (end > s.length() || !s.regionMatches(true, pos, kw, 0, kw.length())) return false;
      if (end < s.length()) {
        char next = s.charAt(end);
        // Another letter (or an identifier character) means this is not the
        // keyword: ORDER is not OR + DER. A digit or '(' is the next atom
        // with the whitespace outside literals ignored.
        if (Character.isLetter(next) || next == '_') return false;
      }
      pos = end;
      return true;
    }
  }
}
