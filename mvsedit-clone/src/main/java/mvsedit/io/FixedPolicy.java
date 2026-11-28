package mvsedit.io;

import mvsedit.charset.BijectiveCharsets;
import mvsedit.charset.EbcdicOneToOne;
import mvsedit.charset.EbcdicVariants;
import mvsedit.io.view.OpenPolicy;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Politica di apertura di un file a <b>record fissi</b> ({@code --lrecl}).
 *
 * <p>Senza {@code --view}, il charset richiesto decide il modo:
 * <ol>
 *   <li>biunivoco &rarr; EDIT con quel charset;</li>
 *   <li>EBCDIC del gruppo A con variante {@code -B} (es. {@code IBM037}
 *       &rarr; {@code IBM037-B}) &rarr; EDIT con la variante, con notifica;</li>
 *   <li>ogni altro single-byte &rarr; VIEW con il charset originale, con
 *       notifica.</li>
 * </ol>
 *
 * <p>Un file troppo grande per l'EDIT apre in VIEW con lo stesso charset
 * <b>byte-fedele</b> (per un base EBCDIC del gruppo A la variante {@code -B},
 * non il base). {@code --view} forza la sola lettura senza conversione di
 * modalita', ma il charset resta quello byte-fedele. Classe pura e
 * headless-testabile.
 */
public final class FixedPolicy {
  private FixedPolicy() {}

  /** Esito della politica: modo, charset di lettura e messaggio di apertura. */
  public static final class Plan {
    /** True = EDIT in memoria, false = VIEW a record fissi. */
    public final boolean edit;
    /** True = charset modificabile ma file troppo grande: candidato all'EDIT su disco. */
    public final boolean disk;
    /** Charset effettivo (puo' essere la variante {@code -B}). */
    public final Charset readCharset;
    /** Charset passato sulla riga di comando, risolto a ISO-8859-1 se assente. */
    public final Charset originalCharset;
    /** Notifica per la status bar, "" quando non serve. */
    public final String notice;

    Plan(boolean edit, Charset readCharset, Charset originalCharset, String notice) {
      this(edit, false, readCharset, originalCharset, notice);
    }

    Plan(boolean edit, boolean disk, Charset readCharset, Charset originalCharset,
         String notice) {
      this.edit = edit;
      this.disk = disk;
      this.readCharset = readCharset;
      this.originalCharset = originalCharset;
      this.notice = notice == null ? "" : notice;
    }
  }

  /** Scelta del charset e del modo, senza guardare la dimensione del file. */
  public static Plan choose(Charset requested, boolean forceView) {
    Charset original = requested == null ? StandardCharsets.ISO_8859_1 : requested;
    // Il charset di lettura e' sempre quello byte-fedele: un base EBCDIC del
    // gruppo A usa la variante -B anche in VIEW, cosi' l'EDIT non cambia
    // interpretazione rispetto alla sola lettura.
    Charset read = byteFaithful(original);
    String conversion = read.equals(original) ? ""
        : original.name() + " is not one-to-one: fixed records use " + read.name();
    if (forceView) return new Plan(false, read, original, conversion);
    if (BijectiveCharsets.isOneToOne(original))
      return new Plan(true, original, original, "");
    if (!read.equals(original))
      return new Plan(true, read, original, conversion);
    return new Plan(false, original, original,
        "Opened in VIEW: " + original.name() + " is not one-to-one");
  }

  /**
   * Il charset byte-fedele per i record: se il richiesto non e' biunivoco ma e'
   * un base EBCDIC del gruppo A con variante {@code -B} biunivoca, restituisce
   * la variante; altrimenti il charset richiesto.
   */
  private static Charset byteFaithful(Charset cs) {
    if (BijectiveCharsets.isOneToOne(cs)) return cs;
    String base = EbcdicVariants.canonicalBase(cs.name());
    if (base == null) return cs;
    try {
      Charset variant = Charset.forName(base + EbcdicOneToOne.SUFFIX);
      return BijectiveCharsets.isOneToOne(variant) ? variant : cs;
    } catch (Exception e) {
      return cs;
    }
  }

  /** Scelta completa: aggiunge la soglia di memoria (file troppo grande &rarr; VIEW). */
  public static Plan forFile(Path file, Charset requested, boolean forceView, int lrecl,
      long maxHeap) throws IOException {
    Plan p = choose(requested, forceView);
    if (!p.edit) return p;
    OpenPolicy.Decision d = OpenPolicy.decideFixedFor(file, lrecl, maxHeap);
    if (d.mode == OpenPolicy.Mode.EDIT) return p;
    // charset modificabile ma file troppo grande: EDIT su disco se lo swap basta,
    // altrimenti VIEW (decide il chiamante, che conosce la cartella di swap)
    return new Plan(false, true, p.readCharset, p.originalCharset,
        "Opened in VIEW: file too large for EDIT");
  }
}
