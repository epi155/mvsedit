package mvsedit.edit;

import mvsedit.highlight.Language;

/**
 * Navigazione per parole e per riga dentro una riga di testo (pura,
 * testabile headless).
 *
 * <p>Una <b>parola</b> e' una sequenza di caratteri "di parola" della lingua
 * corrente: la stessa regola della selezione con doppio click ({@link
 * WordSelect}), quindi in COBOL {@code W-DT-OGGI-MM} e' una parola sola mentre
 * con la lingua Off sono tre. Una sequenza di sola punteggiatura (un trattino
 * isolato, il punto di un dataset...) non e' una parola, come nel doppio
 * click. I blank separano sempre.
 *
 * <p>Le colonne restituite sono colonne <b>del file</b>, 0-based, esattamente
 * come il cursore della griglia. La fine del testo ({@code text.length()}) e'
 * una posizione valida: quando non c'e' una parola successiva il cursore si
 * ferma li', dove comincerebbe la prossima.
 */
public final class WordNav {
  private WordNav() {}

  /** Prima posizione non blank della riga (colonna 0 se la riga e' vuota o di soli blank). */
  public static int beginOfLine(String text) {
    if (text == null) return 0;
    for (int i = 0; i < text.length(); i++) if (!isBlank(text.charAt(i))) return i;
    return 0; // solo blank: il primo carattere
  }

  /** Ultima posizione non blank della riga (l'ultimo carattere se la riga e' di soli blank). */
  public static int endOfLine(String text) {
    if (text == null || text.isEmpty()) return 0;
    for (int i = text.length() - 1; i >= 0; i--) if (!isBlank(text.charAt(i))) return i;
    return text.length() - 1; // solo blank: l'ultimo carattere
  }

  /**
   * Posizione subito <b>dopo</b> l'ultimo carattere ({@code text.length()}):
   * il "fine riga" dei text editor, dove il cursore puo' stare sulla cella
   * vuota che segue il testo. Una riga vuota restituisce 0.
   */
  public static int afterLastChar(String text) {
    return text == null ? 0 : text.length();
  }

  /**
   * Inizio della parola successiva a {@code pos}: si esce dalla parola corrente
   * (se il cursore e' dentro), si saltano i separatori e si ferma sul primo
   * carattere della prossima parola. Senza parola successiva torna la fine del
   * testo (mai indietro rispetto al cursore: chi e' gia' oltre la fine resta).
   */
  public static int beginNextWord(String text, int pos, Language lang) {
    if (text == null) return Math.max(0, pos);
    int n = text.length();
    int start = Math.max(0, pos);
    int i = Math.min(start, n);
    if (i < n && isWordChar(text.charAt(i), lang)) i = runEnd(text, i, lang); // resto della parola corrente
    while (i < n) {
      while (i < n && !isWordChar(text.charAt(i), lang)) i++; // separatori
      if (i >= n) break;
      int end = runEnd(text, i, lang);
      if (isWordRun(text, i, end)) return i;
      i = end; // solo punteggiatura: non e' una parola, si prosegue
    }
    return Math.max(start, n); // nessuna parola successiva: fine del testo
  }

  /**
   * Inizio della parola corrente quando il cursore e' <b>dentro</b> una parola
   * (cioe' non sulla sua prima cella), altrimenti inizio della parola
   * precedente. Senza parola precedente torna 0 (inizio riga).
   */
  public static int beginPrevWord(String text, int pos, Language lang) {
    if (text == null) return 0;
    int n = text.length();
    int i = clamp(pos, 0, n);
    // dentro una parola: si torna al suo inizio (parola corrente)
    if (i > 0 && i < n && isWordChar(text.charAt(i), lang) && isWordChar(text.charAt(i - 1), lang)) {
      int s = i;
      while (s > 0 && isWordChar(text.charAt(s - 1), lang)) s--;
      if (isWordRun(text, s, runEnd(text, s, lang))) return s;
      i = s; // solo punteggiatura: vale come separatore, si prosegue indietro
    }
    i--; // si esce dalla cella del cursore
    while (i >= 0) {
      while (i >= 0 && !isWordChar(text.charAt(i), lang)) i--; // separatori
      if (i < 0) return 0;
      int s = i;
      while (s > 0 && isWordChar(text.charAt(s - 1), lang)) s--;
      if (isWordRun(text, s, runEnd(text, s, lang))) return s;
      i = s - 1;
    }
    return 0;
  }

  /** Carattere di parola della lingua (la regola del doppio click). */
  static boolean isWordChar(char c, Language lang) {
    return WordSelect.isWordChar(c, lang);
  }

  /** Blank: spazio, tab e gli altri spazi bianchi (non separano una parola in due). */
  private static boolean isBlank(char c) {
    return Character.isWhitespace(c);
  }

  private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

  /** Fine (esclusiva) della sequenza di caratteri di parola che parte da {@code i}. */
  private static int runEnd(String text, int i, Language lang) {
    int n = text.length();
    while (i < n && isWordChar(text.charAt(i), lang)) i++;
    return i;
  }

  /** La sequenza {@code [s,e)} contiene almeno un carattere {@code \w} (non e' solo punteggiatura). */
  private static boolean isWordRun(String text, int s, int e) {
    for (int i = s; i < e; i++) if (WordSelect.isRegexWord(text.charAt(i))) return true;
    return false;
  }
}
