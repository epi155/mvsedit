package mvsedit.io;

import mvsedit.model.Buffer;
import mvsedit.model.Line;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.file.Path;
import java.util.Iterator;

/**
 * Salvataggio di un buffer a <b>record fissi</b> ({@code --lrecl}): ogni riga
 * logica viene codificata con il charset di lettura e completata a LRECL con
 * {@code 0x00}; non si scrive alcun terminatore di riga.
 *
 * <p>Una riga che in byte supera LRECL e' un errore esplicito (mai un
 * troncamento silenzioso); un carattere non codificabile e' un errore di
 * salvataggio, non un carattere sostitutivo. Separato da
 * {@link FreeTextAdapter}: un buffer fixed non passa mai dal percorso testuale.
 */
public final class FixedRecordAdapter {
  private final Charset cs;
  private final int lrecl;

  public FixedRecordAdapter(Charset cs, int lrecl) {
    this.cs = cs == null ? java.nio.charset.StandardCharsets.ISO_8859_1 : cs;
    if (lrecl < 1) throw new IllegalArgumentException("lrecl non positivo: " + lrecl);
    this.lrecl = lrecl;
  }

  /** Encode one logical line, then pad it to LRECL with {@code 0x00}. */
  public byte[] record(String text) throws IOException {
    CharsetEncoder enc = cs.newEncoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT);
    byte[] raw;
    try {
      ByteBuffer bb = enc.encode(CharBuffer.wrap(text == null ? "" : text));
      raw = new byte[bb.remaining()];
      bb.get(raw);
    } catch (CharacterCodingException e) {
      throw new IOException("character not representable in " + cs.name(), e);
    }
    if (raw.length > lrecl)
      throw new IOException("record of " + raw.length + " bytes exceeds LRECL " + lrecl);
    byte[] out = new byte[lrecl]; // trailing bytes are already 0x00
    System.arraycopy(raw, 0, out, 0, raw.length);
    return out;
  }

  /** Write the buffer to p, binary fixed, atomically. */
  public void save(Buffer b, Path p) throws IOException {
    final Iterator<Line> lines = b.getLines().iterator();
    Iterator<byte[]> recs = new Iterator<byte[]>() {
      @Override public boolean hasNext() { return lines.hasNext(); }
      @Override public byte[] next() {
        try {
          return record(lines.next().getText());
        } catch (IOException e) {
          throw new RecordException(e);
        }
      }
    };
    try {
      AtomicFile.writeRecords(p, lrecl, b.getLines().size(), () -> recs);
    } catch (RecordException e) {
      throw e.io;
    }
    for (Line l : b.getLines()) l.markSaved();
    b.setDirty(false);
    // il charset di lettura non cambia: il file e' scritto con quello
  }

  /** Wraps an IOException raised while iterating (the iterator cannot throw it). */
  private static final class RecordException extends RuntimeException {
    final IOException io;
    RecordException(IOException io) { super(io); this.io = io; }
  }
}
