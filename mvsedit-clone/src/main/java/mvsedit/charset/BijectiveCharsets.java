package mvsedit.charset;

import java.nio.charset.Charset;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * I charset <b>biunivoci</b> (una biiezione fra i 256 byte e 256 caratteri):
 * sono quelli con cui un file a record fissi si puo' aprire in EDIT, perche'
 * il testo logico deve ricodificare esattamente i byte da cui e' stato letto.
 *
 * <p>La fonte primaria e' una whitelist statica, verificata su OpenJDK 11: i
 * charset single-byte che si sa essere completi e senza collisioni. Per i nomi
 * non elencati si usa la sonda runtime {@link CharsetRules#isOneToOne(Charset)}
 * e il risultato resta in cache. Cosi' la lista non va aggiornata a ogni JVM,
 * ma i casi noti non dipendono da una sonda che potrebbe cambiare.
 *
 * <p>Sono volutamente <b>non</b> biunivoci: {@code IBM037} e gli altri EBCDIC
 * del gruppo A (0x15/0x25 collassano su LF/NEL), {@code windows-1252} (cinque
 * byte non definiti), {@code US-ASCII} (i byte alti non esistono) e
 * {@code IBM420} (byte non mappati). Per gli EBCDIC del gruppo A esiste la
 * variante {@code -B} di {@link EbcdicOneToOne}; per gli altri si apre in VIEW.
 */
public final class BijectiveCharsets {
  private BijectiveCharsets() {}

  private static final Set<String> STATIC = staticNames();
  private static final Map<String, Boolean> CACHE = new ConcurrentHashMap<>();

  private static Set<String> staticNames() {
    Set<String> out = new HashSet<>();
    add(out, "ISO-8859-1");
    for (String base : EbcdicVariants.BASES) add(out, base + EbcdicOneToOne.SUFFIX);
    for (String name : EbcdicVariants.ALREADY_ONE_TO_ONE) add(out, name);
    return Set.copyOf(out);
  }

  private static void add(Set<String> out, String name) {
    if (name != null) out.add(name.toLowerCase(Locale.ROOT));
  }

  /** True quando ogni byte del charset torna allo stesso byte. */
  public static boolean isOneToOne(Charset cs) {
    if (cs == null) return false;
    String key = cs.name();
    Boolean cached = CACHE.get(key);
    if (cached != null) return cached;
    boolean result = STATIC.contains(key.toLowerCase(Locale.ROOT)) || CharsetRules.isOneToOne(cs);
    CACHE.put(key, result);
    return result;
  }

  /** True per il nome (case-insensitive, alias compresi); false se sconosciuto. */
  public static boolean isOneToOne(String name) {
    if (name == null) return false;
    Charset cs;
    try {
      cs = Charset.forName(name.trim());
    } catch (Exception e) {
      return false;
    }
    return isOneToOne(cs);
  }

  /** True quando il nome e' nella whitelist statica (senza sonda). */
  public static boolean listed(String name) {
    return name != null && STATIC.contains(name.trim().toLowerCase(Locale.ROOT));
  }
}
