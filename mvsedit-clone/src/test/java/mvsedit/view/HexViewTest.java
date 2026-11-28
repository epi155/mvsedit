package mvsedit.view;

import mvsedit.model.HexEdit;
import mvsedit.model.HexMode;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The HX/HXX nibble rows: one nibble per character, aligned with the text.
 * Charset Hex decides the bytes (EBCDIC on the mainframe, ISO-8859-1 or UTF-8
 * by default here); a character that is not exactly one byte shows the
 * protected placeholder on both rows.
 */
public class HexViewTest {
  private static final Charset IBM037 = Charset.forName("IBM037");
  private static final Charset LATIN1 = StandardCharsets.ISO_8859_1;
  private static final Charset UTF8 = StandardCharsets.UTF_8;

  /** The 6 blanks + "/ Tel/Fax:" row of the z/OS documentation sample. */
  @Test public void ebcdicMatchesTheMainframeSample() {
    String text = "      / Tel/Fax:";
    assertEquals("44444464E896C8A7", HexView.nibbles(text, 0, 16, true, IBM037));
    assertEquals("000000103531617A", HexView.nibbles(text, 0, 16, false, IBM037));
  }

  @Test public void latin1Bytes() {
    // 'A' = 0x41, ' ' = 0x20 in ISO-8859-1
    assertEquals("422", HexView.nibbles("A", 0, 3, true, LATIN1));  // 'A' then two blanks
    assertEquals("100", HexView.nibbles("A", 0, 3, false, LATIN1));
  }

  @Test public void twoRowsUseTheSameCharset() {
    String[] rows = HexView.both("AB", 0, 2, IBM037);
    assertEquals("CC", rows[0]); // 'A'=C1 'B'=C2 -> high nibbles C C
    assertEquals("12", rows[1]); // low nibbles 1 2
  }

  @Test public void utf8SingleByteCharactersStillShowTwoNibbles() {
    assertEquals("4", HexView.nibbles("A", 0, 1, true, UTF8));
    assertEquals("1", HexView.nibbles("A", 0, 1, false, UTF8));
  }

  @Test public void utf8MultiByteCharacterIsAProtectedPlaceholder() {
    // 'e' with a grave accent is C3 A8 in UTF-8: two bytes cannot fit the grid
    String text = "A\u00E8B";
    assertEquals("4" + HexView.PLACEHOLDER + "4", HexView.nibbles(text, 0, 3, true, UTF8));
    assertEquals("1" + HexView.PLACEHOLDER + "2", HexView.nibbles(text, 0, 3, false, UTF8));
    assertEquals('-', HexView.PLACEHOLDER);
  }

  @Test public void aFourByteUtf8CharacterIsOnePlaceholderOneCell() {
    // U+1F600 is F0 9F 98 80 in UTF-8 and a surrogate pair in Java: one cell,
    // one placeholder per row, and B stays aligned on the next cell
    String text = "A\uD83D\uDE00B";
    assertEquals("4" + HexView.PLACEHOLDER + "4", HexView.nibbles(text, 0, 3, true, UTF8));
    assertEquals("1" + HexView.PLACEHOLDER + "2", HexView.nibbles(text, 0, 3, false, UTF8));
    assertEquals(-1, HexView.charToByte(text, 1, UTF8));
    assertEquals(HexView.PLACEHOLDER, HexView.nibbleAt(text, 1, true, UTF8));
    // the DATA format: two placeholders for the one character, not four
    assertEquals("41" + "--" + "42", HexView.hexString(text, 0, 3, UTF8));
  }

  @Test public void aFourByteCharacterAfterTheWindowStartKeepsTheGrid() {
    // the viewport starts after the pair: each following character is one cell
    String text = "A\uD83D\uDE00BC";
    assertEquals("44", HexView.nibbles(text, 3, 2, true, UTF8)); // B, C
  }

  @Test public void aCharacterMissingFromTheCharsetIsAProtectedPlaceholder() {
    // the euro sign has no ISO-8859-1 byte: never silently a '?'
    assertEquals(HexView.PLACEHOLDER, HexView.nibbles("\u20AC", 0, 1, true, LATIN1).charAt(0));
    assertEquals(HexView.PLACEHOLDER, HexView.nibbles("\u20AC", 0, 1, false, LATIN1).charAt(0));
  }

