package mvsedit.install;

import java.nio.file.Path;

/**
 * Blocco {@code PATH} nei profili di shell (Linux {@code ~/.profile}, macOS
 * {@code ~/.zprofile}).
 *
 * <p>Il percorso e' quotato con apici singoli POSIX, quindi spazi, {@code $},
 * backtick e apici non vengono interpretati dalla shell. Il blocco ha un
 * marcatore di inizio e uno di fine; la rimozione toglie solo quel blocco e
 * lascia intatto il resto del profilo. Accetta anche il blocco delle versioni
 * precedenti (senza marcatore di fine). Puro e headless-testabile.
 */
final class ShellProfile {
  static final String START = "# mvsedit-bin";
  static final String END = "# mvsedit-bin end";

  private ShellProfile() {}

  /** Aggiunge il blocco se non c'e' gia' quello per {@code dir}. */
  static String add(String content, Path dir) {
    String c = content == null ? "" : content;
    String q = quote(dir.toString());
    if (hasBlockFor(c, q, dir.toString())) return c;
    c = removeAll(c);
    return c + block(dir);
  }

  /** Rimuove solo il blocco che punta a {@code dir}. */
  static String remove(String content, Path dir) {
    return removeMatching(content == null ? "" : content, quote(dir.toString()), dir.toString());
  }

  /** Il blocco completo, con una riga vuota di separazione davanti. */
  static String block(Path dir) {
    return "\n" + START + "\n"
        + "mvsedit_bin=" + quote(dir.toString()) + "\n"
        + "case \":$PATH:\" in\n"
        + "  *\":$mvsedit_bin:\"*) ;;\n"
        + "  *) export PATH=\"$mvsedit_bin:$PATH\" ;;\n"
        + "esac\n"
        + END + "\n";
  }

  /** Quoting POSIX: {@code '} diventa {@code '\''}. */
  static String quote(String s) {
    return "'" + (s == null ? "" : s).replace("'", "'\\''") + "'";
  }

  private static boolean hasBlockFor(String content, String quoted, String plain) {
    int start = lineStart(content, START, 0);
    while (start >= 0) {
      int[] range = blockRange(content, start);
      if (range != null) {
        String segment = content.substring(start, range[1]);
        if (segment.contains(quoted) || segment.contains(plain)) return true;
      }
      start = lineStart(content, START, start + START.length());
    }
    return false;
  }

  private static String removeAll(String content) {
    return removeMatching(content, null, null);
  }

  private static String removeMatching(String content, String quoted, String plain) {
    String c = content;
    int start = lineStart(c, START, 0);
    while (start >= 0) {
      int[] range = blockRange(c, start);
      if (range == null) break;
      String segment = c.substring(start, range[1]);
      boolean matches = quoted == null
          || segment.contains(quoted)
          || (plain != null && segment.contains(plain));
      if (matches) {
        c = c.substring(0, range[0]) + c.substring(range[1]);
        start = lineStart(c, START, 0);
      } else {
        start = lineStart(c, START, start + START.length());
      }
    }
    return c;
  }

  /**
   * Fine del blocco che inizia a {@code start}: il marcatore di fine, oppure
   * il primo {@code esac} per i profili scritti dalle versioni precedenti.
   * Restituisce {inizio, dopo-la-fine}; null se il blocco e' incompleto.
   *
   * <p>La riga vuota di separazione che {@link #block} mette davanti al
   * marcatore fa parte del blocco: viene rimossa insieme a lui solo quando e'
   * davvero una riga vuota (due {@code \n} consecutivi), mai il fine riga
   * della riga precedente.
   */
  private static int[] blockRange(String c, int start) {
    int from = start + START.length();
    int nextStart = lineStart(c, START, from);
    int end = lineStart(c, END, from);
    if (end >= 0 && (nextStart < 0 || end < nextStart)) {
      int after = end + END.length();
      if (after < c.length() && c.charAt(after) == '\r') after++;
      if (after < c.length() && c.charAt(after) == '\n') after++;
      return new int[] { separatorStart(c, start), after };
    }
    int esac = c.indexOf("esac\n", from);
    if (esac < 0) return null;
    return new int[] { separatorStart(c, start), esac + "esac\n".length() };
  }

  /** Inizio del blocco, includendo la riga vuota che lo precede. */
  private static int separatorStart(String c, int start) {
    if (start > 0 && c.charAt(start - 1) == '\n'
        && (start == 1 || c.charAt(start - 2) == '\n')) return start - 1;
    return start;
  }

  /** Indice dell'inizio della riga esattamente uguale a {@code line}. */
  private static int lineStart(String c, String line, int from) {
    int i = c.indexOf(line, from);
    while (i >= 0) {
      boolean atStart = i == 0 || c.charAt(i - 1) == '\n';
      int end = i + line.length();
      boolean atEnd = end == c.length() || c.charAt(end) == '\n' || c.charAt(end) == '\r';
      if (atStart && atEnd) return i;
      i = c.indexOf(line, i + 1);
    }
    return -1;
  }
}
