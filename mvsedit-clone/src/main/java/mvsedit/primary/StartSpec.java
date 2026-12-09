package mvsedit.primary;

import mvsedit.charset.CharsetContext;
import mvsedit.charset.CharsetRules;
import mvsedit.charset.FixedCharsets;
import mvsedit.model.Buffer;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * Operandi del comando primario START (estensione del clone, non ISPF):
 *
 * <pre>
 * START [FB [n]] [charset]
 * </pre>
 *
 * <p>Apre un nuovo tab vuoto nella finestra corrente. Senza argomenti il tab
 * eredita formato (testo o record fissi), LRECL e charset dal tab attivo;
 * {@code V}/{@code VB} forza il formato testuale e {@code F}/{@code FB} i
 * record fissi, con LRECL 80 quando il numero e' omesso. Il suffisso {@code B}
 * e' l'eredita' della sintassi di definizione dei file sul mainframe e non ha
 * effetto. Il LRECL puo' essere attaccato al formato ({@code V80}, {@code FB1024})
 * o separato da uno spazio.
 *
 * <p>Il charset esplicito segue le regole del formato risultante: testo = un
 * charset di <i>Charset File</i> ({@link CharsetRules#selectable} con contesto
 * FILE, quindi niente EBCDIC/UTF-16/stateful), record fissi = single-byte
 * biunivoco con il base EBCDIC del gruppo A sostituito dalla variante
 * {@code -B} ({@link FixedCharsets#fixedValue}). Il charset ereditato viene
 * rivalidato allo stesso modo: per esempio {@code START F} dentro un tab UTF-8
 * e' un errore, non un fallback silenzioso.
 *
 * <p>Classe pura e testabile headless: la creazione del {@code Buffer} e del
 * tab resta al controller.
 */
public final class StartSpec {
  /** LRECL proposto quando V/F lo omettono (lo stesso di Open Special). */
  public static final int DEFAULT_LRECL = 80;

  /** Formato chiesto; {@code INHERIT} quando non c'e' ne' V ne' F. */
  public enum Format { INHERIT, TEXT, FIXED }

  public final Format format;
  /** LRECL esplicito, oppure null quando e' ereditato o va al default. */
  public final Integer lrecl;
  /** Charset esplicito, oppure null quando e' ereditato. */
  public final String charsetName;
  /** Errore di sintassi, null quando il comando e' valido. */
  public final String error;

  private StartSpec(Format format, Integer lrecl, String charsetName, String error) {
    this.format = format;
    this.lrecl = lrecl;
    this.charsetName = charsetName;
    this.error = error;
  }

  /** Operandi gia' divisi da {@link PrimaryParser#parse(String)}. */
  public static StartSpec parse(List<String> args) {
    List<String> toks = new ArrayList<>();
    if (args != null) {
      for (String a : args) {
        if (a != null && !a.trim().isEmpty()) toks.add(a.trim());
      }
    }

    Format format = Format.INHERIT;
    Integer lrecl = null;
    String charset = null;
    String error = null;

    int i = 0;
    Fmt fmt = toks.isEmpty() ? null : formatToken(toks.get(0));
    if (fmt != null) {
      format = fmt.fixed ? Format.FIXED : Format.TEXT;
      i = 1;
      if (!fmt.digits.isEmpty()) {
        lrecl = parseLrecl(fmt.digits);
        if (lrecl == null) error = lreclError(fmt.digits);
        else if (fmt.fixed && lrecl > Buffer.MAX_FIXED_LRECL) error = fixedLreclError(fmt.digits);
      } else if (i < toks.size() && isNumber(toks.get(i))) {
        lrecl = parseLrecl(toks.get(i));
        if (lrecl == null) error = lreclError(toks.get(i));
        else if (fmt.fixed && lrecl > Buffer.MAX_FIXED_LRECL) error = fixedLreclError(toks.get(i));
        i++;
      }
    } else if (!toks.isEmpty() && isNumber(toks.get(0))) {
      // "START 80" non e' un charset: il LRECL da solo non ha formato
      error = "Invalid START: LRECL needs V or F";
    }

    if (error == null && i < toks.size()) {
      charset = toks.get(i);
      i++;
    }
    if (error == null && i < toks.size()) error = "Invalid START (too many operands)";
    return new StartSpec(format, lrecl, charset, error);
  }

  /**
   * Applica ereditarieta' e regole del formato.
   *
   * @param currentFixed formato del tab attivo
   * @param currentLrecl LRECL del tab attivo
   * @param currentCharset charset ereditato (Charset File per il testo, il
   *                       charset dei record per i fixed); mai null in pratica
   */
  public Resolved resolve(boolean currentFixed, int currentLrecl, String currentCharset) {
    if (error != null) return Resolved.failed(error);

    boolean fixed = format == Format.INHERIT ? currentFixed : format == Format.FIXED;
    int n;
    if (lrecl != null) n = lrecl;
    else if (format == Format.INHERIT) n = currentLrecl >= 1 ? currentLrecl : DEFAULT_LRECL;
    else n = DEFAULT_LRECL;

    if (fixed && (n < 1 || n > Buffer.MAX_FIXED_LRECL))
      return Resolved.failed(fixedLreclError(Integer.toString(n)));

    String name = charsetName != null ? charsetName : currentCharset;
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

  /** Risultato risolto: formato, LRECL e charset effettivi del nuovo tab. */
  public static final class Resolved {
    public final boolean fixed;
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

    /** Descrizione per la status bar: {@code TEXT 80 UTF-8}. */
    public String describe() {
      return (fixed ? "FIXED " : "TEXT ") + lrecl + " " + (charset == null ? "" : charset.name());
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

  private static String lreclError(String raw) {
    return "Invalid LRECL '" + raw + "' (1.." + Integer.MAX_VALUE + ")";
  }

  private static String fixedLreclError(String raw) {
    return "Invalid LRECL '" + raw + "' (1.." + Buffer.MAX_FIXED_LRECL + ")";
  }
}
