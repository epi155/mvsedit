package mvsedit.primary;

import java.util.regex.Matcher;

/**
 * Espansione dei riferimenti di gruppo in {@code string2} di un CHANGE la cui
 * {@code string1} e' un'espressione regolare ({@code R'..'}/{@code RC'..'}).
 *
 * <p>Sintassi (stile Java/PCRE): {@code $1}..{@code $n} = gruppo n (anche
 * multi-cifra), {@code $0} = intero match, {@code $$} = un {@code $} letterale.
 * Un {@code $} seguito da altro o a fine stringa resta un {@code $} letterale;
 * il backslash non ha alcun significato speciale (un path come
 * {@code C:\temp} resta intatto). Con una {@code string1} non-regex il
 * template non viene mai espanso, quindi {@code $3} resta testo letterale.
 *
 * <p>{@link #error} valida i riferimenti al momento del parse, prima che il
 * buffer venga toccato; {@link #apply} lavora sul {@link Matcher} che ha gia'
 * individuato il match. Classe pura, testabile headless.
 */
public final class RegexTemplate {
  private RegexTemplate() {}

  /**
   * Errore del template rispetto al numero di gruppi della regex, oppure null.
   * Solo un {@code $} seguito da cifre e' un riferimento: {@code $x} e un
   * {@code $} finale sono letterali.
   */
  public static String error(String template, int groups) {
    if (template == null || template.isEmpty()) return null;
    for (int i = 0; i < template.length(); i++) {
      if (template.charAt(i) != '$') continue;
      if (i + 1 < template.length() && template.charAt(i + 1) == '$') { i++; continue; }
      int end = refEnd(template, i);
      if (end < 0) continue; // "$x", "$" a fine stringa: letterali
      long n = groupNumber(template, i + 1, end);
      if (n > groups) {
        return "Invalid replacement group $" + n
            + " (the regular expression has " + groups
            + (groups == 1 ? " group)" : " groups)");
      }
      i = end - 1;
    }
    return null;
  }

  /** True quando il template contiene almeno un riferimento di gruppo. */
  public static boolean hasRefs(String template) {
    if (template == null) return false;
    for (int i = 0; i < template.length(); i++) {
      if (template.charAt(i) != '$') continue;
      if (i + 1 < template.length() && template.charAt(i + 1) == '$') { i++; continue; }
      if (refEnd(template, i) >= 0) return true;
    }
    return false;
  }

  /**
   * Espande il template con i gruppi del match corrente. Un gruppo che non ha
   * partecipato al match vale la stringa vuota. Il chiamante ha gia' validato
   * il template con {@link #error}; un riferimento fuori intervallo viene
   * comunque lasciato letterale invece di lanciare (mai un crash sull'EDT).
   */
  public static String apply(String template, Matcher m) {
    if (template == null || template.isEmpty()) return "";
    StringBuilder out = new StringBuilder(template.length());
    for (int i = 0; i < template.length(); i++) {
      char c = template.charAt(i);
      if (c != '$') { out.append(c); continue; }
      if (i + 1 < template.length() && template.charAt(i + 1) == '$') {
        out.append('$');
        i++;
        continue;
      }
      int end = refEnd(template, i);
      if (end < 0) { out.append('$'); continue; }
      long n = groupNumber(template, i + 1, end);
      if (n <= m.groupCount()) {
        String g = m.group((int) n);
        if (g != null) out.append(g);
      } else {
        out.append(template, i, end); // difensivo: il parse lo ha gia' rifiutato
      }
      i = end - 1;
    }
    return out.toString();
  }

  /**
   * Fine (esclusa) delle cifre di un riferimento che inizia dopo il {@code $}
   * in {@code i}, oppure -1 quando il {@code $} e' letterale ({@code $$},
   * {@code $x}, {@code $} finale).
   */
  private static int refEnd(String template, int i) {
    int j = i + 1;
    if (j >= template.length() || template.charAt(j) == '$') return -1;
    int start = j;
    while (j < template.length() && Character.isDigit(template.charAt(j))) j++;
    return j == start ? -1 : j;
  }

  /** Numero del gruppo, saturato per non traboccare su template patologici. */
  private static long groupNumber(String template, int from, int to) {
    long n = 0;
    for (int k = from; k < to; k++) {
      n = n * 10 + (template.charAt(k) - '0');
      if (n > Integer.MAX_VALUE) return Long.MAX_VALUE;
    }
    return n;
  }
}
