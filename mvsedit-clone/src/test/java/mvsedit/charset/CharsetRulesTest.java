package mvsedit.charset;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Le regole che decidono cosa offrire nei due contesti. Sono ricavate dal
 * charset stesso (non da una tabella), quindi valgono su qualunque JVM.
 */
public class CharsetRulesTest {
  private static Charset cs(String n) { return Charset.forName(n); }

  @Test public void hexWantsOneBytePerCharacter() {
    assertTrue(CharsetRules.isSingleByte(cs("ISO-8859-1")));
    assertTrue(CharsetRules.isSingleByte(cs("IBM037")));
    assertTrue(CharsetRules.isSingleByte(cs("windows-1252")));
    assertTrue(CharsetRules.isSingleByte(cs("IBM437")));
    assertFalse(CharsetRules.isSingleByte(cs("UTF-8")));
    assertFalse(CharsetRules.isSingleByte(cs("UTF-16")));
    assertFalse(CharsetRules.isSingleByte(cs("x-IBM930"))); // DBCS EBCDIC
    assertFalse(CharsetRules.isSingleByte(null));
  }

  @Test public void charsetsWithoutEncoderDoNotThrow() {
    // newEncoder() lancia UnsupportedOperationException: la sonda deve assorbirla
    assertFalse(CharsetRules.isSingleByte(cs("ISO-2022-CN")));
    assertFalse(CharsetRules.isLineSafe(cs("ISO-2022-CN")));
    assertFalse(CharsetRules.hasEncoder(cs("x-JISAutoDetect")));
  }

  @Test public void fileWantsAsciiLineTerminators() {
    assertTrue(CharsetRules.isLineSafe(cs("ISO-8859-1")));
    assertTrue(CharsetRules.isLineSafe(cs("UTF-8")));
    assertTrue(CharsetRules.isLineSafe(cs("Shift_JIS")));
    assertTrue(CharsetRules.isLineSafe(cs("GB18030")));
    // EBCDIC: '\n' non e' il byte 0x0A
    assertFalse(CharsetRules.isLineSafe(cs("IBM037")));
    assertFalse(CharsetRules.isLineSafe(cs("IBM280")));
    assertFalse(CharsetRules.isLineSafe(cs("x-IBM930")));
    // UTF-16/32: il terminatore occupa piu' byte (e in LE c'e' un 0x00 prima)
    assertFalse(CharsetRules.isLineSafe(cs("UTF-16")));
    assertFalse(CharsetRules.isLineSafe(cs("UTF-16LE")));
    assertFalse(CharsetRules.isLineSafe(cs("UTF-32")));
    assertFalse(CharsetRules.isLineSafe(cs("UTF-32LE")));
  }

  @Test public void statefulCharsetsAreRecognized() {
    assertTrue(CharsetRules.isStateful(cs("ISO-2022-JP")));
    assertTrue(CharsetRules.isStateful(cs("ISO-2022-KR")));
    assertTrue(CharsetRules.isStateful(cs("x-windows-50220")));
    assertFalse(CharsetRules.isStateful(cs("UTF-8")));
    assertFalse(CharsetRules.isStateful(cs("IBM037")));
  }

  @Test public void ebcdicIsDetectedByTheLetterA() {
    assertTrue(CharsetRules.isEbcdic(cs("IBM037")));
    assertTrue(CharsetRules.isEbcdic(cs("IBM280")));
    assertTrue(CharsetRules.isEbcdic(cs("IBM1047")));
    assertTrue(CharsetRules.isEbcdic(cs("IBM01144")));
    // IBM437/IBM850 sono DOS (ASCII), non EBCDIC: il prefisso "IBM" non basta
    assertFalse(CharsetRules.isEbcdic(cs("IBM437")));
    assertFalse(CharsetRules.isEbcdic(cs("IBM850")));
    assertFalse(CharsetRules.isEbcdic(cs("windows-1252")));
    assertFalse(CharsetRules.isEbcdic(cs("UTF-8")));
  }

  @Test public void selectablePerContext() {
    assertTrue(CharsetRules.selectable(CharsetContext.HEX, cs("ISO-8859-1")));
    assertTrue(CharsetRules.selectable(CharsetContext.HEX, cs("IBM037")));
    assertFalse(CharsetRules.selectable(CharsetContext.HEX, cs("UTF-8")));

    assertTrue(CharsetRules.selectable(CharsetContext.FILE, cs("UTF-8")));
    assertTrue(CharsetRules.selectable(CharsetContext.FILE, cs("ISO-8859-1")));
    assertFalse(CharsetRules.selectable(CharsetContext.FILE, cs("IBM037")));
    assertFalse(CharsetRules.selectable(CharsetContext.FILE, cs("UTF-16")));
    assertFalse(CharsetRules.selectable(CharsetContext.FILE, cs("ISO-2022-JP")));
    assertFalse(CharsetRules.selectable(null, cs("UTF-8")));
  }
}
