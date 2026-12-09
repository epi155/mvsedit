package mvsedit.io;

import java.io.IOException;

/**
 * Regole delle righe di un file di testo.
 *
 * <p>Il formato testuale scrive un record per riga e un solo {@code \n} in
 * coda a ciascuna: una riga che contiene gia' un terminatore ({@code \n} o
 * {@code \r}) verrebbe spezzata in due alla rilettura. Il caso non nasce dalla
 * digitazione (Enter e' un comando, non un carattere), ma da una clipboard
 * interna tagliata da un record fisso, che e' binary-safe: il salvataggio deve
 * rifiutarla, mai perdere il testo in silenzio.
 *
 * <p>Puro e headless-testabile.
 */
public final class TextRows {
  private TextRows() {}

  /** Vero quando la riga contiene LF o CR. */
  public static boolean hasLineBreak(String row) {
    return row != null && (row.indexOf('\n') >= 0 || row.indexOf('\r') >= 0);
  }

  /**
   * Rifiuta una riga con un terminatore incorporato.
   *
   * @param row    testo della riga (null = vuota)
   * @param number numero della riga, 1-based, per il messaggio
   * @throws IOException quando la riga non puo' stare in un file di testo
   */
  public static void check(String row, long number) throws IOException {
    if (hasLineBreak(row))
      throw new IOException("line " + number
          + " contains an embedded line break - a text file cannot store it");
  }
}
