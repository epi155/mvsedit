package mvsedit.view;

import mvsedit.i18n.Messages;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Tooltip dei comandi della sintassi SORT nella pagina <i>Primary
 * extensions</i>.
 *
 * <p>Agisce solo sul blocco sintattico che inizia con {@code SORT [} e
 * prosegue fino alla prima riga vuota: le parole chiave fuori dal blocco (nel
 * testo discorsivo della pagina) non hanno tooltip. La ricerca e' pura e
 * headless-testabile; il testo localizzato vive nel bundle {@code mvsedit}
 * ({@code help.extensions.tip.*}).</p>
 */
public final class HelpTooltips {
  private static final String PREFIX = "help.extensions.tip.";
  private static final Map<String, String> KEYS;

  static {
    Map<String, String> m = new HashMap<>();
    m.put("INCLUDE", PREFIX + "include");
    m.put("OMIT", PREFIX + "omit");
    m.put("INREC", PREFIX + "inrec");
    m.put("OUTREC", PREFIX + "outrec");
    m.put("UNIQUE", PREFIX + "unique");
    m.put("FIRSTDUP", PREFIX + "firstdup");
    m.put("LASTDUP", PREFIX + "lastdup");
    m.put("ALLDUPS", PREFIX + "alldups");
    m.put("NODUPS", PREFIX + "nodups");
    KEYS = Collections.unmodifiableMap(m);
  }

  private HelpTooltips() {}

  /**
   * Chiave del tooltip alla posizione di carattere {@code offset}, oppure
   * {@code null} se il punto non e' su una parola chiave del blocco SORT.
   */
  public static String keyAt(String body, int offset) {
    if (body == null || offset < 0 || offset >= body.length()) return null;
    int n = body.length();
    int i = 0;
    while (i < n) {
      int lineEnd = body.indexOf('\n', i);
      if (lineEnd < 0) lineEnd = n;
      String trimmed = body.substring(i, lineEnd).trim();
      if (trimmed.startsWith("SORT [") && trimmed.contains("INCLUDE(")) {
        int j = lineEnd < n ? lineEnd + 1 : n;
        while (j < n) {
          int nextEnd = body.indexOf('\n', j);
          if (nextEnd < 0) nextEnd = n;
          if (body.substring(j, nextEnd).trim().isEmpty()) break;
          j = nextEnd < n ? nextEnd + 1 : n;
        }
        if (offset < i || offset >= j) return null;
        return keywordAt(body, i, j, offset);
      }
      i = lineEnd < n ? lineEnd + 1 : n;
    }
    return null;
  }

  /** Testo localizzato del tooltip alla posizione, o {@code null}. */
  public static String textAt(String body, int offset) {
    return textAt(body, offset, Locale.getDefault());
  }

  /** Testo localizzato del tooltip alla posizione, per una locale esplicita. */
  public static String textAt(String body, int offset, Locale locale) {
    String key = keyAt(body, offset);
    return key == null ? null : Messages.get(key, locale);
  }

  private static String keywordAt(String body, int from, int to, int offset) {
    int p = from;
    while (p < to) {
      if (!isWord(body.charAt(p))) {
        p++;
        continue;
      }
      int end = p + 1;
      while (end < to && isWord(body.charAt(end))) end++;
      String word = body.substring(p, end);
      String key = KEYS.get(word);
      if (key != null && offset >= p && offset < end) return key;
      p = end;
    }
    return null;
  }

  private static boolean isWord(char c) {
    return Character.isLetterOrDigit(c) || c == '_';
  }
}