  @Test public void theWindowIsPaddedWithBlanks() {
    // beyond the end of the record the byte is the charset blank
    assertEquals("4", HexView.nibbles("", 5, 1, true, IBM037)); // EBCDIC blank = 0x40
    assertEquals("0", HexView.nibbles("", 5, 1, false, IBM037));
    assertEquals("2200", HexView.nibbles("", 2, 2, true, LATIN1) + HexView.nibbles("", 2, 2, false, LATIN1));
  }

  @Test public void itFollowsTheHorizontalViewport() {
    // leftCol 2 skips the first two characters (both 0x40 blanks)
    String text = "  AB";
    assertEquals("CC", HexView.nibbles(text, 2, 2, true, IBM037));
    assertEquals("12", HexView.nibbles(text, 2, 2, false, IBM037));
  }

  @Test public void byteHexIsUppercaseAndTwoDigits() {
    assertEquals("0A", HexView.byteHex(0x0A));
    assertEquals("FF", HexView.byteHex(0xFF));
    assertEquals("40", HexView.byteHex(0x140)); // low byte only
  }

  // ---- the DATA format (HEX DATA): the hexadecimal string, two per byte ----

  @Test public void theDataFormatIsTheStringOfTwoCharactersPerByte() {
    // 'A' 'B' in EBCDIC: C1 C2 -> "C1C2"
    assertEquals("C1C2", HexView.hexString("AB", 0, 2, IBM037));
    assertEquals("4142", HexView.hexString("AB", 0, 2, LATIN1));
  }

  @Test public void theDataFormatFillsTwoRows() {
    // 6 characters in EBCDIC -> 12 hex characters -> two rows of 6
    String text = "      "; // six EBCDIC blanks (0x40)
    String[] rows = HexView.dataRows(text, 0, 6, IBM037);
    assertEquals(2, rows.length);
    assertEquals("404040", rows[0]);
    assertEquals("404040", rows[1]);
  }

  @Test public void theDataFormatFollowsTheViewport() {
    // leftCol 2: the first two characters are skipped
    assertEquals("C1C2", HexView.hexString("  AB", 2, 2, IBM037));
    // the string is split in two halves of the visible width (it is not aligned
    // with the characters: it is one continuous string under them)
    String[] rows = HexView.dataRows("  AB", 2, 2, IBM037);
    assertEquals("C1", rows[0]);
    assertEquals("C2", rows[1]);
  }

  @Test public void aMultiByteCharacterIsAPlaceholderInTheDataFormatToo() {
    // 'A' = 0x41 in UTF-8, the grave accent takes two bytes -> two placeholders
    assertEquals("41--" + "42", HexView.hexString("A\u00E8B", 0, 3, UTF8));
  }

  // ---- HEX RW: the nibble cells are editable fields ----

  @Test public void onlyTheVertRowsOfAReadWriteSessionAreEditable() {
    assertTrue(HexView.isEditable(HexMode.VERT, HexEdit.RW, false));
    assertTrue(HexView.isEditable(HexMode.VERT, HexEdit.RW, true));
    // HX/HXX rows are always in the VERT format: they follow the session mode
    assertTrue(HexView.isEditable(HexMode.OFF, HexEdit.RW, true));
    assertFalse(HexView.isEditable(HexMode.OFF, HexEdit.RW, false));
    // HEX DATA is never editable, not even in RW
    assertFalse(HexView.isEditable(HexMode.DATA, HexEdit.RW, true));
    // read-only: nothing is editable
    assertFalse(HexView.isEditable(HexMode.VERT, HexEdit.RO, true));
    assertFalse(HexView.isEditable(HexMode.OFF, HexEdit.RO, true));
  }

  @Test public void aMultibyteCharsetHasNoOneBytePerCharacterRows() {
    assertTrue(HexView.isMultibyte(UTF8));
    assertFalse(HexView.isMultibyte(LATIN1));
    assertFalse(HexView.isMultibyte(IBM037));
    assertFalse(HexView.isMultibyte(null)); // the default is ISO-8859-1
  }

