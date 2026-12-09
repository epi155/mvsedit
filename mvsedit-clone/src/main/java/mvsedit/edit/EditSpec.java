package mvsedit.edit;

import mvsedit.charset.CharsetContext;
import mvsedit.charset.CharsetRules;
import mvsedit.charset.FixedCharsets;
import mvsedit.model.Buffer;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * Operandi di {@code EDIT} e {@code VIEW}:
 *
 * <pre>
 * EDIT [path] [V|VB|F|FB][n] [CHARSET nome]
 * VIEW [path] [V|VB|F|FB][n] [CHARSET nome]
 * </pre>
 *
 * <p>Il formato segue la sintassi di {@code START}: {@code V}/{@code VB}
 * forza il testo, {@code F}/{@code FB} i record fissi, con LRECL 80 quando il
 * numero e' omesso. Il suffisso {@code B} e' l'eredita' della sintassi di
 * definizione dei file sul mainframe e non ha effetto; l'LRECL puo' essere
 * attaccato al formato ({@code V80}, {@code FB1024}) o separato da uno spazio.
 * Senza formato il comando resta <b>testuale</b>: a differenza di {@code
 * START}, {@code EDIT foo} non eredita i record fissi dal tab attivo.
 *
 * <p>Un token di formato che contiene cifre e' sempre un formato. {@code
 * F}/{@code V}/{@code FB}/{@code VB} da soli sono il nome di un file e
 * diventano formato solo quando c'e' un altro operando (un path o {@code
 * CHARSET}); un file che si chiama come un token di formato si apre fra apici
 * ({@code EDIT 'f80'}) o con {@code ./}.
 *
 * <p>Il charset esplicito segue le regole del formato risultante: testo = un
 * charset di <i>Charset File</i> ({@link CharsetRules#selectable} con contesto
 * FILE, quindi niente EBCDIC/UTF-16/stateful), record fissi = single-byte
 * biunivoco con il base EBCDIC del gruppo A sostituito dalla variante {@code
 * -B} ({@link FixedCharsets#fixedValue}). Senza {@code CHARSET} il charset
 * ereditato viene rivalidato allo stesso modo, come in {@code START}: un
 * valore non ammesso e' un errore, mai un fallback silenzioso.
 *
 * <p>Parser puro e headless-testabile: la risoluzione del path e l'apertura
 * restano al controller.
 */
public final class EditSpec {
  /** LRECL proposto quando F/FB lo omettono (lo stesso di Open Special). */
  public static final int DEFAULT_LRECL = 80;

  /** Path come digitato (apici compresi), null quando manca. */
  public String path;
  /** Nome del charset come digitato, null quando manca. */
  public String charsetName;
  /** LRECL esplicito, null quando manca. */
  public Integer lrecl;
  /** True quando il formato richiesto e' a record fissi. */
  public boolean fixed;
  /** True quando V/VB/F/FB e' stato digitato (anche senza LRECL). */
  public boolean formatGiven;
  /** Messaggio d'errore (inglese), null quando gli operandi sono validi. */
  public String error;

  public static EditSpec parse(List<String> args) {
    EditSpec s = new EditSpec();
    if (args == null) return s;
    List<String> toks = new ArrayList<>();
    for (String a : args) {
      if (a != null && !a.trim().isEmpty()) toks.add(a.trim());
    }

    // CHARSET puo' stare prima o dopo path e formato: lo si estrae subito,
    // cosi' il resto si legge come [path] [formato] senza casi speciali.
    List<String> rest = new ArrayList<>();
    for (int i = 0; i < toks.size(); i++) {
      String a = toks.get(i);
      if (a.equalsIgnoreCase("CHARSET")) {
        if (s.charsetName != null) {
          s.error = "CHARSET given twice";
          return s;
        }
        if (i + 1 >= toks.size()) {
          s.error = "CHARSET needs a name";
          return s;
        }
        s.charsetName = toks.get(++i);
        continue;
      }
      rest.add(a);
    }

    int fmtIndex = -1;
    Fmt fmt = null;
    for (int i = 0; i < rest.size(); i++) {
      Fmt f = formatToken(rest.get(i));
      if (f == null) continue;
      // "F", "V", "FB", "VB" da soli sono il nome di un file: diventano un
      // formato solo quando c'e' un altro operando (path o CHARSET).
      if (f.digits.isEmpty() && rest.size() < 2 && s.charsetName == null) continue;
      if (fmt != null) {
        s.error = "Format given twice";
        return s;
      }
      fmt = f;
      fmtIndex = i;
    }

    List<String> operand = new ArrayList<>(rest);
    if (fmt != null) {
      s.fixed = fmt.fixed;
      s.formatGiven = true;
      operand.remove(fmtIndex);

      String raw = null;
      if (!fmt.digits.isEmpty()) {
        raw = fmt.digits;
      } else if (fmtIndex < rest.size() - 1 && isNumber(rest.get(fmtIndex + 1))) {
        // il numero separato segue il formato: dopo la rimozione del formato
        // occupa lo stesso indice
        raw = operand.remove(fmtIndex);
      }
      if (raw != null) {
        Integer n = parseLrecl(raw);
        if (n == null) {
          s.error = "Invalid LRECL '" + raw + "' (1.." + Integer.MAX_VALUE + ")";
          return s;
        }
        if (fmt.fixed && n > Buffer.MAX_FIXED_LRECL) {
          s.error = "Invalid LRECL '" + raw + "' (1.." + Buffer.MAX_FIXED_LRECL + ")";
          return s;
        }
        s.lrecl = n;
      }
    }

    if (operand.size() > 1) {
      s.error = "Only one file name is allowed";
      return s;
    }
    if (!operand.isEmpty()) s.path = operand.get(0);
    return s;
  }

  /**
   * Applica formato, LRECL e regole del charset.
   *
   * @param textDefault charset ereditato da un'apertura testuale (mai null in
   *                    pratica)
   * @param fixedDefault charset ereditato da un'apertura a record fissi (il
   *                    charset di lettura di un tab fixed, altrimenti {@code
   *                    Charset File}); mai null in pratica
   */
  public Resolved resolve(String textDefault, String fixedDefault) {
    if (error != null) return Resolved.failed(error);

    int n = lrecl != null ? lrecl : (fixed ? DEFAULT_LRECL : 0);
    if (fixed && (n < 1 || n > Buffer.MAX_FIXED_LRECL))
      return Resolved.failed("Invalid LRECL '" + n + "' (1.." + Buffer.MAX_FIXED_LRECL + ")");

    String name = charsetName != null ? charsetName : (fixed ? fixedDefault : textDefault);
    if (name == null || name.trim().isEmpty()) name = "UTF-8";
    Charset any = FixedCharsets.anyFromName(name);
    if (any == null) return Resolved.failed("Unknown charset '" + name + "'");

    if (fixed) {
      Charset cs = FixedCharsets.fixedValue(name);
      if (cs == null) {
        return Resolved.failed("Charset " + any.name() + " is not valid for fixed records");
      }
      return new Resolved(true, n, cs, null);
    }
    if (!CharsetRules.selectable(CharsetContext.FILE, any)) {
      return Resolved.failed("Charset " + any.name() + " is not valid for text");
    }
    return new Resolved(false, n, any, null);
  }

  /** True quando non ci sono errori di sintassi. */
  public boolean ok() { return error == null; }

  /** Formato, LRECL e charset effettivi del nuovo tab. */
  public static final class Resolved {
    public final boolean fixed;
    /** LRECL per i record fissi; per il testo e' l'eventuale Vn (non usato). */
    public final int lrecl;
    /** null solo quando {@link #ok()} e' false. */
    public final Charset charset;
    public final String error;

    private Resolved(boolean fixed, int lrecl, Charset charset, String error) {
      this.fixed = fixed;
      this.lrecl = lrecl;
      this.charset = charset;
      this.error = error;
    }

    private static Resolved failed(String error) {
      return new Resolved(false, DEFAULT_LRECL, null, error);
    }

    public boolean ok() { return error == null; }

    /** Descrizione per la status bar: {@code TEXT 0 UTF-8}. */
    public String describe() {
      return (fixed ? "FIXED " : "TEXT ") + lrecl + " "
          + (charset == null ? "" : charset.name());
    }
  }

  private static final class Fmt {
    final boolean fixed;
    /** Cifre attaccate al formato ({@code V80}); vuoto quando non ci sono. */
    final String digits;

    Fmt(boolean fixed, String digits) {
      this.fixed = fixed;
      this.digits = digits;
    }
  }

  /** {@code [FV]B?(\d*)} (case-insensitive), null per ogni altro token. */
  private static Fmt formatToken(String tok) {
    if (tok == null || tok.isEmpty()) return null;
    char f = tok.charAt(0);
    boolean fixed;
    if (f == 'F' || f == 'f') fixed = true;
    else if (f == 'V' || f == 'v') fixed = false;
    else return null;
    int i = 1;
    if (i < tok.length() && (tok.charAt(i) == 'B' || tok.charAt(i) == 'b')) i++;
    String digits = tok.substring(i);
    if (!digits.isEmpty() && !isNumber(digits)) return null;
    return new Fmt(fixed, digits);
  }

  private static boolean isNumber(String s) {
    if (s == null || s.isEmpty()) return false;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c < '0' || c > '9') return false;
    }
    return true;
  }

  /** Intero &gt; 0, oppure null (0, overflow e testo non numerico). */
  private static Integer parseLrecl(String raw) {
    try {
      int n = Integer.parseInt(raw);
      return n > 0 ? n : null;
    } catch (NumberFormatException e) {
      return null;
    }
  }
}
