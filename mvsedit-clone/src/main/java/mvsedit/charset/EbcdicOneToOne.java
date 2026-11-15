package mvsedit.charset;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.util.HashMap;
import java.util.Map;

/**
 * Un charset EBCDIC <b>biunivoco</b>: ogni byte ha un carattere e ogni
 * carattere torna al suo byte. Il nome e' quello del charset di base con il
 * suffisso {@code -B} (es. {@code IBM037} &rarr; {@code IBM037-B}).
 *
 * <p>La tabella del base viene usata per tutti i byte tranne i due che le
 * tabelle EBCDIC della JVM fanno collassare: <b>0x25 &rarr; U+000A (LF)</b> e
 * <b>0x15 &rarr; U+0085 (NEL)</b>, con il ritorno opposto. Per i 28 charset del
 * gruppo A questo basta: il base ha gia' tutti gli altri byte mappati e
 * distinti, quindi la variante e' una biiezione totale sui 256 byte.
 *
 * <p>Il nome {@code -B} indica la biunivocita', non una particolare libreria
 * di origine: la scelta dei due byte di controllo e' quella storica di
 * {@code IBM037-B} (la stessa di glibc), ma il requisito e' il round trip
 * esatto. Per questo il charset e' costruito dal base invece di essere una
 * tabella copiata a mano.
 *
 * <p>Le tabelle si preparano al primo uso: il provider puo' costruire tutte le
 * varianti durante l'inizializzazione senza chiamare {@link Charset#forName}
 * (che causerebbe ricorsione).
 */
public final class EbcdicOneToOne extends Charset {
  /** Suffisso del nome canonico. */
  public static final String SUFFIX = "-B";

  /** La code page da cui si copia la tabella (tutto il resto e' sua). */
  private final String baseName;

  /** Tabelle costruite al primo uso, una per istanza (una per base). */
  private volatile Tables tables;

  /** Segnaposto per un byte che il charset di base non sa decodificare. */
  private static final char NONE = '\uFFFF';

  /** Mappatura dei due byte di controllo: 0x25 e' LF, 0x15 e' NEL. */
  static final int LF_BYTE = 0x25;
  static final int NEL_BYTE = 0x15;
  static final char LF = '\n';
  static final char NEL = (char) 0x85;

  /** Costruisce la variante di un base del gruppo A. */
  public EbcdicOneToOne(String baseName) {
    this(EbcdicVariants.canonicalBase(baseName), baseName);
  }

  private EbcdicOneToOne(String canonicalBase, String requestedBase) {
    super(nameOf(canonicalBase, requestedBase),
        new String[] { nameOf(canonicalBase, requestedBase) + "-one-to-one" });
    this.baseName = canonicalBase == null ? requestedBase : canonicalBase;
  }

  private static String nameOf(String canonicalBase, String requestedBase) {
    return (canonicalBase == null ? requestedBase : canonicalBase) + SUFFIX;
  }

  /** Il nome del charset di base (es. {@code IBM037}). */
  public String baseName() { return baseName; }

  /** Due varianti sono uguali solo se hanno lo stesso base. */
  @Override public boolean contains(Charset cs) {
    return cs instanceof EbcdicOneToOne
        && baseName.equals(((EbcdicOneToOne) cs).baseName);
  }

  @Override public CharsetDecoder newDecoder() { return new Decoder(); }

  @Override public CharsetEncoder newEncoder() { return new Encoder(); }

  private Tables tables() {
    Tables t = tables;
    if (t == null) {
      synchronized (this) {
        t = tables;
        if (t == null) {
          t = Tables.build(baseName);
          tables = t;
        }
      }
    }
    return t;
  }

  /** Byte &rarr; carattere e carattere &rarr; byte per un singolo base. */
  private static final class Tables {
    final char[] decode = new char[256];
    final boolean[] mapped = new boolean[256];
    final Map<Character, Byte> encode = new HashMap<>();

    private static Tables build(String baseName) {
      Charset base = Charset.forName(baseName);
      Tables t = new Tables();
      for (int b = 0; b < 256; b++) {
        char c = decodeOne(base, b);
        if (c == NONE) continue; // byte senza carattere: resta non mappato
        t.decode[b] = c;
        t.mapped[b] = true;
        if (!t.encode.containsKey(c)) t.encode.put(c, (byte) b); // primo byte vince
      }
      // La tabella del base manda entrambi 0x15 e 0x25 a LF e ricodifica solo
      // 0x15: ripristina la coppia biunivoca (0x25 = LF, 0x15 = NEL).
      t.decode[LF_BYTE] = LF;
      t.mapped[LF_BYTE] = true;
      t.encode.put(LF, (byte) LF_BYTE);
      t.decode[NEL_BYTE] = NEL;
      t.mapped[NEL_BYTE] = true;
      t.encode.put(NEL, (byte) NEL_BYTE);
      return t;
    }

    private static char decodeOne(Charset base, int b) {
      try {
        CharBuffer out = base.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(new byte[] { (byte) b }));
        return out.remaining() == 1 ? out.get(0) : NONE;
      } catch (Exception e) {
        return NONE;
      }
    }
  }

  /** Decodifica byte per byte: un byte, un carattere (o un errore). */
  private final class Decoder extends CharsetDecoder {
    Decoder() { super(EbcdicOneToOne.this, 1.0f, 1.0f); }

    @Override protected CoderResult decodeLoop(ByteBuffer in, CharBuffer out) {
      Tables t = tables();
      while (in.hasRemaining()) {
        if (!out.hasRemaining()) return CoderResult.OVERFLOW;
        int b = in.get(in.position()) & 0xFF;
        if (!t.mapped[b]) return CoderResult.unmappableForLength(1);
        out.put(t.decode[b]);
        in.position(in.position() + 1);
      }
      return CoderResult.UNDERFLOW;
    }
  }

  /** Codifica carattere per carattere: un carattere, un byte (o un errore). */
  private final class Encoder extends CharsetEncoder {
    Encoder() { super(EbcdicOneToOne.this, 1.0f, 1.0f); }

    @Override protected CoderResult encodeLoop(CharBuffer in, ByteBuffer out) {
      Map<Character, Byte> table = tables().encode;
      while (in.hasRemaining()) {
        if (!out.hasRemaining()) return CoderResult.OVERFLOW;
        Byte b = table.get(in.get(in.position()));
        if (b == null) return CoderResult.unmappableForLength(1);
        out.put(b);
        in.position(in.position() + 1);
      }
      return CoderResult.UNDERFLOW;
    }
  }
}
