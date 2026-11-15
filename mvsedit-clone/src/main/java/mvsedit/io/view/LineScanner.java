package mvsedit.io.view;

import java.io.IOException;

/**
 * Scorre le righe di un {@link LineReader} in sequenza, tenendo il cursore di
 * posizione: {@link #next()} e {@link #prev()} sono O(riga) e non risolvono
 * l'indice a ogni passo (fondamentale per FIND/RFIND su file grandi).
 *
 * <p>Il numero di riga restituito è sempre noto; {@link #row()} è la riga che
 * {@code next()} restituirà (oppure {@code lineCount()} a fine file).
 */
public final class LineScanner {
  private final LineReader reader;
  private int row;
  private long pos; // inizio della riga `row` (== size a fine file)

  public LineScanner(LineReader reader, int fromRow) throws IOException {
    if (reader == null) throw new IllegalArgumentException("reader");
    this.reader = reader;
    int n = reader.lineCount();
    this.row = Math.max(0, Math.min(n, fromRow));
    this.pos = reader.lineStart(this.row);
  }

  public int row() { return row; }
  public LineReader reader() { return reader; }

  /** Riga corrente e avanza; null a fine file. */
  public RawLine next() throws IOException {
    RawLine l = reader.readNextLine(pos);
    if (l == null) return null;
    int at = row;
    pos = l.end;
    row++;
    return new RawLine(l.bytes, at, l.start, l.end, l.last);
  }

  /** Riga precedente e arretra; null all'inizio del file. */
  public RawLine prev() throws IOException {
    if (row <= 0) return null;
    RawLine l = reader.readPrevLine(pos);
    if (l == null) return null;
    row--;
    pos = l.start;
    return new RawLine(l.bytes, row, l.start, l.end, l.last);
  }
}
