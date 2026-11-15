package mvsedit.charset;

import java.nio.charset.Charset;
import java.nio.charset.spi.CharsetProvider;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Rende visibili alla JVM le varianti EBCDIC biunivoche {@link EbcdicOneToOne}
 * ({@code IBM037-B}, {@code IBM273-B}, ...), come se fossero charset del JDK.
 *
 * <p>Il provider e' registrato in
 * {@code META-INF/services/java.nio.charset.spi.CharsetProvider}: da li'
 * {@code Charset.forName} e {@code Charset.availableCharsets()} li trovano, e
 * quindi i charset compaiono da soli nel popup <i>Select...</i> (famiglia
 * EBCDIC, fra i single-byte del contesto Hex), nel menu e fra i nomi accettati
 * da {@code --charset}, senza elenchi da tenere allineati a mano.
 *
 * <p>Le varianti sono quelle del gruppo A di {@link EbcdicVariants}: i charset
 * con byte non mappati o con collisioni aggiuntive non hanno una variante
 * {@code -B}. La lista e' statica, ma i costruttori non leggono il charset di
 * base: le tabelle si preparano al primo uso, fuori dall'inizializzazione del
 * provider.
 *
 * <p>Nel jar offuscato il nome del provider e' una stringa dentro una risorsa:
 * serve la regola {@code -keep} corrispondente in {@code proguard-rules.pro},
 * altrimenti il ServiceLoader non trova piu' la classe.
 */
public final class CustomCharsetProvider extends CharsetProvider {
  private static final List<Charset> CHARSETS = build();

  private static List<Charset> build() {
    List<Charset> out = new ArrayList<>();
    for (String base : EbcdicVariants.BASES) out.add(new EbcdicOneToOne(base));
    return Collections.unmodifiableList(out);
  }

  /** I charset aggiunti dall'applicazione (le varianti del gruppo A). */
  @Override public Iterator<Charset> charsets() { return CHARSETS.iterator(); }

  /** Il charset con questo nome o con uno dei suoi alias (maiuscole ignorate). */
  @Override public Charset charsetForName(String name) {
    if (name == null) return null;
    String n = name.trim();
    for (Charset cs : CHARSETS)
      if (cs.name().equalsIgnoreCase(n) || isAlias(cs, n)) return cs;
    return null;
  }

  private static boolean isAlias(Charset cs, String name) {
    for (String a : cs.aliases()) if (a.equalsIgnoreCase(name)) return true;
    return false;
  }
}
