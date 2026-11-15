package mvsedit.io.view;

/**
 * Una riga grezza letta dal file, senza decodifica: il contenuto in byte, il
 * numero di riga (0-based, -1 quando non e' noto), la posizione assoluta del
 * primo byte e quella subito dopo il terminatore (cioe' l'inizio della riga
 * successiva). Immutabile e headless-testabile.
 *
 * <p>I terminatori sono quelli di {@code BufferedReader.readLine}: LF, CRLF e
 * CR isolato; {@code bytes} non li contiene mai.
 */
public final class RawLine {
  /** Contenuto della riga (senza terminatore). */
  public final byte[] bytes;
  /** Numero di riga 0-based, oppure -1 quando la lettura non lo conosce. */
  public final int lineNo;
  /** Offset assoluto del primo byte della riga. */
  public final long start;
  /** Offset assoluto subito dopo il terminatore (= inizio riga successiva). */
  public final long end;
  /** True quando dopo questa riga non ce n'e' un'altra (fine del file). */
  public final boolean last;

  public RawLine(byte[] bytes, int lineNo, long start, long end, boolean last) {
    this.bytes = bytes == null ? new byte[0] : bytes;
    this.lineNo = lineNo;
    this.start = start;
    this.end = end;
    this.last = last;
  }

  /** Lunghezza del contenuto in byte (senza terminatore). */
  public int length() { return bytes.length; }

  @Override public String toString() {
    return "RawLine[" + lineNo + " " + start + ".." + end + (last ? " last" : "") + "]";
  }
}
