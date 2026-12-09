package mvsedit.control;

import mvsedit.charset.BijectiveCharsets;
import mvsedit.charset.CharsetContext;
import mvsedit.charset.CharsetRules;
import mvsedit.charset.FixedCharsets;
import mvsedit.model.Buffer;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * Scelte del popup <i>Open Special</i>: View, Fixed, LRECL e charset.
 *
 * <p>La classe e' pura e headless-testabile: il dialog Swing si limita a
 * raccogliere i valori e a mostrare il messaggio d'errore. Le regole sono:
 *
 * <ul>
 *   <li>{@code Fixed} spento: file testuale, LRECL ignorato; la combo e' la
 *       sola lista <i>Charset File</i> e un charset single-byte non biunivoco
 *       produce {@link #warning} per la status bar;</li>
 *   <li>{@code Fixed} acceso: record di byte, quindi LRECL intero fra 1 e
 *       {@link Buffer#MAX_FIXED_LRECL} e charset obbligatoriamente single-byte
 *       e <b>biunivoco</b>; le voci non
 *       ammesse vengono rimosse e gli EBCDIC del gruppo A sostituiti dalla
 *       variante {@code -B};</li>
 *   <li>{@code View} acceso forza la sola lettura.</li>
 * </ul>
 */
public final class OpenSpecialOptions {
  /** Valore proposto quando si attiva <i>Fixed</i>. */
  public static final int DEFAULT_LRECL = 80;

  /** Checkbox View: forza la sola lettura. */
  public final boolean view;
  /** Checkbox Fixed: il file e' una sequenza di record di {@link #lrecl} byte. */
  public final boolean fixed;
  /** LRECL effettivo (0 quando Fixed e' spento). */
  public final int lrecl;
  /** Nome canonico del charset di lettura/scrittura. */
  public final String charset;
  /** Chiave del messaggio d'errore, null quando le scelte sono valide. */
  public final String errorKey;
  /** Argomento del messaggio d'errore (nome del charset). */
  public final String errorArg;
  /** Avviso per la status bar, "" quando non serve. */
  public final String warning;

  private final Charset charsetValue;

  private OpenSpecialOptions(boolean view, boolean fixed, int lrecl, Charset charset,
                             String errorKey, String errorArg, String warning) {
    this.view = view;
    this.fixed = fixed;
    this.lrecl = lrecl;
    this.charsetValue = charset;
    this.charset = charset == null ? "" : charset.name();
    this.errorKey = errorKey;
    this.errorArg = errorArg == null ? "" : errorArg;
    this.warning = warning == null ? "" : warning;
  }

  /** True quando il dialog puo' chiudersi e aprire il file. */
  public boolean ok() { return errorKey == null; }

  /**
   * Copia con un avviso aggiuntivo per la status bar, accodato a quello del
   * charset ({@code " - "}). Serve alla VIEW aperta su un file che un altro
   * tab sta gia' modificando. Un avviso vuoto restituisce {@code this}.
   */
  public OpenSpecialOptions withWarning(String extra) {
    String w = extra == null ? "" : extra.trim();
    if (w.isEmpty()) return this;
    String merged = warning.isEmpty() ? w : warning + " - " + w;
    return new OpenSpecialOptions(view, fixed, lrecl, charsetValue, errorKey, errorArg, merged);
  }

  /** Il charset scelto; null solo quando {@link #ok()} e' false. */
  public Charset charsetValue() { return charsetValue; }

  /**
   * Valida le scelte del dialog.
   *
   * @param lreclText il testo del campo LRECL (ignorato con Fixed spento)
   * @param charsetName la voce scelta nella combo
   */
  public static OpenSpecialOptions of(boolean view, boolean fixed, String lreclText,
                                      String charsetName) {
    String name = charsetName == null ? "" : charsetName.trim();
    Charset cs = charset(name);
    if (cs == null) return new OpenSpecialOptions(view, fixed, 0, null,
        "open.special.charset.invalid", name, "");
    if (!fixed) {
      return new OpenSpecialOptions(view, false, 0, cs, null, "", textWarning(cs));
    }
    Integer n = parseLrecl(lreclText);
    if (n == null) return new OpenSpecialOptions(view, true, 0, cs,
        "open.special.lrecl.invalid", "", "");
    if (!isFixedCharset(cs.name())) return new OpenSpecialOptions(view, true, n, cs,
        "open.special.oneToOne", cs.name(), "");
    return new OpenSpecialOptions(view, true, n, fixedCharsetValue(cs.name()), null, "", "");
  }

  /** LRECL fisso valido: intero fra 1 e {@link Buffer#MAX_FIXED_LRECL}, altrimenti null. */
  public static Integer parseLrecl(String text) {
    if (text == null) return null;
    String t = text.trim();
    if (t.isEmpty()) return null;
    try {
      int n = Integer.parseInt(t);
      return n >= 1 && n <= Buffer.MAX_FIXED_LRECL ? n : null;
    } catch (NumberFormatException e) {
      return null;
    }
  }

  /**
   * Voci della combo testuale: la sola lista di <i>Charset File</i>, senza
   * duplicati (case-insensitive). Il menu Hex non partecipa.
   */
  public static List<String> textCharsetNames(List<String> fileNames) {
    List<String> out = new ArrayList<>();
    addNames(out, fileNames);
    return out;
  }

  /**
   * Voci della combo con <i>Fixed</i> acceso: unione di <i>Charset File</i> e
   * <i>Charset Hex</i> sanificata sui soli charset single-byte biunivoci. Un
   * EBCDIC del gruppo A non biunivoco e' sostituito dalla variante {@code -B};
   * gli altri charset non ammessi sono rimossi. L'ordine e' quello dell'unione,
   * senza duplicati.
   */
  public static List<String> fixedCharsetNames(List<String> fileNames, List<String> hexNames) {
    List<String> out = new ArrayList<>();
    for (String name : charsetNames(fileNames, hexNames)) {
      String mapped = fixedCharset(name);
      if (mapped != null && !containsName(out, mapped)) out.add(mapped);
    }
    return out;
  }

  /**
   * Default della combo con <i>Fixed</i> acceso: il charset attivo di
   * <i>Charset File</i> se, dopo la stessa normalizzazione, e' ancora in lista;
   * altrimenti il primo della lista sanificata (null se la lista e' vuota).
   */
  public static String defaultFixedCharset(List<String> fixedNames, String activeFile) {
    if (fixedNames == null || fixedNames.isEmpty()) return null;
    String mapped = fixedCharset(activeFile);
    if (mapped != null && containsName(fixedNames, mapped)) return mapped;
    return fixedNames.get(0);
  }

  /** True quando il nome e' una voce ammessa da <i>Fixed</i>. */
  public static boolean isFixedCharset(String name) {
    return fixedCharset(name) != null;
  }

  /**
   * Nome canonico per <i>Fixed</i>: quello richiesto se gia' ammesso, la
   * variante EBCDIC {@code -B} se esiste, altrimenti null. Serve al pannello
   * per selezionare un charset esplicito che non e' ancora nelle liste salvate.
   */
  public static String fixedCharsetName(String name) {
    return fixedCharset(name);
  }

  /**
   * Nome canonico per il testo: quello richiesto se e' un charset di
   * <i>Charset File</i>, altrimenti null (EBCDIC, UTF-16 e gli stateful non
   * sono ammessi). Serve al pannello per selezionare un {@code CHARSET}
   * esplicito che non e' ancora nelle liste salvate.
   */
  public static String textCharsetName(String name) {
    Charset cs = charset(name);
    return cs != null && CharsetRules.selectable(CharsetContext.FILE, cs)
        ? cs.name() : null;
  }

  /**
   * Avviso per un charset di testo single-byte ma non biunivoco: il salvataggio
   * puo' riscrivere i byte originali. Vuoto per i multibyte (UTF-8 compreso).
   */
  public static String textWarning(Charset cs) {
    if (cs != null && CharsetRules.isSingleByte(cs) && !BijectiveCharsets.isOneToOne(cs))
      return "TEXT: " + cs.name() + " is not one-to-one - saving may rewrite bytes";
    return "";
  }

  /**
   * Voci dell'unione: prima la lista di <i>Charset File</i>, poi quelle
   * presenti solo in <i>Charset Hex</i>, senza duplicati (case-insensitive).
   */
  public static List<String> charsetNames(List<String> fileNames, List<String> hexNames) {
    List<String> out = new ArrayList<>();
    addNames(out, fileNames);
    addNames(out, hexNames);
    return out;
  }

  private static String fixedCharset(String name) {
    Charset cs = fixedCharsetValue(name);
    return cs == null ? null : cs.name();
  }

  /**
   * Il charset effettivo per <i>Fixed</i>: quello richiesto se gia' single-byte
   * biunivoco, altrimenti la variante EBCDIC {@code -B} se esiste ed e'
   * biunivoca; null se il nome non e' ammesso. La regola vive in
   * {@link FixedCharsets} ed e' la stessa della riga di comando.
   */
  private static Charset fixedCharsetValue(String name) {
    return FixedCharsets.fixedValue(name);
  }

  private static boolean containsName(List<String> names, String name) {
    if (names == null || name == null) return false;
    for (String n : names) if (n.equalsIgnoreCase(name)) return true;
    return false;
  }

  private static void addNames(List<String> out, List<String> names) {
    if (names == null) return;
    for (String n : names) {
      if (n == null || n.isEmpty()) continue;
      if (!containsName(out, n)) out.add(n);
    }
  }

  private static Charset charset(String name) {
    if (name == null || name.isEmpty()) return null;
    try {
      return Charset.forName(name);
    } catch (Exception e) {
      return null;
    }
  }
}
