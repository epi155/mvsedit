package mvsedit.io.view;

import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.Charset;

/**
 * Lettura a accesso casuale delle righe di un file di testo, senza caricarlo
 * in memoria. Le righe sono gli stessi record di {@code BufferedReader}:
 * terminate da LF, CRLF o CR isolato; un file vuoto ha zero righe.
 *
 * <p>Le implementazioni devono essere sicure per un uso single-thread (la VIEW
 * le usa sull'EDT o su un worker dedicato, mai in parallelo).
 */
public interface LineReader extends Closeable {
  /** Dimensione del file in byte. */
  long size();

  /** Charset con cui i byte vengono decodificati. */
  Charset charset();

  /** Numero di righe del file (0 per un file vuoto). */
  int lineCount();

  /** Lunghezza massima di una riga in byte (senza terminatore). */
  int maxLineBytes();

  /** La riga {@code row} (0-based); null se fuori intervallo. */
  RawLine readLine(int row) throws IOException;

  /**
   * I primi {@code maxBytes} byte del corpo della riga {@code row}, senza
   * terminatore: serve alla VIEW per non materializzare un record patologico
   * (JSON senza a capo da centinaia di MB). L'array restituito e' piu' corto di
   * {@code maxBytes} quando la riga finisce prima; non e' mai null.
   */
  byte[] readLinePrefix(int row, int maxBytes) throws IOException;

  /**
   * Testo della riga {@code row}, al piu' {@code maxBytes} byte decodificati
   * (con la stessa politica di taglio di {@link #readLinePrefix}). E' il
   * percorso di lettura della VIEW: chi non conserva i byte (una scansione
   * completa, il paint) non ha bisogno della copia del record, e le
   * implementazioni che possono decodificare direttamente dalla finestra o da
   * un buffer riusabile lo fanno.
   */
  default String readText(int row, int maxBytes) throws IOException {
    int max = Math.max(0, maxBytes);
    byte[] b = readLinePrefix(row, max + 1);
    return RowText.decode(b, 0, b.length, max, charset());
  }

  /**
   * Offset assoluto del primo byte della riga {@code row}; {@link #size()} se
   * {@code row >= lineCount()}.
   */
  long lineStart(int row) throws IOException;

  /**
   * Legge la riga che inizia a {@code pos}. {@code pos} deve essere un inizio
   * riga (oppure {@link #size()}).
   *
   * @return null se {@code pos} e' a fine file
   */
  RawLine readNextLine(long pos) throws IOException;

  /**
   * Legge la riga che finisce esattamente a {@code pos} (cioè la precedente di
   * un cursore posizionato all'inizio della riga {@code pos}). Serve anche con
   * {@code pos == size()} per leggere l'ultima riga dal fondo.
   *
   * @return null se {@code pos} e' 0 (non c'e' riga precedente)
   */
  RawLine readPrevLine(long pos) throws IOException;
}
