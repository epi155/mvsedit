package mvsedit.charset;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;

/**
 * Regole pure sui {@link Charset} della JVM: quali si possono offrire in ciascun
 * contesto. Nessuna tabella da mantenere a mano: tutto si ricava dal charset
 * stesso, quindi segue la JVM su cui gira l'applicazione.
 *
 * <p>Attenzione: {@code newEncoder()} puo' lanciare
 * {@link UnsupportedOperationException} (per esempio {@code ISO-2022-CN} e
 * {@code x-JISAutoDetect} non sanno codificare): ogni sonda qui e' protetta e
 * un charset che non risponde viene semplicemente escluso.
 */
public final class CharsetRules {
  private CharsetRules() {}

  /**
   * True quando un carattere e' un byte (encoder con al massimo un byte per
   * carattere). E' il requisito del contesto HEX: le righe a due cifre
   * esadecimali mostrano i byte del carattere.
   */
  public static boolean isSingleByte(Charset cs) {
    if (cs == null) return false;
    try {
      return cs.newEncoder().maxBytesPerChar() <= 1.0f;
    } catch (Exception e) {
      return false; // nessun encoder (ISO-2022-CN, x-JISAutoDetect): non offribile
    }
  }

  /**
   * True quando il charset ha i terminatori di riga ASCII: {@code '\n'} e
   * {@code '\r'} valgono esattamente un byte 0x0A/0x0D e quei byte tornano
   * indietro come gli stessi caratteri.
   *
   * <p>E' il requisito del contesto FILE: l'indice della VIEW e il lettore a
   * righe cercano i terminatori <b>nei byte</b>, quindi un charset che li
   * codifica in altro modo (EBCDIC: 0x15/0x0D diversi; UTF-16/32: 0x0A 0x00,
   * 0x00 0x00 0x00 0x0A) spezzerebbe le righe nel posto sbagliato.
   */
  public static boolean isLineSafe(Charset cs) {
    if (cs == null) return false;
    try {
      CharsetEncoder enc = cs.newEncoder();
      CharsetDecoder dec = cs.newDecoder();
      if (!oneByte(enc.encode(CharBuffer.wrap("\n")), 0x0A)) return false;
      if (!oneByte(enc.encode(CharBuffer.wrap("\r")), 0x0D)) return false;
      if (dec.decode(ByteBuffer.wrap(new byte[] { 0x0A })).charAt(0) != '\n') return false;
      return dec.decode(ByteBuffer.wrap(new byte[] { 0x0D })).charAt(0) == '\r';
    } catch (Exception e) {
      return false;
    }
  }

  /**
   * True per i charset con stato (ISO-2022-*): la decodifica riga per riga puo'
   * perdere la sequenza di escape aperta sulla riga precedente.
   */
  public static boolean isStateful(Charset cs) {
    if (cs == null) return false;
    String n = cs.name().toLowerCase(java.util.Locale.ROOT);
    return n.contains("2022") || n.contains("50220") || n.contains("50221");
  }

  /**
   * True quando il charset e' EBCDIC: in tutte le code page EBCDIC il byte 0xC1
   * e' la lettera {@code A}. Il test e' runtime (non una lista di nomi), cosi'
   * copre anche le varianti {@code x-IBM*} e le code page DBCS giapponesi.
   */
  public static boolean isEbcdic(Charset cs) {
    if (cs == null) return false;
    try {
      return "A".equals(new String(new byte[] { (byte) 0xC1 }, cs));
    } catch (Exception e) {
      return false;
    }
  }

  /**
   * True quando il charset puo' essere offerto nel contesto indicato.
   *
   * <ul>
   *   <li>{@code HEX}: single-byte (un byte = un carattere);</li>
   *   <li>{@code FILE}: terminatori di riga ASCII e nessuno stato, che di
   *       fatto esclude tutti gli EBCDIC e UTF-16/UTF-32.</li>
   * </ul>
   */
  public static boolean selectable(CharsetContext ctx, Charset cs) {
    if (ctx == null || cs == null) return false;
    switch (ctx) {
      case HEX:
        return isSingleByte(cs);
      case FILE:
        return isLineSafe(cs) && !isStateful(cs);
      default:
        return false;
    }
  }

  /**
   * True quando il charset e' una <b>biiezione</b> sui 256 byte: ogni byte
   * decodifica a un carattere e quel carattere ricodifica allo stesso byte.
   * E' il requisito dell'EDIT a record fissi: il testo logico deve tornare
   * esattamente ai byte del file.
   *
   * <p>La sonda e' pura e protetta: un charset senza encoder, un byte non
   * mappato o una decodifica che non torna valgono {@code false}.
   */
  public static boolean isOneToOne(Charset cs) {
    if (cs == null || !hasEncoder(cs)) return false;
    try {
      CharsetDecoder dec = cs.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT);
      CharsetEncoder enc = cs.newEncoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT);
      for (int b = 0; b < 256; b++) {
        CharBuffer ch = dec.decode(ByteBuffer.wrap(new byte[] { (byte) b }));
        if (ch.remaining() != 1) return false;
        char c = ch.get(0);
        ByteBuffer out = enc.encode(CharBuffer.wrap(new char[] { c }));
        if (out.remaining() != 1 || (out.get(0) & 0xFF) != b) return false;
      }
      return true;
    } catch (Exception e) {
      return false;
    }
  }

  /** True quando il charset puo' codificare (l'encoder esiste). */
  public static boolean hasEncoder(Charset cs) {
    if (cs == null) return false;
    try {
      cs.newEncoder();
      return true;
    } catch (Exception e) {
      return false;
    }
  }

  private static boolean oneByte(ByteBuffer b, int value) {
    return b != null && b.remaining() == 1 && (b.get(0) & 0xFF) == value;
  }
}
