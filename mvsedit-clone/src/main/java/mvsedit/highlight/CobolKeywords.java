package mvsedit.highlight;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Le parole riservate COBOL evidenziate dal {@link CobolHighlighter}.
 *
 * <p>La lista vive nella risorsa bundled {@code /cobol-keywords.txt} (una
 * parola per riga, {@code #} a inizio riga per i commenti), cosi' si aggiorna
 * senza toccare il codice Java. Il path e' <b>assoluto</b> di proposito: R8
 * rinomina i package delle classi ma non le risorse, quindi un path relativo a
 * {@code CobolHighlighter.class} si romperebbe nel jar obfuscato.
 *
 * <p>L'insieme e' immutabile e viene caricato una sola volta. Se la risorsa
 * manca o non e' leggibile si usa un insieme vuoto (l'editor parte comunque) e
 * si scrive un avviso su stderr.
 */
public final class CobolKeywords {
  /** Path assoluto della risorsa nel jar. */
  public static final String RESOURCE = "/cobol-keywords.txt";

  private static final Set<String> WORDS = load();

  private CobolKeywords() {}

  /** Le parole riservate, gia' in maiuscolo. */
  public static Set<String> words() { return WORDS; }

  private static Set<String> load() {
    try (InputStream in = CobolKeywords.class.getResourceAsStream(RESOURCE)) {
      if (in == null) {
        System.err.println("COBOL keywords: missing resource " + RESOURCE);
        return Set.of();
      }
      return parse(new InputStreamReader(in, StandardCharsets.UTF_8));
    } catch (IOException | RuntimeException e) {
      System.err.println("COBOL keywords: cannot read " + RESOURCE + ": " + e.getMessage());
      return Set.of();
    }
  }

  /**
   * Legge una lista di parole, una per riga. Righe vuote e righe che iniziano
   * con {@code #} sono ignorate; gli spazi esterni vengono rimossi; il resto
   * diventa maiuscolo. Una riga con spazi interni non e' una parola valida e
   * viene ignorata.
   */
  static Set<String> parse(Reader reader) throws IOException {
    Set<String> out = new HashSet<>();
    BufferedReader br = new BufferedReader(reader);
    String line;
    while ((line = br.readLine()) != null) {
      String s = line.trim();
      if (s.isEmpty() || s.startsWith("#")) continue;
      if (s.chars().anyMatch(Character::isWhitespace)) continue;
      out.add(s.toUpperCase(Locale.ROOT));
    }
    return Collections.unmodifiableSet(out);
  }
}