  @Test public void theByteOfAColumnComesFromTheCharset() {
    assertEquals(0x41, HexView.charToByte("A", 0, LATIN1));
    assertEquals(0xC1, HexView.charToByte("A", 0, IBM037));
    assertEquals(0x42, HexView.charToByte("AB", 1, LATIN1));
    // past the end of the text the hex rows show the charset blank
    assertEquals(0x20, HexView.charToByte("A", 5, LATIN1));
    assertEquals(0x40, HexView.charToByte("A", 5, IBM037));
    // a character with no one-byte encoding has no byte
    assertEquals(-1, HexView.charToByte("A\u20AC", 1, LATIN1)); // the euro sign
  }

  @Test public void aByteDecodesBackToItsCharacter() {
    assertEquals("A", HexView.byteToChar(0x41, LATIN1));
    assertEquals("A", HexView.byteToChar(0xC1, IBM037));
    assertEquals("1", HexView.byteToChar(0xF1, IBM037));
    assertEquals("@", HexView.byteToChar(0x40, LATIN1));
    // a lone continuation byte of UTF-8 is not a character
    assertNull(HexView.byteToChar(0x80, UTF8));
  }

  @Test public void aNibbleRebuildsTheByteAndTheCharacter() {
    // EBCDIC: 'A' = C1, 'B' = C2, '1' = F1, '2' = F2
    assertEquals("1", HexView.withNibble("A", 0, true, 0xF, IBM037));  // C1 -> F1
    assertEquals("B", HexView.withNibble("A", 0, false, 0x2, IBM037)); // C1 -> C2
    assertEquals("A", HexView.withNibble("A", 0, true, 0xC, IBM037));  // unchanged
    // ISO-8859-1: 'A' = 41
    assertEquals("@", HexView.withNibble("A", 0, false, 0x0, LATIN1)); // 41 -> 40
    assertEquals("A", HexView.withNibble("A", 0, true, 0x4, LATIN1));  // unchanged
    // a blank past the end of the text is a real byte (0x20)
    assertEquals("!", HexView.withNibble("A", 3, false, 0x1, LATIN1));
  }

  @Test public void aPlaceholderCellHasNoByteToRebuild() {
    // the euro sign has no ISO-8859-1 byte: both of its cells show '-'
    assertEquals(HexView.PLACEHOLDER, HexView.nibbleAt("A\u20AC", 1, true, LATIN1));
    assertNull(HexView.withNibble("A\u20AC", 1, true, 0x4, LATIN1));
  }

  @Test public void theCursorBlockShowsTheDigitOfItsRow() {
    assertEquals('4', HexView.nibbleAt("A", 0, true, LATIN1));
    assertEquals('1', HexView.nibbleAt("A", 0, false, LATIN1));
    assertEquals('C', HexView.nibbleAt("A", 0, true, IBM037));
    assertEquals('1', HexView.nibbleAt("A", 0, false, IBM037));
    // past the end: the charset blank
    assertEquals('2', HexView.nibbleAt("A", 4, true, LATIN1));
    assertEquals('0', HexView.nibbleAt("A", 4, false, LATIN1));
  }

  @Test public void aControlByteKeepsItsOriginalNibbles() {
    // the hex rows are the file bytes, never the U+25A1 painted on the char row
    assertEquals("0", HexView.nibbles("\u0001", 0, 1, true, LATIN1));
    assertEquals("1", HexView.nibbles("\u0001", 0, 1, false, LATIN1));
    assertEquals("00", HexView.hexString("\u0000", 0, 1, LATIN1));
    assertEquals("7F", HexView.hexString("\u007F", 0, 1, LATIN1));
    // ISO-8859-1: the C1 range is one byte per character
    assertEquals("85", HexView.hexString("\u0085", 0, 1, LATIN1));
    assertEquals(0x85, HexView.charToByte("\u0085", 0, LATIN1));
  }

  @Test public void aNibbleCanSetAControlByte() {
    // 0x41 -> 0x01 (SOH) and back, with the real character in the model
    String soh = HexView.withNibble("A", 0, true, 0x0, LATIN1);
    assertEquals("\u0001", soh);
    assertEquals("A", HexView.withNibble(soh, 0, true, 0x4, LATIN1));
    // EBCDIC too: C1 -> 01 is SOH, and 01 back to C1 is 'A'
    assertEquals("\u0001", HexView.withNibble("A", 0, true, 0x0, IBM037));
    assertEquals("A", HexView.withNibble("\u0001", 0, true, 0xC, IBM037));
  }

