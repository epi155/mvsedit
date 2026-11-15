package mvsedit.io.view;

import java.nio.charset.Charset;

/**
 * Decodifica del testo di una riga, con la politica di taglio della VIEW: al
 * piu' {@code maxBytes} byte (un record patologico non si materializza) e, se il
 * taglio cade a meta' di un carattere UTF-8, l'U+FFFD finale viene tolto invece
 * di mostrarsi come carattere finto.
 *
 * <p>Esiste perche' la decodifica avvenga <b>una volta sola</b>: dal byte[] del
 * lettore di file o, quando la riga sta nella finestra, direttamente dalla
 * finestra stessa, senza la copia intermedia del record (una scansione di un
 * file da milioni di righe allocava un byte[] per riga solo per buttarlo via).
 */
final class RowText {
  private RowText() {}

  /**
   * @param b byte (al piu' {@code maxBytes + 1}: uno in piu' dice che la riga e'
   *          stata tagliata)
   * @param off primo byte della riga
   * @param len byte disponibili della riga
   * @param maxBytes massimo numero di byte da decodificare
   */
  static String decode(byte[] b, int off, int len, int maxBytes, Charset cs) {
    int max = Math.max(0, maxBytes);
    boolean truncated = len > max;
    String s = new String(b, off, truncated ? max : len, cs);
    if (truncated && s.endsWith("\uFFFD")) s = s.substring(0, s.length() - 1);
    return s;
  }
}
