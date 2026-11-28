package mvsedit.highlight;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * La lista delle parole riservate COBOL e' un dato bundled
 * ({@code /cobol-keywords.txt}), non codice: qui si controlla che la risorsa
 * spedita sia presente, completa e pulita, e che il parser sia tollerante.
 */
public class CobolKeywordsTest {
  @Test public void theBundledListHasTheExpectedCoreWords() {
    Set<String> w = CobolKeywords.words();
    assertTrue(w.size() > 100, "lista troppo corta: " + w.size());
    for (String x : new String[] {
        "IDENTIFICATION", "PROGRAM-ID", "MOVE", "PERFORM", "EVALUATE",
        "ZERO", "ZEROES", "ZEROS", "SPACE", "SPACES",
        "HIGH-VALUE", "HIGH-VALUES", "LOW-VALUE", "LOW-VALUES",
        "QUOTE", "QUOTES", "NULL", "NULLS", "ALL"}) {
      assertTrue(w.contains(x), x + " mancante in " + CobolKeywords.RESOURCE);
    }
  }

  @Test public void theBundledListHasNoDuplicatesOrInvalidLines() throws Exception {
    Set<String> seen = new HashSet<>();
    try (InputStream in = CobolKeywords.class.getResourceAsStream(CobolKeywords.RESOURCE)) {
      assertNotNull(in, "risorsa mancante: " + CobolKeywords.RESOURCE);
      BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
      String line;
      int n = 0;
      while ((line = br.readLine()) != null) {
        n++;
        String s = line.trim();
        if (s.isEmpty() || s.startsWith("#")) continue;
        assertFalse(s.chars().anyMatch(Character::isWhitespace),
            "riga " + n + " con spazi interni: " + s);
        String upper = s.toUpperCase(java.util.Locale.ROOT);
        assertTrue(seen.add(upper), "duplicato alla riga " + n + ": " + upper);
      }
      assertTrue(n > 100, "righe lette: " + n);
    }
  }

  @Test public void parseIgnoresCommentsBlanksAndInvalidLines() throws Exception {
    Set<String> s = CobolKeywords.parse(new StringReader(
        "# un commento\n\n  move  \nZERO\nzero\n  BAD WORD  \n\t\nIDENTIFICATION\n"));
    assertEquals(Set.of("MOVE", "ZERO", "IDENTIFICATION"), s);
  }

  @Test public void anEmptyReaderGivesAnEmptySet() throws Exception {
    assertTrue(CobolKeywords.parse(new StringReader("")).isEmpty());
    assertTrue(CobolKeywords.parse(new StringReader("# solo commenti\n\n")).isEmpty());
  }

  @Test public void theSetIsImmutable() {
    assertThrows(UnsupportedOperationException.class,
        () -> CobolKeywords.words().add("NON-RISERVATA"));
  }
}