  @Test public void lfAndCrAreRecordBreaksForTheReader() {
    assertTrue(HexView.isRecordBreak('\n'));
    assertTrue(HexView.isRecordBreak('\r'));
    assertFalse(HexView.isRecordBreak('\u0001'));
    assertFalse(HexView.isRecordBreak('\u0085')); // NEL is not a Java line break
    assertTrue(HexView.MSG_RECORD_BREAK.contains("0A/0D"));
  }

  // --- record fissi (--lrecl): le righe hex vengono dai byte del file -------

  @Test public void byteRowsKeepTheOriginalBytes() {
    // "HELLO" in EBCDIC + 0x15 (NL) + "WORLD": tutti byte veri, non caratteri
    byte[] rec = new byte[] {
        (byte) 0xC8, (byte) 0xC5, (byte) 0xD3, (byte) 0xD3, (byte) 0xD6,
        0x15, (byte) 0xE6, (byte) 0xD6, (byte) 0xD9, (byte) 0xD3, (byte) 0xC4};
    assertEquals("C8C5D3D3D615E6D6D9D3C4", HexView.hexString(rec, 0, rec.length, 0x40));
    assertEquals("CCDDD1EDDDC", HexView.nibbles(rec, 0, rec.length, true, 0x40));
    assertEquals("85336566934", HexView.nibbles(rec, 0, rec.length, false, 0x40));
    assertEquals("15", HexView.hexString(rec, 5, 1, 0x40));
  }

  @Test public void twoBytesThatDecodeToTheSameCharStayDistinct() {
    // 0x15 e 0x25 decodificano entrambi a U+000A: il testo non li distingue,
    // i byte si'
    byte[] rec = new byte[] {0x15, 0x25, 0x40, 0x40};
    String text = new String(rec, IBM037);
    assertEquals("\n\n  ", text);      // il testo non li distingue
    assertEquals("15254040", HexView.hexString(rec, 0, 4, 0x40));
    assertEquals('1', HexView.nibbleAt(rec, 0, true, 0x40));
    assertEquals('5', HexView.nibbleAt(rec, 0, false, 0x40));
    assertEquals('2', HexView.nibbleAt(rec, 1, true, 0x40));
  }

  @Test public void pastTheEndOfTheRecordShowsTheCharsetSpace() {
    byte[] rec = new byte[] {(byte) 0xC1};
    // EBCDIC: oltre il record si mostra 0x40 (spazio), non 0x20
    assertEquals("404040", HexView.hexString(rec, 1, 3, 0x40));
    assertEquals("444", HexView.nibbles(rec, 1, 3, true, 0x40));
    assertEquals("000", HexView.nibbles(rec, 1, 3, false, 0x40));
    // Latin-1: 0x20
    assertEquals("202020", HexView.hexString(rec, 1, 3, 0x20));
    assertEquals('2', HexView.nibbleAt(rec, 1, true, 0x20));
    assertEquals('0', HexView.nibbleAt(rec, 1, false, 0x20));
  }

  @Test public void dataRowsSplitTheHexStringInTwo() {
    byte[] rec = new byte[] {0x40, (byte) 0xC1, (byte) 0xC2, (byte) 0xC3};
    String[] rows = HexView.dataRows(rec, 0, 4, 0x40);
    assertEquals("40C1", rows[0]);
    assertEquals("C2C3", rows[1]);
    // oltre il record: spazi del charset
    String[] wide = HexView.dataRows(rec, 2, 4, 0x40);
    assertEquals("C2C3", wide[0]);
    assertEquals("4040", wide[1]);
    // nessuna larghezza: righe vuote, non un errore
    assertArrayEquals(new String[] {"", ""}, HexView.dataRows(rec, 0, 0, 0x40));
  }

  // ---- record fissi (--lrecl): byte del file o mappatura del menu ----

  @Test public void theFileBytesAreShownOnlyWithTheCharsetTheFileWasReadWith() {
    byte[] rec = new byte[] {(byte) 0x81, 0x40, 0x25};
    assertSame(rec, HexView.rawBytes(rec, IBM037, IBM037));
    assertSame(rec, HexView.rawBytes(rec, LATIN1, LATIN1));
    assertTrue(HexView.sameCharset(IBM037, IBM037));
    // un altro Charset Hex: i nibble si ricavano dal testo (menu operativo)
    assertFalse(HexView.sameCharset(IBM037, LATIN1));
    assertNull(HexView.rawBytes(rec, IBM037, LATIN1));
    assertNull(HexView.rawBytes(rec, LATIN1, IBM037));
    // EDIT e VIEW di righe di testo non hanno byte di record
    assertNull(HexView.rawBytes(null, IBM037, IBM037));
    assertFalse(HexView.sameCharset(null, IBM037));
  }

