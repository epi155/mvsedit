package mvsedit.view;

/**
 * Il confine tra il testo reale e il padding formale mostrato da {@code NULLS
 * ON}: le colonne da {@code text.length()} fino a LRECL (esclusa) non esistono
 * nel file e vengono dipinte come {@link #GLYPH}, in grigio.
 *
 * <p>Il confine e' la lunghezza del testo, non l'ultimo carattere non blank:
 * gli spazi finali digitati o letti dal file sono <b>reali</b> e restano spazi
 * normali. La regola e' O(1), quindi il paint resta O(righe visibili).
 *
 * <p>Le sessioni a record fissi ({@code --lrecl}) non hanno padding formale:
 * in VIEW il record e' esattamente di LRECL byte e gli spazi finali sono dati
 * reali; in EDIT il padding e' {@code 0x00} e viene materializzato solo da
 * {@code rowBytes()} e dal salvataggio. Per questo {@code NULLS ON} e'
 * rifiutato su un buffer {@link mvsedit.model.Buffer#isFixedLrecl()}.
 *
 * <p>Puro e testabile headless: nessun accesso a Swing o al buffer.
 */
public final class FormalPadding {
  /** Glyph of a formal (not stored) trailing cell. */
  public static final char GLYPH = '\u2022';

  private FormalPadding() {}

  /** First formal column: {@code min(text.length(), lrecl)}. */
  public static int start(String text, int lrecl) {
    int n = text == null ? 0 : text.length();
    if (lrecl <= 0) return 0;
    return Math.min(n, lrecl);
  }

  /** Number of formal cells (0 when the text reaches or passes LRECL). */
  public static int count(String text, int lrecl) {
    if (lrecl <= 0) return 0;
    return Math.max(0, lrecl - start(text, lrecl));
  }

  /** True when {@code col} is a formal cell of this record. */
  public static boolean isFormal(String text, int col, int lrecl) {
    return lrecl > 0 && col >= 0 && col < lrecl && col >= start(text, lrecl);
  }

  /** First formal column that is visible in the window {@code [left, left+width)}. */
  public static int visibleFrom(String text, int lrecl, int left) {
    return Math.max(start(text, lrecl), Math.max(0, left));
  }

  /** End (exclusive) of the visible formal run, never past LRECL. */
  public static int visibleTo(int lrecl, int left, int width) {
    if (lrecl <= 0) return 0;
    return Math.min(lrecl, Math.max(0, left) + Math.max(0, width));
  }

  /** {@code n} bullets, one per cell (empty when {@code n <= 0}). */
  public static String glyphs(int n) {
    if (n <= 0) return "";
    StringBuilder sb = new StringBuilder(n);
    for (int i = 0; i < n; i++) sb.append(GLYPH);
    return sb.toString();
  }
}
