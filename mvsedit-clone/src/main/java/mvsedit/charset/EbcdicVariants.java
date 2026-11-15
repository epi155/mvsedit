package mvsedit.charset;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * L'elenco statico degli EBCDIC per cui esiste una variante {@code -B}
 * biunivoca, e dei due EBCDIC che sono gia' biunivoci nella tabella della JVM.
 *
 * <p>La classificazione e' volutamente <b>statica</b>: e' quella verificata su
 * OpenJDK 11.0.33. Le varianti si costruiscono dal charset di base con
 * {@link EbcdicOneToOne}; l'elenco non viene dedotto a runtime, cosi' l'albero
 * del popup e il provider restano prevedibili. Se una JVM diversa cambia le
 * tabelle, i test di {@code EbcdicVariantsTest} lo segnalano.
 *
 * <p>Gruppi (solo EBCDIC single-byte):
 * <ul>
 *   <li><b>A</b> — collisione solo 0x15/0x25, nessun byte non mappato: ha la
 *       variante {@code -B};</li>
 *   <li><b>B/C/E</b> — collisioni aggiuntive o byte non mappati: non ha
 *       variante, perche' non sarebbe una biiezione totale;</li>
 *   <li><b>D</b> — gia' biunivoco: resta com'e', senza suffisso.</li>
 * </ul>
 */
public final class EbcdicVariants {
  private EbcdicVariants() {}

  /** I 28 EBCDIC del gruppo A: da ciascuno nasce {@code <base>-B}. */
  public static final List<String> BASES = List.of(
      "IBM037", "IBM273", "IBM277", "IBM278", "IBM280", "IBM284", "IBM285",
      "IBM297", "IBM500", "IBM870", "IBM871", "IBM918", "IBM1026",
      "IBM01140", "IBM01141", "IBM01142", "IBM01143", "IBM01144", "IBM01145",
      "IBM01146", "IBM01147", "IBM01148", "IBM01149",
      "x-IBM1025", "x-IBM1112", "x-IBM1122", "x-IBM1123", "x-IBM1166");

  /** I EBCDIC gia' biunivoci del gruppo D (nessuna variante). */
  public static final List<String> ALREADY_ONE_TO_ONE = List.of("IBM1047", "x-IBM1097");

  private static final Map<String, String> BASES_BY_LOWER = BASES.stream()
      .collect(Collectors.toUnmodifiableMap(s -> s.toLowerCase(Locale.ROOT), s -> s));

  private static final Map<String, String> ONE_TO_ONE_BY_LOWER =
      ALREADY_ONE_TO_ONE.stream()
          .collect(Collectors.toUnmodifiableMap(s -> s.toLowerCase(Locale.ROOT), s -> s));

  /** Il nome canonico del base, o null se non e' uno dei 28 del gruppo A. */
  public static String canonicalBase(String name) {
    if (name == null) return null;
    return BASES_BY_LOWER.get(name.trim().toLowerCase(Locale.ROOT));
  }

  /** True se il nome (gia' canonico o in qualunque grafia) e' un base A. */
  public static boolean isBase(String name) { return canonicalBase(name) != null; }

  /** Il nome canonico della variante, o null se il base non e' nel gruppo A. */
  public static String variantName(String base) {
    String b = canonicalBase(base);
    return b == null ? null : b + "-B";
  }

  /**
   * Il base A di una variante {@code -B}, o null. Il confronto e' sul nome
   * canonico, non su un semplice suffisso: {@code IBM1047-B} non e' una
   * variante perche' {@code IBM1047} e' gia' biunivoco.
   */
  public static String baseOfVariant(String name) {
    if (name == null) return null;
    String n = name.trim();
    if (n.length() <= 2 || !n.regionMatches(true, n.length() - 2, "-B", 0, 2)) return null;
    return canonicalBase(n.substring(0, n.length() - 2));
  }

  /** True per una variante {@code -B} del gruppo A. */
  public static boolean isVariant(String name) { return baseOfVariant(name) != null; }

  /** True per un EBCDIC gia' biunivoco del gruppo D. */
  public static boolean isAlreadyOneToOne(String name) {
    if (name == null) return false;
    return ONE_TO_ONE_BY_LOWER.containsKey(name.trim().toLowerCase(Locale.ROOT));
  }

  /**
   * True per le voci che l'albero mostra con la casella "EBCDIC one-to-one"
   * accesa: le varianti del gruppo A e i charset del gruppo D.
   */
  public static boolean isOneToOne(String name) {
    return isVariant(name) || isAlreadyOneToOne(name);
  }
}