  /** demo-01.txt con {@code --charset latin1 --lrecl 10}: il primo record e'
   *  "aaa bbb t\n"; scelto IBM037 nel menu Charset Hex i nibble devono essere
   *  EBCDIC (a=81, b=82, spazio=40, t=A3, LF=15), non i byte Latin-1 del file. */
  @Test public void aFixedRecordMappedWithAnotherCharsetFollowsTheMenu() {
    String record1 = "aaa bbb t\n";
    assertEquals("8181814082828240A315", HexView.hexString(record1, 0, 10, IBM037));
    // oltre il record: lo spazio del charset scelto (0x40), non 0x20
    assertEquals("8181814082828240A315" + "4040",
        HexView.hexString(record1, 0, 12, IBM037));
    assertEquals("6161612062626220", HexView.hexString(record1, 0, 8, LATIN1));
    assertArrayEquals(new String[] {"81818140", "82828240"},
        HexView.dataRows(record1, 0, 8, IBM037));
  }

  // ---- NULLS ON: il padding formale non mostra nibble ----

  @Test public void formalPaddingShowsBlanksInsteadOfTheBlankByte() {
    String text = "HELLO  "; // 2 real trailing blanks, then formal to LRECL 10
    assertEquals("4444422   ", HexView.nibbles(text, 0, 10, true, LATIN1, text.length(), 10));
    assertEquals("85CCF00   ", HexView.nibbles(text, 0, 10, false, LATIN1, text.length(), 10));
    // without the formal boundary the old behaviour is unchanged (blank byte)
    assertEquals("4444422222", HexView.nibbles(text, 0, 10, true, LATIN1));
    assertEquals("85CCF00000", HexView.nibbles(text, 0, 10, false, LATIN1));
    // the cursor glyph uses the same rule
    assertEquals(' ', HexView.nibbleAt(text, 8, true, LATIN1, text.length(), 10));
    assertEquals('2', HexView.nibbleAt(text, 6, true, LATIN1, text.length(), 10));
  }

  @Test public void hexDataAlsoHidesTheFormalDigits() {
    String text = "HELLO  ";
    String[] rows = HexView.dataRows(text, 0, 10, LATIN1, text.length(), 10);
    // "48454C4C4F" + "2020" + six blanks (three formal characters, two each)
    assertEquals("48454C4C4F", rows[0]);
    assertEquals("2020      ", rows[1]);
    // an empty record is entirely formal: two empty hex rows of the full width
    assertArrayEquals(new String[] {"          ", "          "},
        HexView.dataRows("", 0, 10, LATIN1, 0, 10));
  }

  // ---- fixed-record EDIT: il padding oltre il testo e' sempre 0x00 ----

  @Test public void fixedEditPadsWithZeroBytesWhateverTheCharset() {
    String text = "AB";
    // ISO-8859-1: A=41 B=42, then 00 00 for the two formal cells
    assertEquals("41420000", HexView.fixedHexString(text, 0, 4, LATIN1));
    // IBM037: A=C1 B=C2, then 00 00 (not the EBCDIC blank 0x40)
    assertEquals("C1C20000", HexView.fixedHexString(text, 0, 4, IBM037));
    assertArrayEquals(new String[] {"C1C2", "0000"}, HexView.fixedDataRows(text, 0, 4, IBM037));
  }

  @Test public void fixedEditPaddingNibblesAreZero() {
    String text = "A";
    assertEquals("C00", HexView.fixedNibbles(text, 0, 3, true, IBM037));
    assertEquals("100", HexView.fixedNibbles(text, 0, 3, false, IBM037));
    // an empty record is all zero padding, never the charset blank
    assertEquals("000", HexView.fixedNibbles("", 0, 3, true, IBM037));
    assertEquals("000", HexView.fixedNibbles("", 0, 3, false, IBM037));
  }

