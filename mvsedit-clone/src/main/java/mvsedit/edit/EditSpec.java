package mvsedit.edit;

import mvsedit.charset.CharsetContext;
import mvsedit.charset.CharsetRules;
import mvsedit.charset.FixedCharsets;

import java.nio.charset.Charset;
import java.util.List;

/**
 * Operandi di {@code EDIT} e {@code VIEW}:
 *
 * <pre>
 * EDIT [path] [CHARSET nome]
 * VIEW [path] [CHARSET nome]
 * </pre>
 *
 * <p>Il path puo' essere tra apici (spazi inclusi); {@code CHARSET} puo'
 * comparire prima o dopo, ma una volta sola. Il charset e' quello di lettura e
 * scrittura del nuovo tab e deve essere un charset testuale selezionabile
 * ({@link CharsetRules#selectable}); i record fissi si scelgono dal pannello
 * <i>Open Special</i>, non da questi comandi.
 *
 * <p>Parser puro e headless-testabile: la risoluzione del path e l'apertura
 * restano al controller.
 */
public final class EditSpec {
  /** Path come digitato (apici compresi), null quando manca. */
  public String path;
  /** Nome del charset come digitato, null quando manca. */
  public String charsetName;
  /** Charset risolto, null quando non c'e' un CHARSET esplicito. */
  public Charset charset;
  /** Messaggio d'errore (inglese), null quando gli operandi sono validi. */
  public String error;

  public static EditSpec parse(List<String> args) {
    EditSpec s = new EditSpec();
    if (args == null) return s;
    for (int i = 0; i < args.size(); i++) {
      String a = args.get(i);
      if (a == null || a.trim().isEmpty()) continue;
      if (a.equalsIgnoreCase("CHARSET")) {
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
      if (s.path != null) {
        s.error = "Only one file name is allowed";
        return s;
      }
      s.path = a;
    }
    if (s.charsetName != null) {
      s.charset = FixedCharsets.anyFromName(s.charsetName);
      if (s.charset == null) {
        s.error = "Unknown charset '" + s.charsetName + "'";
        return s;
      }
      if (!CharsetRules.selectable(CharsetContext.FILE, s.charset)) {
        s.error = "Charset " + s.charset.name()
            + " cannot be used for text (choose a text charset, or use Open Special for fixed records)";
      }
    }
    return s;
  }

  /** True quando non ci sono errori. */
  public boolean ok() { return error == null; }
}
