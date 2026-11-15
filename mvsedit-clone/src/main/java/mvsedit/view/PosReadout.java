package mvsedit.view;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Riga/colonna mostrate nella status bar bassa: sempre la posizione <b>vera
 * sul file</b>, 1-based, senza zeri in testa e senza il limite di 6 cifre del
 * prefisso (che tronca a 6). I numeri hanno i separatori delle migliaia della
 * <b>locale di sistema</b> (italiano {@code 12.345}, inglese {@code 12,345},
 * {@code Locale.getDefault()}), cosi' un file da milioni di righe resta
 * leggibile a colpo d'occhio.
 *
 * <p>Le aree del terminale che non sono testo del file mostrano il trattino
 * (em dash, U+2014): la riga di stato superiore, la riga di comando, i marker
 * Top/Bottom of Data, le righe vuote sotto Bottom, le righe virtuali
 * ({@code =COLS>}, {@code =BNDS>}) e la riga dei messaggi "N Line(s) not
 * Displayed". Nel prefisso e sul separatore la riga e' definita ma la colonna
 * no ({@code R/—}); sul testo sono definite entrambe ({@code R/C}). Il tappo
 * (colonna 1) non e' indirizzabile: il cursore non ci arriva mai.
 *
 * <p>Puro e testabile headless.
 */
public final class PosReadout {
  private PosReadout() {}

  /** Em dash: "nessuna posizione sul file" (U+2014). */
  public static final char NONE = '\u2014';

  /** Le aree del terminale in cui puo' stare il cursore. */
  public enum Area {
    /** Riga di stato superiore (titolo). */
    TITLE,
    /** Riga di comando. */
    COMMAND,
    /** Top of Data, Bottom of Data e righe vuote sotto Bottom. */
    MARKER,
    /** Riga virtuale {@code =COLS>} (il righello delle colonne). */
    RULER,
    /** Riga virtuale {@code =BNDS>} (definizione dei confini). */
    BNDS,
    /** Riga virtuale {@code =TABS>} (definizione delle tabulazioni). */
    TABS,
    /** Riga virtuale {@code =MASK>} (definizione della maschera). */
    MASK,
    /** Riga dei messaggi "N Line(s) not Displayed" (run di righe escluse). */
    PLACE,
    /** Prefisso (le 6 celle del comando di riga): riga definita, colonna no. */
    PREFIX,
    /** Separatore (la cella protetta fra prefisso e testo): riga definita, colonna no. */
    SEPARATOR,
    /** Testo del file: riga e colonna. */
    TEXT
  }

  /**
   * Il testo dell'indicatore per una posizione del cursore.
   *
   * @param area area del terminale
   * @param row riga VERA del file (1-based, lo stesso numero del prefisso)
   * @param col colonna del file (1-based); ignorata fuori dal testo
   */
  public static String of(Area area, int row, int col) {
    if (area == null) return none();
    switch (area) {
      case PREFIX:
      case SEPARATOR:
        return rowOnly(row);
      case TEXT:
        return rowCol(row, col);
      default:
        return none();
    }
  }

  /** {@code —/—}: nessuna posizione sul file. */
  public static String none() { return NONE + "/" + NONE; }

  /** {@code R/—}: riga del file, colonna indefinita. */
  public static String rowOnly(int row) { return grouped(row) + "/" + NONE; }

  /** {@code R/C}: riga e colonna del file. */
  public static String rowCol(int row, int col) { return grouped(row) + "/" + grouped(Math.max(0, col)); }

  /**
   * Numero con il separatore delle migliaia della locale di <b>sistema</b>
   * ({@code Locale.getDefault()}): nessun separatore sotto il migliaio.
   */
  public static String grouped(int n) { return grouped(n, Locale.getDefault()); }

  /** Come {@link #grouped(int)} ma con la locale indicata (test, casi espliciti). */
  static String grouped(int n, Locale loc) {
    Locale l = loc == null ? Locale.getDefault() : loc;
    // niente cache: la locale di default puo' cambiare a runtime e il costo di
    // un formattatore (un clone da cache) e' irrilevante a ogni movimento del cursore
    return NumberFormat.getIntegerInstance(l).format(n);
  }
}