  @Test public void fixedEditShowsPlaceholdersForUnencodableCharacters() {
    String text = "\u20AC"; // no ISO-8859-1 byte
    assertEquals(HexView.PLACEHOLDER, HexView.fixedNibbles(text, 0, 1, true, LATIN1).charAt(0));
    assertEquals("--00", HexView.fixedHexString(text, 0, 2, LATIN1));
  }

  // ---- oltre LRECL: nessun nibble, nemmeno il padding formale --------------

  @Test public void freeTextPastTheRecordShowsNoNibbles() {
    String text = "HELLO";
    // LRECL 6, finestra 10: "HELLO" + blank byte solo fino a 6, poi vuoto
    assertEquals("444442", HexView.nibbles(text, 0, 6, true, LATIN1, Integer.MAX_VALUE, 6));
    assertEquals("85CCF0", HexView.nibbles(text, 0, 6, false, LATIN1, Integer.MAX_VALUE, 6));
    assertEquals("444442    ",
        HexView.nibbles(text, 0, 10, true, LATIN1, Integer.MAX_VALUE, 6));
    assertEquals("85CCF0    ",
        HexView.nibbles(text, 0, 10, false, LATIN1, Integer.MAX_VALUE, 6));
    // NULLS ON cambia solo la parte formale, non le colonne oltre il record
    assertEquals("44444     ", HexView.nibbles(text, 0, 10, true, LATIN1, text.length(), 6));
    // il cursore segue la stessa regola
    assertEquals(' ', HexView.nibbleAt(text, 8, true, LATIN1, Integer.MAX_VALUE, 6));
    assertEquals(' ', HexView.nibbleAt(text, 6, true, LATIN1, Integer.MAX_VALUE, 6));
    assertEquals('2', HexView.nibbleAt(text, 5, true, LATIN1, Integer.MAX_VALUE, 6));
    assertEquals("  ", HexView.nibbles(text, 6, 2, true, LATIN1, Integer.MAX_VALUE, 6));
  }

  @Test public void hexDataPastTheRecordIsBlank() {
    String text = "HI";
    String[] rows = HexView.dataRows(text, 0, 6, LATIN1, Integer.MAX_VALUE, 4);
    // "4849" + blank byte a colonna 2 + colonna 3, poi due celle vuote
    assertEquals("484920", rows[0]);
    // seconda metà: le due celle dentro il record, poi le due oltre (vuote)
    assertEquals("20    ", rows[1]);
    assertArrayEquals(new String[] {"48", "49"},
        HexView.dataRows(text, 0, 2, LATIN1, Integer.MAX_VALUE, 2));
  }

  @Test public void fixedEditZeroPaddingStopsAtTheRecord() {
    String text = "A";
    assertEquals("C00  ", HexView.fixedNibbles(text, 0, 5, true, IBM037, 3));
    assertEquals("100  ", HexView.fixedNibbles(text, 0, 5, false, IBM037, 3));
    assertEquals("C10000    ", HexView.fixedHexString(text, 0, 5, IBM037, 3));
    assertArrayEquals(new String[] {"C10", "000"}, HexView.fixedDataRows(text, 0, 3, IBM037, 3));
    // senza LRECL (0) resta il comportamento storico: 0x00 fino alla larghezza
    assertEquals("C0000", HexView.fixedNibbles(text, 0, 5, true, IBM037));
  }

  @Test public void fixedViewBytesPadOnlyUpToTheRecord() {
    byte[] rec = new byte[] {(byte) 0xC8, (byte) 0xC5}; // "HE", record corto
    // LRECL 4: i due byte veri, lo spazio (0x40) nelle due celle mancanti
    assertEquals("C8C54040", HexView.hexString(rec, 0, 4, 0x40, 4));
    assertEquals("CC44", HexView.nibbles(rec, 0, 4, true, 0x40, 4));
    // oltre LRECL il padding non si vede piu'
    assertEquals("C8C54040    ", HexView.hexString(rec, 0, 6, 0x40, 4));
    assertEquals("CC44  ", HexView.nibbles(rec, 0, 6, true, 0x40, 4));
    assertEquals("8500  ", HexView.nibbles(rec, 0, 6, false, 0x40, 4));
    assertEquals(' ', HexView.nibbleAt(rec, 4, true, 0x40, 4));
    assertEquals('4', HexView.nibbleAt(rec, 3, true, 0x40, 4));
  }
}
