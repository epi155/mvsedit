package mvsedit.edit;

import mvsedit.charset.FixedCharsets;

import java.nio.charset.Charset;
import java.util.List;

/**
 * Operandi dei comandi primari {@code CREATE} e {@code REPLACE}:
 *
 * <pre>
 * CREATE  [path] [labela labelb] [CHARSET nome]
 * REPLACE [path] [labela labelb] [CHARSET nome]
 * </pre>
 *
 * <p>Scrivono le righe selezionate (le due label oppure le marche di prefisso
 * {@code C}/{@code M}) in un file; senza selezioni vale l'intero buffer, come
 * {@code CUT}. {@code CREATE} fallisce se il target esiste, {@code REPLACE}
 * lo sostituisce (o lo crea). Il charset e' quello di scrittura del file di
 * destinazione; la validita' rispetto al formato (testo o record fissi) la
 * controlla il controller, che conosce il tab.
 *
 * <p>Parser puro e headless-testabile.
 */
public final class CreateSpec {
  /** Path come digitato (apici compresi), null quando manca. */
  public String path;
  /** Prima label del range come digitata, null quando manca. */
  public String posa;
  /** Seconda label del range come digitata, null quando manca. */
  public String posb;
  /** Nome del charset come digitato, null quando manca. */
  public String charsetName;
  /** Charset risolto, null quando non c'e' un CHARSET esplicito. */
  public Charset charset;
  /** Messaggio d'errore (inglese), null quando gli operandi sono validi. */
  public String error;

  public static CreateSpec parse(List<String> args) {
    CreateSpec s = new CreateSpec();
    if (args == null) return s;
    for (int i = 0; i < args.size(); i++) {
      String a = args.get(i);
      if (a == null || a.trim().isEmpty()) continue;
      String up = a.toUpperCase(java.util.Locale.ROOT);
      if (up.equals("CHARSET")) {
        if (s.charsetName != null) {
          s.error = "CHARSET given twice";
          return s;
        }
        if (i + 1 >= args.size()) {
          s.error = "CHARSET needs a name";
          return s;
        }
        s.charsetName = args.get(++i);
        continue;
      }
      if (up.equals("ASCII") || up.equals("EBCDIC") || up.equals("UTF8")) {
        s.error = "Use CHARSET name: ASCII, EBCDIC and UTF8 are families";
        return s;
      }
      if (isPosition(a)) {
        if (s.posa == null) s.posa = a;
        else if (s.posb == null) s.posb = a;
        else { s.error = "CREATE/REPLACE takes at most two labels"; return s; }
        continue;
      }
      if (s.path != null) {
        s.error = "CREATE/REPLACE takes one file name";
        return s;
      }
      s.path = a;
    }
    if ((s.posa == null) != (s.posb == null)) {
      s.error = "CREATE/REPLACE needs two labels (labela labelb)";
      return s;
    }
    if (s.charsetName != null) {
      s.charset = FixedCharsets.anyFromName(s.charsetName);
      if (s.charset == null) {
        s.error = "Unknown charset '" + s.charsetName + "'";
      }
    }
    return s;
  }

  /** Un operando e' una posizione se e' una label (punto) o un numero di riga. */
  static boolean isPosition(String t) {
    return t.startsWith(".") || t.matches("\\d+");
  }

  /** True quando non ci sono errori. */
  public boolean ok() { return error == null; }
}
