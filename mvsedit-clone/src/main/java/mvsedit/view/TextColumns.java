package mvsedit.view;

/**
 * Conversione tra le colonne del file (indici {@code char} della
 * {@link String}, la base del modello) e le colonne di visualizzazione (un
 * <b>code point</b> per cella).
 *
 * <p>Un carattere UTF-8 a 4 byte e' una coppia surrogata in Java: due
 * {@code char} ma un solo carattere. Sulla griglia 3270 occupa <b>una</b>
 * cella, come ogni altro carattere, quindi il cursore, il testo dipinto, la
 * selezione e le righe esadecimali devono contare i code point. Il modello
 * resta a indici {@code char} (FIND, highlighter, SAVE...): la traduzione
 * avviene solo al confine di visualizzazione.
 *
 * <p>Puro e testabile headless.
 */
public final class TextColumns {
  private TextColumns() {}

  /** True quando {@code s.charAt(i)} e' il primo char di una coppia surrogata. */
  public static boolean isPair(String s, int i) {
    return s != null && i >= 0 && i + 1 < s.length()
        && Character.isHighSurrogate(s.charAt(i))
        && Character.isLowSurrogate(s.charAt(i + 1));
  }

  /** Prima posizione di code point dopo {@code i} (mai oltre la fine). */
  public static int next(String s, int i) {
    int len = s == null ? 0 : s.length();
    if (i < 0) return 0;
    if (i >= len) return len;
    return i + Character.charCount(s.codePointAt(i));
  }

  /** Posizione di code point prima di {@code i} (mai sotto 0). */
  public static int prev(String s, int i) {
    int len = s == null ? 0 : s.length();
    int at = Math.max(0, Math.min(i, len));
    if (at == 0) return 0;
    int p = at - 1;
    if (p > 0 && Character.isLowSurrogate(s.charAt(p))
        && Character.isHighSurrogate(s.charAt(p - 1))) p--;
    return p;
  }

  /** Se {@code i} cade sul secondo char di una coppia, torna al primo. */
  public static int normalize(String s, int i) {
    int len = s == null ? 0 : s.length();
    int at = Math.max(0, Math.min(i, len));
    if (at > 0 && at < len && Character.isLowSurrogate(s.charAt(at))
        && Character.isHighSurrogate(s.charAt(at - 1))) return at - 1;
    return at;
  }

  /** Se {@code i} cade tra i due char di una coppia, la include (per un fine intervallo). */
  public static int ceil(String s, int i) {
    int len = s == null ? 0 : s.length();
    int at = Math.max(0, Math.min(i, len));
    if (at > 0 && at < len && Character.isLowSurrogate(s.charAt(at))
        && Character.isHighSurrogate(s.charAt(at - 1))) return at + 1;
    return at;
  }

  /** Numero di code point della stringa (le coppie surrogati contano uno). */
  public static int count(String s) {
    return s == null ? 0 : s.codePointCount(0, s.length());
  }

  /**
   * Cella (0-based) del carattere che comincia all'indice {@code charIndex}:
   * il numero di code point <b>interi</b> che stanno prima di quell'indice.
   * Un indice in mezzo a una coppia restituisce la cella della coppia.
   */
  public static int cellOf(String s, int charIndex) {
    if (s == null) return 0;
    int limit = Math.max(0, Math.min(charIndex, s.length()));
    int i = 0, cells = 0;
    while (i < limit) {
      int cp = s.codePointAt(i);
      int n = Character.charCount(cp);
      if (i + n > limit) break; // la coppia non e' interamente prima del limite
      cells++;
      i += n;
    }
    return cells;
  }

  /**
   * Cella di una colonna del file, anche oltre la fine del testo (le celle
   * oltre la fine valgono una colonna ciascuna, come prima delle coppie).
   */
  public static int cellOfColumn(String s, int col) {
    int len = s == null ? 0 : s.length();
    int c = Math.max(0, col);
    return c <= len ? cellOf(s, c) : cellOf(s, len) + (c - len);
  }

  /** Indice {@code char} del code point che occupa la cella {@code cell} (clampato). */
  public static int charIndex(String s, int cell) {
    if (s == null) return 0;
    int i = 0, c = 0;
    while (i < s.length() && c < cell) {
      i += Character.charCount(s.codePointAt(i));
      c++;
    }
    return i;
  }

  /**
   * Indice {@code char} della cella {@code cell} anche oltre la fine del testo:
   * oltre la fine ogni cella vale un {@code char} (cursore a fine riga).
   */
  public static int charColumn(String s, int cell) {
    int len = s == null ? 0 : s.length();
    int cp = count(s);
    int c = Math.max(0, cell);
    return c <= cp ? charIndex(s, c) : len + (c - cp);
  }
}
