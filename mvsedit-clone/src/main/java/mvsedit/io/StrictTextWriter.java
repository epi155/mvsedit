package mvsedit.io;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;

/**
 * Writer che codifica con un {@link CharsetEncoder} <b>strict</b>:
 * {@link CodingErrorAction#REPORT}, mai {@code REPLACE}. Un carattere che il
 * charset non sa rappresentare e' un errore di salvataggio, non un {@code ?}
 * scritto in silenzio nel file.
 *
 * <p>{@link java.io.OutputStreamWriter} non basta: il suo {@code StreamEncoder}
 * forza sempre {@code REPLACE} sull'encoder ricevuto. Qui l'encoder e' usato
 * direttamente, con lo stato mantenuto fra le scritture (un charset stateful
 * resta corretto) e con il carry-over di una coppia di surrogati spezzata al
 * confine del buffer.
 */
public final class StrictTextWriter extends Writer {
  private static final int BUFFER_CHARS = 1 << 14;
  private static final int BUFFER_BYTES = 1 << 14;

  private final OutputStream out;
  private final CharsetEncoder enc;
  private final CharBuffer chars = CharBuffer.allocate(BUFFER_CHARS);
  private final ByteBuffer bytes = ByteBuffer.allocate(BUFFER_BYTES);
  private boolean closed;

  public StrictTextWriter(OutputStream out, Charset cs) {
    if (out == null) throw new NullPointerException("out");
    if (cs == null) throw new NullPointerException("charset");
    this.out = out;
    this.enc = cs.newEncoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT);
  }

  @Override public void write(char[] cbuf, int off, int len) throws IOException {
    if (closed) throw new IOException("writer closed");
    if (off < 0 || len < 0 || off + len > cbuf.length)
      throw new IndexOutOfBoundsException();
    while (len > 0) {
      int n = Math.min(len, chars.remaining());
      chars.put(cbuf, off, n);
      off += n;
      len -= n;
      if (!chars.hasRemaining()) encode(false);
    }
  }

  @Override public void flush() throws IOException {
    if (closed) throw new IOException("writer closed");
    encode(false);
    out.flush();
  }

  @Override public void close() throws IOException {
    if (closed) return;
    try {
      encode(true);   // end of input: un surrogato pendente qui e' un errore
      flushEncoder();
      out.flush();
    } finally {
      closed = true;
      out.close();
    }
  }

  /** Encode what is in {@code chars}, keeping an incomplete character. */
  private void encode(boolean endOfInput) throws IOException {
    chars.flip();
    try {
      for (;;) {
        CoderResult r = enc.encode(chars, bytes, endOfInput);
        drain();
        if (r.isUnderflow()) return;
        if (r.isOverflow()) continue;
        r.throwException(); // CharacterCodingException (IOException)
      }
    } finally {
      chars.compact();
    }
  }

  /** Push the encoder's final bytes (BOM, shift state) after end of input. */
  private void flushEncoder() throws IOException {
    for (;;) {
      CoderResult r = enc.flush(bytes);
      drain();
      if (r.isUnderflow()) return;
      if (r.isOverflow()) continue;
      r.throwException();
    }
  }

  private void drain() throws IOException {
    bytes.flip();
    if (bytes.hasRemaining())
      out.write(bytes.array(), bytes.arrayOffset() + bytes.position(), bytes.remaining());
    bytes.clear();
  }
}
