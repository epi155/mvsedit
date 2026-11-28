package mvsedit.charset;

import java.nio.charset.Charset;
import java.util.List;
import java.util.Locale;

/**
 * Nomi di charset accettati da {@code --charset}, risolti una volta sola per
 * non duplicare le regole tra CLI e <i>Open Special</i>.
 *
 * <p>{@link #anyFromName} riconosce il nome di {@link Charset#forName} (alias
 * compresi), le grafie con suffisso delle varianti {@code -B} e
 * {@code latin1}/{@code latin-1} come sinonimo di ISO-8859-1, senza filtrare
 * per numero di byte. Serve al testo, dove vale il catalogo <i>Charset
 * File</i> (UTF-8 compreso).
 *
 * <p>{@link #fromName} aggiunge la regola di <i>Charset Hex</i>
 * ({@link CharsetRules#isSingleByte}): qualunque charset single-byte della JVM,
 * non una lista chiusa. È il requisito dei record fissi (un byte = un
 * carattere, padding compreso).
 *
 * <p>{@link #fixedValue} e' la normalizzazione dei record fissi: un charset
 * single-byte gia' biunivoco resta com'e'; un base EBCDIC del gruppo A con
 * variante {@code -B} biunivoca diventa la variante ({@code IBM037} &rarr;
 * {@code IBM037-B}); ogni altro nome restituisce {@code null}.
 *
 * <p>Il nome canonico delle varianti e' {@code <base>-B}. Per comodita' sulla
 * riga di comando sono accettate, senza distinzione di maiuscole, anche le
 * grafie {@code <base>B} e {@code <base>_B}, oltre alle forme descrittive
 * storiche {@code <base>-B-one-to-one}. La normalizzazione vale solo se il base
 * e' nel gruppo A: {@code IBM1047B}, {@code IBM420B} e simili restano nomi
 * sconosciuti, perche' quei charset non hanno una variante biunivoca.
 */
public final class FixedCharsets {
  private FixedCharsets() {}

  /** Gli esempi citati da aiuto e messaggi d'errore (non una whitelist). */
  public static final List<String> NAMES =
      List.of("ISO-8859-1", "IBM037", "IBM280", "IBM1047", "IBM037-B", "IBM01140-B");

  /**
   * Il charset chiesto da {@code --charset} per il testo: nome, alias e
   * varianti {@code -B}, senza il filtro single-byte (il catalogo <i>Charset
   * File</i> decide quali sono ammessi).
   *
   * @return il charset, oppure null quando il nome e' sconosciuto
   */
  public static Charset anyFromName(String s) {
    if (s == null) return null;
    String t = s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    if (t.isEmpty()) return null;
    if (t.equals("latin1") || t.equals("latin-1")) return Charset.forName("ISO-8859-1");

    Charset cs = charset(t);
    if (cs == null) {
      String variant = variantSpelling(t);
      if (variant != null) cs = charset(variant);
    }
    return cs;
  }

  /**
   * Il charset chiesto da {@code --charset} con la regola di <i>Charset Hex</i>:
   * single-byte (un byte = un carattere).
   *
   * @return il charset, oppure null quando il nome e' sconosciuto o multibyte
   */
  public static Charset fromName(String s) {
    Charset cs = anyFromName(s);
    return cs != null && CharsetRules.isSingleByte(cs) ? cs : null;
  }

  /**
   * Il charset effettivo di un file a record fissi: single-byte e biunivoco,
   * con il base EBCDIC del gruppo A sostituito dalla variante {@code -B}.
   *
   * @return il charset effettivo, oppure null se il nome non e' ammesso
   */
  public static Charset fixedValue(String s) {
    Charset cs = fromName(s);
    if (cs == null) return null;
    if (BijectiveCharsets.isOneToOne(cs)) return cs;
    String variant = EbcdicVariants.variantName(cs.name());
    if (variant == null) return null;
    Charset v = charset(variant);
    return v != null && BijectiveCharsets.isOneToOne(v) ? v : null;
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
