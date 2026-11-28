package mvsedit.view;

import mvsedit.model.HexEdit;
import mvsedit.model.HexMode;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.*;

/**
 * The two hexadecimal rows of an HX/HXX record (pure, headless-testable).
 *
 * <p>Like ISPF, a record is shown under its character row as two rows of one
 * nibble per character: the first row holds the high nibbles, the second the
 * low nibbles. Characters are encoded with the <i>Charset Hex</i> charset
 * (the mainframe's EBCDIC charset by default), so the digits are the bytes the
 * mainframe would see.
 *
 * <p>A character that does not map to exactly one byte (a UTF-8 multi-byte
 * character, or a character missing from a single-byte charset) cannot be
 * written as two half-bytes without breaking the grid: both of its cells show
 * the placeholder {@code '-'} instead (a cell with no byte cannot be typed
 * over: the byte would have no other nibble to rebuild from).
 *
 * <p>The rows are read-only (blue) unless the session is in {@code HEX RW}: the
 * nibble rows of HEX ON/VERT (and of the HX/HXX records) are then editable
 * (green) and a digit rebuilds the byte, which is decoded back to the character
 * with the same charset. The character always wins: the nibbles are recomputed
 * from it on every paint, and a byte that has no single character in the
 * charset is refused (the text is left untouched).
 */
public final class HexView {
  /** Cell shown where the character has no 1-byte encoding. */
  public static final char PLACEHOLDER = '-';
  private static final char[] DIGITS = "0123456789ABCDEF".toCharArray();

  /** HEX RW was asked for while HEX DATA is on (the DATA rows are not aligned). */
  public static final String MSG_DATA_RW = "Error: HEX DATA is incompatible with HEX RW";
  /** HEX DATA was asked for while HEX RW is on. */
  public static final String MSG_RW_DATA = "Error: HEX RW is incompatible with HEX DATA";
  /** HEX RW was asked for with a multibyte charset (UTF-8 and friends). */
  public static final String MSG_MULTIBYTE = "Error: HEX RW is incompatible with multibyte charset";
  /** The byte rebuilt from the two nibbles has no character in the charset. */
  public static final String MSG_INVALID = "Invalid hex value for current charset";
  /** A key that is not a hexadecimal digit was typed on a nibble cell. */
  public static final String MSG_NOT_HEX = "Invalid hexadecimal digit";
  /** The byte just written is a record separator once the file is read back. */
  public static final String MSG_RECORD_BREAK =
      "Warning: byte 0A/0D breaks the record in two at the next load";

  private HexView() {}

  /**
   * True for the two characters the reader takes as a line separator (LF and
   * CR): they can be written into a record with HEX RW, but on the next load
   * the record is read back as two records - the caller warns about it.
   */
  public static boolean isRecordBreak(char c) {
    return c == '\n' || c == '\r';
  }

  /**
   * True when the charset encodes a character in more than one byte (UTF-8 and
   * the other variable-width encodings): a byte is then not a character, so the
   * nibble rows cannot be edited one cell at a time.
   */
  public static boolean isMultibyte(Charset cs) {
    if (cs == null) cs = StandardCharsets.ISO_8859_1;
    try {
      return cs.newEncoder().maxBytesPerChar() > 1.0f;
    } catch (Exception e) {
      return true; // nessun encoder: trattalo come multibyte (HEX RW resta off)
    }
  }

  /**
   * True when the nibble rows of a record accept typing: HEX RW, and the rows
   * are in the VERT format (HEX ON/VERT, or a record left in hex by HX/HXX).
   * HEX DATA is never editable.
   */
  public static boolean isEditable(HexMode mode, HexEdit edit, boolean hxLine) {
    if (edit != HexEdit.RW) return false;
    if (mode == HexMode.DATA) return false; // not aligned with the characters
    return mode == HexMode.VERT || hxLine;
  }

  /**
   * The byte of the character at {@code col} (the charset blank past the end of
   * the text), or -1 when the character is not exactly one byte.
   *
   * <p>{@code col} is a {@code char} index, but a surrogate pair is one
   * character: the whole code point is encoded, so a UTF-8 4-byte character is
   * a single multibyte character (one placeholder), not two broken halves.
   */
  public static int charToByte(String text, int col, Charset cs) {
    String s = text == null ? "" : text;
    if (col < 0 || col >= s.length()) return singleByte(encoder(cs), ' ');
    int n = Character.charCount(s.codePointAt(col));
    return singleByte(encoder(cs), s.substring(col, Math.min(s.length(), col + n)));
  }

