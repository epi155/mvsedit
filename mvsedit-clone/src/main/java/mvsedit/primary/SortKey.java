package mvsedit.primary;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Byte collation key of a SORT field, built with the <i>Charset Hex</i>.
 *
 * <p>The {@code Charset Hex} is single-byte (see
 * {@link mvsedit.charset.CharsetRules#isSingleByte}), so every character maps
 * to one byte and the order is the one the mainframe would see: with
 * {@code ISO-8859-1} {@code "0" &lt; "A"}, with {@code IBM037}
 * {@code "A" &lt; "0"}. The comparison is independent of {@code HEX ON|OFF}.
 *
 * <p>A character that the charset cannot represent has no byte: its key value
 * is the explicit sentinel {@link #UNMAPPABLE} plus its code point, so it
 * sorts after every representable character and two different unmappable
 * characters keep a deterministic order. The key is an {@code int[]} rather
 * than a {@code byte[]} precisely to keep that sentinel above {@code 0xFF}.
 *
 * <p>The keys are built once per row before the sort, not inside the
 * comparator: the encoding cost stays O(rows), and the O(n log n) comparisons
 * only walk two {@code int[]}.
 *
 * <p>Pure and headless-testable: no Swing, no dependency on the buffer.
 */
public final class SortKey {
  /** First value above every real byte; the code point is added to it. */
  public static final int UNMAPPABLE = 0x100;

  private SortKey() {}

  /**
   * Key of the field {@code [start, end]} (1-based data columns, inclusive) of
   * the given text. Columns past the end of the text are clipped, exactly like
   * the text comparison used before; a bad range gives an empty key.
   */
  public static int[] of(String text, int start, int end, Charset cs) {
    String s = text == null ? "" : text;
    int len = s.length();
    int from = Math.min(Math.max(0, start - 1), len);
    int to = Math.min(end < 0 ? len : end, len);
    if (to < from) to = from;
    return encode(s.substring(from, to), cs);
  }

  /** Key of a whole string with the given charset. */
  public static int[] encode(String text, Charset cs) {
    String s = text == null ? "" : text;
    Charset use = cs == null ? StandardCharsets.ISO_8859_1 : cs;
    CharsetEncoder enc;
    try {
      enc = use.newEncoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT);
    } catch (Exception e) {
      return sentinels(s); // no encoder: only unmappable values
    }
    if (enc.canEncode(s)) {
      byte[] bytes = s.getBytes(use);
      int[] out = new int[bytes.length];
      for (int i = 0; i < bytes.length; i++) out[i] = bytes[i] & 0xFF;
      return out;
    }
    return mixed(s, enc);
  }

  /** Unsigned lexicographic comparison; a shorter key that is a prefix wins. */
  public static int compare(int[] a, int[] b) {
    int n = Math.min(a.length, b.length);
    for (int i = 0; i < n; i++) {
      int c = a[i] - b[i];
      if (c != 0) return c;
    }
    return a.length - b.length;
  }

  /** Character-by-character encoding for a string with at least one hole. */
  private static int[] mixed(String s, CharsetEncoder enc) {
    int[] out = new int[s.length()];
    int n = 0;
    for (int i = 0; i < s.length(); ) {
      int cp = s.codePointAt(i);
      int chars = Character.charCount(cp);
      String one = s.substring(i, i + chars);
      if (enc.canEncode(one)) {
        try {
          ByteBuffer b = enc.encode(CharBuffer.wrap(one));
          if (b.remaining() == 1) out[n++] = b.get(b.position()) & 0xFF;
          else out[n++] = UNMAPPABLE + cp;
        } catch (CharacterCodingException e) {
          out[n++] = UNMAPPABLE + cp;
        }
      } else {
        out[n++] = UNMAPPABLE + cp;
      }
      i += chars;
    }
    return Arrays.copyOf(out, n);
  }

  /** All characters unmappable (or no encoder at all). */
  private static int[] sentinels(String s) {
    int[] out = new int[s.codePointCount(0, s.length())];
    int n = 0;
    for (int i = 0; i < s.length(); ) {
      int cp = s.codePointAt(i);
      out[n++] = UNMAPPABLE + cp;
      i += Character.charCount(cp);
    }
    return out;
  }
}
