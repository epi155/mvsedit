package mvsedit.edit;

import mvsedit.charset.CharsetContext;
import mvsedit.charset.CharsetRules;
import mvsedit.charset.FixedCharsets;

import java.nio.charset.Charset;
import java.util.List;

/**
 * Operandi del comando primario {@code COPY} secondo il manuale z/OS ISPF:
 *
 * <pre>
 * COPY [path] [AFTER | BEFORE label] [CHARSET nome]
 * </pre>
 *
 * <p>Il comando copia un file <b>dentro</b> il contenuto che si sta editando
 * (come ISPF: {@code COPY} non salva, aggiunge righe al buffer). La
 * destinazione e' una label ({@code AFTER}/{@code BEFORE}) oppure una marca di
 * prefisso {@code A}/{@code B}; su un buffer vuoto non serve. Il charset e'
 * quello con cui si legge il file di origine ed e' testuale: i record fissi
 * restano un formato del buffer di destinazione, non dell'operando.
 *
 * <p>Parser puro e headless-testabile: la risoluzione del path e la lettura del
 * file restano al controller.
 */
public final class CopySpec {
  /** Path come digitato (apici compresi), null quando manca. */
  public String path;
  /** True quando {@link #label} e' stato specificato. */
  public boolean targetSet;
  /** True per {@code BEFORE}, false per {@code AFTER}. */
  public boolean before;
  /** Label di destinazione come digitata, null quando manca. */
  public String label;
  /** Nome del charset come digitato, null quando manca. */
  public String charsetName;
  /** Charset risolto, null quando non c'e' un CHARSET esplicito. */
  public Charset charset;
  /** Messaggio d'errore (inglese), null quando gli operandi sono validi. */
  public String error;

  public static CopySpec parse(List<String> args) {
    CopySpec s = new CopySpec();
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
      if (up.equals("AFTER") || up.equals("BEFORE")) {
        if (s.targetSet) {
          s.error = "COPY takes one AFTER/BEFORE destination";
          return s;
        }
        if (i + 1 >= args.size()) {
          s.error = "COPY " + up + " needs a label";
          return s;
        }
        s.targetSet = true;
        s.before = up.equals("BEFORE");
        s.label = args.get(++i);
        continue;
      }
      if (up.equals("ASCII") || up.equals("EBCDIC") || up.equals("UTF8")) {
        s.error = "Use CHARSET name: ASCII, EBCDIC and UTF8 are families";
        return s;
      }
      if (s.path != null) {
        s.error = "COPY takes one file name";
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
        s.error = "Charset " + s.charset.name() + " cannot be used to read a text file";
      }
    }
    return s;
  }

  /** True quando non ci sono errori. */
  public boolean ok() { return error == null; }
}