  /**
   * The character of a byte, or null when the charset has no single character
   * for it (a byte of a multibyte sequence, or an unmappable one).
   */
  public static String byteToChar(int b, Charset cs) {
    Charset use = cs == null ? StandardCharsets.ISO_8859_1 : cs;
    try {
      CharBuffer out = use.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(new byte[] {(byte) (b & 0xFF)}));
      return out.remaining() == 1 ? String.valueOf(out.get(0)) : null;
    } catch (CharacterCodingException e) {
      return null;
    }
  }

  /**
   * The character that replaces the one at {@code col} when the given nibble is
   * typed over it: the byte is rebuilt from the other nibble and decoded back
   * with the charset.
   *
   * @param high  true for the high-nibble row, false for the low one
   * @param digit 0-15 (only the low four bits count)
   * @return the new one-character string, or null when the byte is not valid
   *         for the charset (the caller shows {@link #MSG_INVALID})
   */
  public static String withNibble(String text, int col, boolean high, int digit, Charset cs) {
    int old = charToByte(text, col, cs);
    if (old < 0) return null; // no byte to rebuild from: the cell is a placeholder
    int d = digit & 0x0F;
    int b = high ? ((old & 0x0F) | (d << 4)) : ((old & 0xF0) | d);
    return byteToChar(b, cs);
  }

  /** The digit shown at {@code col} of a nibble row ('-' when it is not one byte). */
  public static char nibbleAt(String text, int col, boolean high, Charset cs) {
    return nibbleAt(encoder(cs), text == null ? "" : text, col, high);
  }

  /**
   * The digit shown at {@code col}, or a blank when the column is formal
   * padding ({@code NULLS ON}: there is no byte to show).
   *
   * @param formalFrom first formal column (normally {@code text.length()})
   * @param lrecl      end of the record (formal padding stops there)
   */
  public static char nibbleAt(String text, int col, boolean high, Charset cs,
      int formalFrom, int lrecl) {
    if (isBlank(col, formalFrom, lrecl)) return ' ';
    return nibbleAt(text, col, high, cs);
  }

  /** True when {@code col} is inside the formal padding {@code [formalFrom, lrecl)}. */
  public static boolean isFormal(int col, int formalFrom, int lrecl) {
    return lrecl > 0 && col >= formalFrom && col < lrecl;
  }

  /**
   * True when {@code col} lies past the end of the record ({@code lrecl}): the
   * cells to the right of a narrow record show no nibble at all, like the
   * formal padding of {@code NULLS ON}. {@code lrecl <= 0} means "no record
   * width" (the old behaviour: every visible column has a byte).
   */
  public static boolean isBeyondRecord(int col, int lrecl) {
    return lrecl > 0 && col >= lrecl;
  }

  /** True when the column shows no nibble: formal padding or past the record. */
  private static boolean isBlank(int col, int formalFrom, int lrecl) {
    return isFormal(col, formalFrom, lrecl) || isBeyondRecord(col, lrecl);
  }

  // ------------------------------------------------------------------
  // Varianti sui BYTE: le usa la VIEW a record fissi (--lrecl), dove il teste
  // e' decodificato ma le righe esadecimali devono mostrare i byte del file
  // (in EBCDIC 0x15 e 0x25 decodificano entrambi a U+000A: dal carattere non
  // si torna sempre al byte di partenza). Oltre la fine dell'array si mostra
  // {@code pad}, il byte di spazio del charset.
  // ------------------------------------------------------------------

  /** The digit of the byte {@code b} on the given row. */
  public static char nibbleAt(int b, boolean high) {
    int v = b & 0xFF;
    return DIGITS[high ? (v >> 4) & 0x0F : v & 0x0F];
  }

  /**
   * I byte grezzi del record da mostrare nelle righe hex: quelli del file solo
   * se il Charset Hex e' <b>lo stesso</b> charset con cui il file e' stato letto.
   *
   * <p>In una VIEW a record fissi ({@code --lrecl}) i byte veri sono piu'
   * fedeli del carattere (in EBCDIC 0x15 e 0x25 decodificano entrambi a
   * U+000A, e la codifica ne restituisce uno solo), ma il menu Charset Hex deve
   * restare operativo: con un altro charset i nibble si ricavano dal testo
   * decodificato, cioe' dalla mappatura scelta nel menu.
   *
   * @param row i byte del file (null in EDIT e nelle VIEW di righe di testo)
   * @param fileCharset charset con cui il file e' stato letto (null = nessuna
   *        VIEW a record fissi)
   * @param hexCharset charset scelto per le righe esadecimali
   * @return i byte del record, o null quando i nibble vanno ricavati dal testo
   */
  public static byte[] rawBytes(byte[] row, Charset fileCharset, Charset hexCharset) {
    return row != null && sameCharset(fileCharset, hexCharset) ? row : null;
  }

  /** True quando il Charset Hex e' lo stesso charset con cui il file e' letto. */
  public static boolean sameCharset(Charset fileCharset, Charset hexCharset) {
    return fileCharset != null && fileCharset.equals(hexCharset);
  }

  /** The digit shown at {@code col} of a nibble row of a byte record. */
  public static char nibbleAt(byte[] bytes, int col, boolean high, int pad) {
    int b = col >= 0 && col < bytes.length ? bytes[col] & 0xFF : pad & 0xFF;
    return nibbleAt(b, high);
  }

  /**
   * The digit shown at {@code col} of a byte record: the file byte, {@code pad}
   * up to {@code lrecl}, then a blank past the record.
   */
  public static char nibbleAt(byte[] bytes, int col, boolean high, int pad, int lrecl) {
    if (isBeyondRecord(col, lrecl)) return ' ';
    return nibbleAt(bytes, col, high, pad);
  }

  /** One nibble row of the byte record {@code bytes[from .. from+width)}. */
  public static String nibbles(byte[] bytes, int from, int width, boolean high, int pad) {
    return nibbles(bytes, from, width, high, pad, 0);
  }

  /**
   * One nibble row of a byte record: the bytes inside {@code lrecl} (with
   * {@code pad} for a short last record), blanks past the record.
   */
  public static String nibbles(byte[] bytes, int from, int width, boolean high, int pad,
      int lrecl) {
    int w = Math.max(0, width);
    StringBuilder sb = new StringBuilder(w);
    for (int k = 0; k < w; k++) sb.append(nibbleAt(bytes, from + k, high, pad, lrecl));
    return sb.toString();
  }

  /** The hexadecimal string (two characters per byte) of a byte record. */
  public static String hexString(byte[] bytes, int from, int width, int pad) {
    return hexString(bytes, from, width, pad, 0);
  }

  /** The hexadecimal string of a byte record: blanks (two per cell) past {@code lrecl}. */
  public static String hexString(byte[] bytes, int from, int width, int pad, int lrecl) {
    int w = Math.max(0, width);
    StringBuilder sb = new StringBuilder(w * 2);
    for (int k = 0; k < w; k++) {
      if (isBeyondRecord(from + k, lrecl)) {
        sb.append("  ");
      } else {
        int b = byteAt(bytes, from + k, pad);
        sb.append(DIGITS[(b >> 4) & 0x0F]).append(DIGITS[b & 0x0F]);
      }
    }
    return sb.toString();
  }

  /** The two rows of the DATA format for a byte record. */
  public static String[] dataRows(byte[] bytes, int from, int width, int pad) {
    return dataRows(bytes, from, width, pad, 0);
  }

  /** The two rows of the DATA format for a byte record, blanks past {@code lrecl}. */
  public static String[] dataRows(byte[] bytes, int from, int width, int pad, int lrecl) {
    String hex = hexString(bytes, from, width, pad, lrecl);
    int w = Math.max(0, width);
    String first = hex.length() <= w ? hex : hex.substring(0, w);
    String second = hex.length() <= w ? "" : hex.substring(w, Math.min(hex.length(), 2 * w));
    return new String[] {first, second};
  }

  private static int byteAt(byte[] bytes, int col, int pad) {
    return col >= 0 && col < bytes.length ? bytes[col] & 0xFF : pad & 0xFF;
  }

  private static char nibbleAt(CharsetEncoder enc, String s, int col, boolean high) {
    int b;
    if (col < 0 || col >= s.length()) b = singleByte(enc, ' ');
    else {
      int n = Character.charCount(s.codePointAt(col));
      b = singleByte(enc, s.substring(col, Math.min(s.length(), col + n)));
    }
    return b < 0 ? PLACEHOLDER : DIGITS[high ? (b >> 4) & 0x0F : b & 0x0F];
  }

  /**
   * One nibble row of {@code text[from .. from+width)}.
   *
   * <p>{@code from} is a {@code char} index and {@code width} a number of
   * cells: the scan advances one <b>code point</b> per cell, so a surrogate
   * pair (UTF-8 4-byte character) produces a single placeholder instead of two
   * and the row stays aligned with the character row.
   *
   * @param high true for the high nibble row, false for the low one
   */
  public static String nibbles(String text, int from, int width, boolean high, Charset cs) {
    return nibbles(text, from, width, high, cs, Integer.MAX_VALUE, 0);
  }

  /**
   * One nibble row of the visible characters, with the formal padding
   * ({@code [formalFrom, lrecl)}) shown as blanks instead of the blank byte.
   */
  public static String nibbles(String text, int from, int width, boolean high, Charset cs,
      int formalFrom, int lrecl) {
    int w = Math.max(0, width);
    CharsetEncoder enc = encoder(cs);
    StringBuilder sb = new StringBuilder(w);
    String s = text == null ? "" : text;
    int col = Math.max(0, from);
    for (int k = 0; k < w; k++) {
      if (isBlank(col, formalFrom, lrecl)) {
        sb.append(' ');
      } else {
        sb.append(nibbleAt(enc, s, col, high));
      }
      col += codePointLengthAt(s, col);
    }
    return sb.toString();
  }

  /** Lunghezza in {@code char} del code point che comincia a {@code i} (1 oltre la fine). */
  private static int codePointLengthAt(String s, int i) {
    return i >= 0 && i < s.length() ? Character.charCount(s.codePointAt(i)) : 1;
  }

  /** Both nibble rows, high first: {@code [0]} high, {@code [1]} low. */
  public static String[] both(String text, int from, int width, Charset cs) {
    return new String[] {
        nibbles(text, from, width, true, cs),
        nibbles(text, from, width, false, cs)
    };
  }

  /**
   * The hexadecimal string of the visible characters: two characters per byte
   * (the DATA format of the HEX command). A character that has no one-byte
   * encoding takes two placeholders; a surrogate pair is one character and one
   * pair of placeholders.
   */
  public static String hexString(String text, int from, int width, Charset cs) {
    return hexString(text, from, width, cs, Integer.MAX_VALUE, 0);
  }

  /**
   * The hexadecimal string of the visible characters, with the formal padding
   * shown as blanks (two per formal cell, so the DATA layout keeps its grid).
   */
  public static String hexString(String text, int from, int width, Charset cs,
      int formalFrom, int lrecl) {
    int w = Math.max(0, width);
    StringBuilder sb = new StringBuilder(w * 2);
    String s = text == null ? "" : text;
    int col = Math.max(0, from);
    for (int k = 0; k < w; k++) {
      if (isBlank(col, formalFrom, lrecl)) {
        sb.append("  ");
      } else {
        int b = charToByte(s, col, cs);
        if (b < 0) sb.append(PLACEHOLDER).append(PLACEHOLDER);
        else {
          sb.append(DIGITS[(b >> 4) & 0x0F]);
          sb.append(DIGITS[b & 0x0F]);
        }
      }
      col += codePointLengthAt(s, col);
    }
    return sb.toString();
  }

  /**
   * The two rows of the DATA format: the hexadecimal string (two characters per
   * byte) split in two halves of the visible width, as the 3270 shows it under
   * the characters.
   */
  public static String[] dataRows(String text, int from, int width, Charset cs) {
    return dataRows(text, from, width, cs, Integer.MAX_VALUE, 0);
  }

  /** The two DATA rows with the formal padding shown as blanks. */
  public static String[] dataRows(String text, int from, int width, Charset cs,
      int formalFrom, int lrecl) {
    String hex = hexString(text, from, width, cs, formalFrom, lrecl);
    int w = Math.max(0, width);
    String first = hex.length() <= w ? hex : hex.substring(0, w);
    String second = hex.length() <= w ? "" : hex.substring(w, Math.min(hex.length(), 2 * w));
    return new String[] {first, second};
  }

  /**
   * One nibble row of the visible characters of a <b>fixed-record EDIT</b>:
   * beyond the logical text the padding byte is {@code 0x00} (not the blank
   * of the Charset Hex), because the file record is padded with zeros.
   */
  public static String fixedNibbles(String text, int from, int width, boolean high, Charset cs) {
    return fixedNibbles(text, from, width, high, cs, 0);
  }

  /**
   * One nibble row of a fixed-record EDIT: {@code 0x00} padding up to
   * {@code lrecl}, then blanks (the cells past the record show no nibble).
   */
  public static String fixedNibbles(String text, int from, int width, boolean high, Charset cs,
      int lrecl) {
    int w = Math.max(0, width);
    CharsetEncoder enc = encoder(cs);
    StringBuilder sb = new StringBuilder(w);
    String s = text == null ? "" : text;
    int col = Math.max(0, from);
    for (int k = 0; k < w; k++) {
      if (isBeyondRecord(col, lrecl)) sb.append(' ');
      else if (col >= s.length()) sb.append(nibbleAt(0, high));
      else sb.append(nibbleAt(enc, s, col, high));
      col += codePointLengthAt(s, col);
    }
    return sb.toString();
  }

  /** The two DATA rows of a fixed-record EDIT, padding {@code 0x00}. */
  public static String[] fixedDataRows(String text, int from, int width, Charset cs) {
    return fixedDataRows(text, from, width, cs, 0);
  }

  /** The two DATA rows of a fixed-record EDIT up to {@code lrecl}, then blanks. */
  public static String[] fixedDataRows(String text, int from, int width, Charset cs, int lrecl) {
    String hex = fixedHexString(text, from, width, cs, lrecl);
    int w = Math.max(0, width);
    String first = hex.length() <= w ? hex : hex.substring(0, w);
    String second = hex.length() <= w ? "" : hex.substring(w, Math.min(hex.length(), 2 * w));
    return new String[] {first, second};
  }

  /** The hexadecimal string of a fixed-record EDIT, padding {@code 0x00}. */
  public static String fixedHexString(String text, int from, int width, Charset cs) {
    return fixedHexString(text, from, width, cs, 0);
  }

  /**
   * The hexadecimal string of a fixed-record EDIT: {@code 0x00} up to
   * {@code lrecl}, blanks (two per cell) past the record.
   */
  public static String fixedHexString(String text, int from, int width, Charset cs, int lrecl) {
    int w = Math.max(0, width);
    StringBuilder sb = new StringBuilder(w * 2);
    String s = text == null ? "" : text;
    int col = Math.max(0, from);
    for (int k = 0; k < w; k++) {
      if (isBeyondRecord(col, lrecl)) {
        sb.append("  ");
      } else if (col >= s.length()) {
        sb.append("00");
      } else {
        int b = charToByte(s, col, cs);
        if (b < 0) sb.append(PLACEHOLDER).append(PLACEHOLDER);
        else {
          sb.append(DIGITS[(b >> 4) & 0x0F]);
          sb.append(DIGITS[b & 0x0F]);
        }
      }
      col += codePointLengthAt(s, col);
    }
    return sb.toString();
  }

  private static CharsetEncoder encoder(Charset cs) {
    Charset use = cs == null ? StandardCharsets.ISO_8859_1 : cs;
    return use.newEncoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT);
  }

  /** The byte value of {@code c}, or -1 when it is not exactly one byte. */
  private static int singleByte(CharsetEncoder enc, char c) {
    return singleByte(enc, String.valueOf(c));
  }

  /**
   * The byte value of the whole code point {@code cp}, or -1 when it is not
   * exactly one byte (a multibyte character, including a surrogate pair).
   */
  private static int singleByte(CharsetEncoder enc, String cp) {
    try {
      ByteBuffer out = enc.encode(CharBuffer.wrap(cp));
      return out.remaining() == 1 ? out.get(0) & 0xFF : -1;
    } catch (CharacterCodingException e) {
      return -1;
    }
  }

  /** Uppercase two-digit hexadecimal of a byte (tests / messages). */
  public static String byteHex(int b) {
    int v = b & 0xFF;
    return "" + DIGITS[(v >> 4) & 0x0F] + DIGITS[v & 0x0F];
  }
}
