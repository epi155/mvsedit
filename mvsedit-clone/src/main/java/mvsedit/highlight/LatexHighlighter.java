package mvsedit.highlight;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * LaTeX (solo JDK, come gli altri lexer): comandi, ambienti, commenti,
 * matematica, verbatim e numeri.
 *
 * <ul>
 *   <li>commento: da {@code %} a fine riga; {@code \%} e' un comando, non un
 *       commento;</li>
 *   <li>comando: {@code \section}, {@code \frac}, {@code \\}, {@code \%}...
 *       (parola chiave);</li>
 *   <li>ambiente: in {@code \begin{nome}}/{@code \end{nome}} il nome e' una
 *       sezione, le graffe un attributo;</li>
 *   <li>matematica: {@code $...$}, {@code $$...$$}, {@code \(...\)},
 *       {@code \[...\]} e gli ambienti {@code equation}/{@code align}/...,
 *       colorata come variabile; il display puo' continuare sulle righe
 *       seguenti (stato in {@link BlockState#mathMode});</li>
 *   <li>testo alla lettera: il corpo di {@code \verb|...|} e degli ambienti
 *       {@code verbatim}/{@code lstlisting}/{@code minted} (stringa), che puo'
 *       durare piu' righe ({@link BlockState#inVerbatim}) e dentro il quale
 *       {@code %} e le barre non sono sintassi;</li>
 *   <li>graffe, quadre, {@code &} di allineamento: attributo; numeri: numero.</li>
 * </ul>
 *
 * <p>Nessuna libreria esterna: un solo passaggio sulla riga, con lo stato
 * portato da {@link BlockState} per i costrutti che attraversano le righe.
 */
public class LatexHighlighter extends AbstractHighlighter {

  /** Ambienti il cui corpo e' matematica ({@code equation*} compreso). */
  static final Set<String> MATH_ENVS = words("EQUATION", "ALIGN", "GATHER", "MULTLINE",
      "EQNARRAY", "DISPLAYMATH", "MATH", "ALIGNAT", "FLALIGN", "SPLIT", "CASES");

  /** Ambienti il cui corpo e' testo alla lettera. */
  static final Set<String> VERB_ENVS = words("VERBATIM", "LSTLISTING", "MINTED", "COMMENT");

  @Override public List<Token> tokens(String line, BlockState state) {
    List<Token> spans = new ArrayList<>();
    if (line == null || line.isEmpty()) return spans;
    BlockState st = state == null ? new BlockState() : state;
    int n = line.length();
    int i = 0;

    if (st.inVerbatim) { // corpo cominciato in una riga sopra
      int end = line.indexOf("\\end{");
      if (end < 0) {
        spans.add(new Token(0, n, TokenKind.STRING));
        return spans;
      }
      if (end > 0) spans.add(new Token(0, end, TokenKind.STRING));
      st.inVerbatim = false;
      i = end; // il \end{...} lo legge il ciclo principale
    }

    while (i < n) {
      if (st.mathMode != 0) { // matematica di display aperta sopra
        i = math(line, i, spans, st);
        continue;
      }
      char c = line.charAt(i);
      if (c == '%') {
        spans.add(new Token(i, n - i, TokenKind.COMMENT));
        break;
      }
      if (c == '\\') { i = command(line, i, spans, st); continue; }
      if (c == '$') { i = dollars(line, i, spans, st); continue; }
      if (c == '{' || c == '}' || c == '[' || c == ']' || c == '&') {
        spans.add(new Token(i, 1, TokenKind.ATTR));
        i++;
        continue;
      }
      if (Character.isDigit(c)) { i = number(line, i, spans); continue; }
      i++;
    }
    return fillGaps(line, spans);
  }

  /** Un comando a {@code i} ({@code line.charAt(i) == '\\'}). */
  private int command(String line, int i, List<Token> out, BlockState st) {
    int n = line.length();
    int j = i + 1;
    if (j >= n) { // barra a fine riga: non apre niente
      out.add(new Token(i, 1, TokenKind.KEYWORD));
      return n;
    }
    if (!Character.isLetter(line.charAt(j))) {
      char c = line.charAt(j);
      out.add(new Token(i, 2, TokenKind.KEYWORD)); // \% \{ \\ \& ...
      if (c == '[') { // \[ ... \] : matematica di display
        st.mathMode = 2;
        return math(line, j + 1, out, st);
      }
      if (c == '(') return inlineParen(line, j + 1, out); // \( ... \)
      return j + 1;
    }
    while (j < n && Character.isLetter(line.charAt(j))) j++;
    String cmd = line.substring(i + 1, j).toLowerCase(Locale.ROOT);
    if (j < n && line.charAt(j) == '*') { // \verb*
      cmd += "*";
      j++;
    }
    out.add(new Token(i, j - i, TokenKind.KEYWORD));
    switch (cmd) {
      case "begin":
      case "end":
        return environment(line, j, cmd.equals("begin"), out, st);
      case "verb":
      case "verb*":
        return verb(line, j, out);
      default:
        return j;
    }
  }

  /** {@code \begin{nome}} / {@code \end{nome}} subito dopo il comando. */
  private int environment(String line, int i, boolean begin, List<Token> out, BlockState st) {
    int n = line.length();
    int k = i;
    while (k < n && (line.charAt(k) == ' ' || line.charAt(k) == '\t')) k++;
    if (k >= n || line.charAt(k) != '{') return i;
    int close = line.indexOf('}', k + 1);
    if (close < 0) return i; // ambiente spezzato: resta un comando
    String env = line.substring(k + 1, close);
    out.add(new Token(k, 1, TokenKind.ATTR));
    if (close > k + 1) out.add(new Token(k + 1, close - k - 1, TokenKind.SECTION));
    out.add(new Token(close, 1, TokenKind.ATTR));
    int next = close + 1;
    if (begin && isVerb(env)) return verbatimBody(line, next, out, st);
    if (begin && isMath(env)) {
      st.mathMode = 3;
      return math(line, next, out, st);
    }
    return next;
  }

  /** Corpo di {@code \verb|...|}: tutto testo fino al delimitatore. */
  private int verb(String line, int i, List<Token> out) {
    int n = line.length();
    if (i >= n) return n;
    char delim = line.charAt(i);
    int close = line.indexOf(delim, i + 1);
    if (close < 0) { // delimitatore non chiuso: il resto e' testo
      out.add(new Token(i, n - i, TokenKind.STRING));
      return n;
    }
    if (close > i + 1) out.add(new Token(i + 1, close - i - 1, TokenKind.STRING));
    return close + 1;
  }

  /** Corpo di un ambiente verbatim: testo fino a {@code \end{...}}. */
  private int verbatimBody(String line, int i, List<Token> out, BlockState st) {
    int end = line.indexOf("\\end{", i);
    if (end < 0) {
      if (i < line.length()) out.add(new Token(i, line.length() - i, TokenKind.STRING));
      st.inVerbatim = true; // continua sulla riga dopo
      return line.length();
    }
    if (end > i) out.add(new Token(i, end - i, TokenKind.STRING));
    st.inVerbatim = false;
    return end;
  }

  /**
   * {@code $...$} (in linea) o {@code $$...$$} (display): il display senza
   * chiusura continua sulla riga seguente.
   */
  private int dollars(String line, int i, List<Token> out, BlockState st) {
    int n = line.length();
    boolean display = i + 1 < n && line.charAt(i + 1) == '$';
    int open = display ? 2 : 1;
    out.add(new Token(i, open, TokenKind.KEYWORD));
    int from = i + open;
    for (int k = from; k < n; k++) {
      char c = line.charAt(k);
      if (c == '%') break; // il commento nasconde la chiusura
      if (c == '\\') { k++; continue; } // \$ non chiude
      if (display && c == '$' && k + 1 < n && line.charAt(k + 1) == '$') {
        if (k > from) out.add(new Token(from, k - from, TokenKind.VAR));
        out.add(new Token(k, 2, TokenKind.KEYWORD));
        return k + 2;
      }
      if (!display && c == '$') {
        if (k > from) out.add(new Token(from, k - from, TokenKind.VAR));
        out.add(new Token(k, 1, TokenKind.KEYWORD));
        return k + 1;
      }
    }
    if (n > from) out.add(new Token(from, n - from, TokenKind.VAR));
    if (display) st.mathMode = 1; // $$ non chiusa: continua sotto
    return n;
  }

  /**
   * Corpo della matematica di display gia' aperta ({@link BlockState#mathMode}):
   * variabile fino al delimitatore di chiusura. Il {@code %} resta un commento
   * e non chiude la matematica.
   */
  private int math(String line, int i, List<Token> out, BlockState st) {
    int n = line.length();
    int start = i;
    while (i < n) {
      char c = line.charAt(i);
      if (c == '%') {
        if (i > start) out.add(new Token(start, i - start, TokenKind.VAR));
        out.add(new Token(i, n - i, TokenKind.COMMENT));
        return n;
      }
      if (st.mathMode == 1 && c == '$' && i + 1 < n && line.charAt(i + 1) == '$') {
        if (i > start) out.add(new Token(start, i - start, TokenKind.VAR));
        out.add(new Token(i, 2, TokenKind.KEYWORD));
        st.mathMode = 0;
        return i + 2;
      }
      if (st.mathMode == 2 && c == '\\' && i + 1 < n && line.charAt(i + 1) == ']') {
        if (i > start) out.add(new Token(start, i - start, TokenKind.VAR));
        out.add(new Token(i, 2, TokenKind.KEYWORD));
        st.mathMode = 0;
        return i + 2;
      }
      if (st.mathMode == 3 && c == '\\' && line.startsWith("\\end{", i)) {
        if (i > start) out.add(new Token(start, i - start, TokenKind.VAR));
        st.mathMode = 0;
        return i; // \end{...} lo legge il ciclo principale
      }
      i++;
    }
    if (n > start) out.add(new Token(start, n - start, TokenKind.VAR));
    return n;
  }

  /** {@code \( ... \)} sulla stessa riga. */
  private int inlineParen(String line, int i, List<Token> out) {
    int n = line.length();
    int close = -1;
    for (int k = i; k + 1 < n; k++) {
      char c = line.charAt(k);
      if (c == '%') break;
      if (c == '\\') {
        if (line.charAt(k + 1) == ')') {
          close = k;
          break;
        }
        k++; // comando dentro la matematica: si salta
        while (k + 1 < n && Character.isLetter(line.charAt(k + 1))) k++;
      }
    }
    if (close < 0) { // non chiusa: il resto della riga e' matematica
      if (i < n) out.add(new Token(i, n - i, TokenKind.VAR));
      return n;
    }
    if (close > i) out.add(new Token(i, close - i, TokenKind.VAR));
    out.add(new Token(close, 2, TokenKind.KEYWORD));
    return close + 2;
  }

  private static boolean isVerb(String env) { return VERB_ENVS.contains(baseEnv(env)); }

  private static boolean isMath(String env) { return MATH_ENVS.contains(baseEnv(env)); }

  /** {@code equation*} vale {@code EQUATION}: la stella non cambia il corpo. */
  private static String baseEnv(String env) {
    String u = env.toUpperCase(Locale.ROOT);
    return u.endsWith("*") ? u.substring(0, u.length() - 1) : u;
  }
}
