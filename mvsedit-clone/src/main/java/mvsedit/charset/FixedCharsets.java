package mvsedit.charset;

import java.nio.charset.Charset;
import java.util.List;
import java.util.Locale;

/**
 * I charset ammessi da {@code --charset} per i file a record fisso
 * ({@code --lrecl}) e per la lettura in generale.
 *
 * <p>La regola e' quella del contesto <i>Charset Hex</i> ({@link CharsetRules#isSingleByte}):
 * <b>qualunque</b> charset single-byte della JVM, non una lista chiusa — un
 * byte deve essere un carattere, perche' con i record fissi il padding e' il
 * byte di spazio del charset (0x40 in EBCDIC). Quindi valgono ISO-8859-*,
 * windows-*, i DOS, gli EBCDIC e i Mac single-byte, che siano o meno gia'
 * scelti nel menu. Fra questi ci sono anche le varianti biunivoche
 * {@link EbcdicOneToOne} ({@code IBM037-B}, {@code IBM273-B}, ...), costruite
 * dai 28 EBCDIC del gruppo A di {@link EbcdicVariants}.
 *
 * <p>Il nome canonico delle varianti e' {@code <base>-B}. Per comodita' sulla
 * riga di comando sono accettate, senza distinzione di maiuscole, anche le
 * grafie {@code <base>B} e {@code <base>_B}, oltre alle forme descrittive
 * storiche {@code <base>-B-one-to-one}. La normalizzazione vale solo se il base
 * e' nel gruppo A: {@code IBM1047B}, {@code IBM420B} e simili restano nomi
 * sconosciuti, perche' quei charset non hanno una variante biunivoca.
 *
 * <p>I charset multibyte (UTF-8, UTF-16/32, i CJK) e quelli senza encoder sono
 * rifiutati: la spezzatura in record sarebbe per byte e la decodifica non
 * tornerebbe un carattere per byte.
 */
public final class FixedCharsets {
  private FixedCharsets() {}

  /** Gli esempi citati da aiuto e messaggi d'errore (non una whitelist). */
  public static final List<String> NAMES =
      List.of("ISO-8859-1", "IBM037", "IBM280", "IBM1047", "IBM037-B", "IBM01140-B");

  /**
   * Il charset chiesto da {@code --charset}: il nome di {@link Charset#forName}
   * (case-insensitive, alias compresi), le grafie con suffisso delle varianti
   * {@code -B} e {@code latin1}/{@code latin-1} come sinonimo di ISO-8859-1.
   *
   * @return il charset, oppure null quando il nome e' sconosciuto alla JVM o il
   *         charset non e' single-byte (la regola del menu Charset Hex)
   */
  public static Charset fromName(String s) {
    if (s == null) return null;
    String t = s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    if (t.isEmpty()) return null;
    if (t.equals("latin1") || t.equals("latin-1")) return Charset.forName("ISO-8859-1");

    Charset cs = charset(t);
    if (cs == null) {
      String variant = variantSpelling(t);
      if (variant != null) cs = charset(variant);
    }
    return cs != null && CharsetRules.isSingleByte(cs) ? cs : null;
  }

  /** True quando il nome e' ammesso. */
  public static boolean isAllowed(String s) { return fromName(s) != null; }

  private static Charset charset(String name) {
    try {
      return Charset.forName(name);
    } catch (Exception e) {
      return null; // nome sconosciuto o provider che rifiuta
    }
  }

  /**
   * Riconosce le grafie {@code <base>-B}, {@code <base>_B}, {@code <base>B} e
   * {@code <base>-B-one-to-one}. Il suffisso viene tolto solo se il resto e' un
   * base del gruppo A; altrimenti il nome resta sconosciuto.
   */
  private static String variantSpelling(String name) {
    String v = name;
    if (v.endsWith("-one-to-one")) v = v.substring(0, v.length() - "-one-to-one".length());
    else if (v.endsWith(" one-to-one")) v = v.substring(0, v.length() - " one-to-one".length());

    String base;
    if (v.endsWith("-b")) base = v.substring(0, v.length() - 2);
    else if (v.endsWith("_b")) base = v.substring(0, v.length() - 2);
    else if (v.endsWith("b")) base = v.substring(0, v.length() - 1);
    else return null;

    String canonical = EbcdicVariants.canonicalBase(base);
    return canonical == null ? null : canonical + "-B";
  }
}
