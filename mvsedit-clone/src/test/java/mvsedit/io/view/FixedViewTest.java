package mvsedit.io.view;

import mvsedit.io.Adapters;
import mvsedit.model.Buffer;
import mvsedit.view.CtrlGlyphs;
import mvsedit.view.HexView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * La VIEW a record fissi ({@code --charset --lrecl}): la sessione e' pronta
 * subito (nessun indice), il testo e' il record decodificato e paddato, i byte
 * grezzi restano disponibili per HEX e LRECL non si ricalcola ne' si cambia.
 */
public class FixedViewTest {
  @TempDir Path dir;

  private static final Charset IBM037 = Charset.forName("IBM037");
  private static final Charset LATIN1 = StandardCharsets.ISO_8859_1;

  private Path write(String name, byte[] bytes) throws IOException {
    Path p = dir.resolve(name);
    Files.write(p, bytes);
    return p;
  }

  /** Tre record EBCDIC da 20 byte: testo, un byte 0x15 (alias di U+000A) e 0x00. */
  private static byte[] ebcdicRecords() {
    byte[] sp = new byte[20];
    Arrays.fill(sp, (byte) 0x40);
    byte[] r1 = sp.clone();
    System.arraycopy("HELLO".getBytes(IBM037), 0, r1, 0, 5);
    r1[5] = 0x15;
    System.arraycopy("WORLD".getBytes(IBM037), 0, r1, 6, 5);
    r1[11] = 0x00;
    byte[] r2 = sp.clone();
    System.arraycopy("SECOND".getBytes(IBM037), 0, r2, 0, 6);
    byte[] r3 = "LAST".getBytes(IBM037); // corto: l'ultimo record viene paddato
    byte[] all = new byte[20 + 20 + r3.length];
    System.arraycopy(r1, 0, all, 0, 20);
    System.arraycopy(r2, 0, all, 20, 20);
    System.arraycopy(r3, 0, all, 40, r3.length);
    return all;
  }

  @Test public void aFixedSessionIsReadyImmediately() throws Exception {
    Path p = write("f.dat", ebcdicRecords());
    try (ViewSession s = ViewSession.startFixed(p, IBM037, 20)) {
      assertTrue(s.isFixed());
      assertTrue(s.isReady());
      assertFalse(s.isIndexing());
      assertEquals(3, s.size());
      assertEquals(20, s.lrecl());
      assertEquals(20, s.maxLineBytes());
      assertEquals(IBM037, s.charset());
      assertEquals(0x40, s.spaceByte() & 0xFF);
      // il testo e' il record decodificato, padding compreso
      assertEquals("HELLO\nWORLD\u0000" + " ".repeat(8), s.text(0));
      assertEquals(20, s.text(0).length());
      assertEquals("SECOND              ", s.text(1));
      assertEquals("LAST                ", s.text(2));
      // i byte grezzi restano quelli del file (0x15 non torna da U+000A)
      assertArrayEquals(Arrays.copyOf(ebcdicRecords(), 20), s.rowBytes(0));
      assertEquals("C8C5D3D3D615E6D6D9D3C40040404040",
          HexView.hexString(s.rowBytes(0), 0, 16, s.spaceByte()));
      assertEquals(0x15, s.rowBytes(0)[5] & 0xFF);
      // l'ultimo record e' paddato con lo spazio EBCDIC, non con 0x20
      assertEquals(20, s.rowBytes(2).length);
      assertEquals(0x40, s.rowBytes(2)[19] & 0xFF);
    }
  }

  @Test public void textModeSessionsHaveNoRawBytes() throws Exception {
    Path p = dir.resolve("t.txt");
    Files.writeString(p, "aa\nbbb\n");
    try (ViewSession s = ViewSession.startSync(p, StandardCharsets.UTF_8)) {
      assertFalse(s.isFixed());
      assertNull(s.rowBytes(0));
      assertEquals(3, s.lrecl()); // riga piu' lunga
    }
  }

  @Test public void theFixedCharsetIsNeverRewrittenByTheUtf8Fallback() throws Exception {
    // lo stesso file letto come UTF-8 non e' valido: la VIEW normale ripiega su
    // ISO-8859-1, quella a record fissi deve tenere il charset esplicito
    Path p = write("bad.dat", new byte[] {(byte) 0xC8, (byte) 0x85, (byte) 0x40});
    try (ViewSession s = ViewSession.startFixed(p, IBM037, 3)) {
      assertEquals(IBM037, s.charset());
      assertEquals("He ", s.text(0)); // decodifica IBM037, non ISO-8859-1
    }
  }

  @Test public void anEmptyFileHasNoRecords() throws Exception {
    Path p = write("empty.dat", new byte[0]);
    try (ViewSession s = ViewSession.startFixed(p, LATIN1, 80)) {
      assertEquals(0, s.size());
      assertEquals(80, s.lrecl());
      assertEquals("", s.text(0));
      assertNull(s.rowBytes(0));
    }
  }

  @Test public void theReaderRejectsANonPositiveLrecl() throws Exception {
    Path p = write("z.dat", new byte[] {1, 2, 3});
    assertThrows(IllegalArgumentException.class, () -> ViewSession.startFixed(p, LATIN1, 0));
  }

  @Test public void loadFixedBuildsAReadOnlyBuffer() throws Exception {
    Path p = write("buf.dat", ebcdicRecords());
    Buffer b = Adapters.loadFixed(p, IBM037, 20);
    assertTrue(b.isView());
    assertFalse(b.isEdit());
    assertTrue(b.isFixedLrecl());
    assertEquals(3, b.size());
    assertEquals(20, b.getLrecl());
    assertEquals(IBM037.name(), b.getReadCharset());
    assertEquals(1, b.getProfile().leftBound);
    assertEquals(20, b.getProfile().rightBound); // bound di default: il record
    assertTrue(b.getOpenNote().contains("FIXED"), b.getOpenNote());
    assertTrue(b.getOpenNote().contains("IBM037"), b.getOpenNote());
    // il testo e' quello della sessione, paddato
    assertEquals("SECOND              ", b.text(1));
    // i byte per HEX sono quelli del file
    assertArrayEquals(Arrays.copyOfRange(ebcdicRecords(), 20, 40), b.rowBytes(1));
    assertEquals(0x15, b.rowBytes(0)[5] & 0xFF);
    assertEquals(0x40, b.spaceByte());
  }

  @Test public void scanModeReadsTheSameRecordTextWithOrWithoutTheCache() throws Exception {
    Path p = write("scan.dat", ebcdicRecords());
    try (ViewSession s = ViewSession.startFixed(p, IBM037, 20)) {
      String second = s.text(1);
      String last = s.text(2); // ultimo record corto: paddato fino a lrecl
      assertEquals("SECOND              ", second);
      assertEquals(20, last.length());
      s.setScan(true);
      assertEquals(second, s.text(1));
      assertEquals(last, s.text(2));
      s.setScan(false);
      assertFalse(s.isScan());
      assertEquals(second, s.text(1));
    }
  }

  @Test public void lreclIsAnAttributeOfTheFileAndCannotBeChanged() throws Exception {
    Buffer b = Adapters.loadFixed(write("fixed.dat", ebcdicRecords()), IBM037, 20);
    b.setLrecl(80);          // ignorato: la larghezza viene dal file
    assertEquals(20, b.getLrecl());
    b.scanLrecl();           // nessun ricalcolo dal contenuto
    assertEquals(20, b.getLrecl());
    b.refreshViewMeta();     // idempotente
    assertEquals(20, b.getLrecl());
    assertEquals(20, b.getProfile().rightBound);
  }

  @Test public void aFixedViewDeeperThanTheFileKeepsItsLrecl() throws Exception {
    // un file di 4 byte con lrecl 250: un solo record, paddato fino a 250
    Buffer b = Adapters.loadFixed(write("short.dat", "ciao".getBytes(LATIN1)), LATIN1, 250);
    assertEquals(1, b.size());
    assertEquals(250, b.getLrecl());
    assertEquals(250, b.text(0).length());
    assertEquals("ciao" + " ".repeat(246), b.text(0));
    assertEquals(0x20, b.rowBytes(0)[249] & 0xFF);
  }

  /**
   * Un record fisso oltre il tetto della VIEW non materializza piu' l'intero
   * record (una `--lrecl` enorme non deve finire la memoria al primo paint):
   * il testo si ferma al tetto e l'apertura lo annuncia.
   */
  @Test public void aFixedRecordOverTheCapIsTruncatedWithANote() throws Exception {
    int lrecl = ViewSession.MAX_TEXT_BYTES + 1000;
    Buffer b = Adapters.loadFixed(write("huge.dat", "ciao".getBytes(LATIN1)), LATIN1, lrecl);
    assertEquals(1, b.size());
    assertEquals(lrecl, b.getLrecl()); // la LRECL resta quella del file
    assertEquals(ViewSession.MAX_TEXT_BYTES, b.text(0).length());
    assertTrue(b.text(0).startsWith("ciao"));
    assertFalse(ViewSession.truncationNote(b.getLrecl()).isEmpty());
  }

  @Test public void controlBytesAreSquaresOnScreenButKeepTheirHex() throws Exception {
    Buffer b = Adapters.loadFixed(write("ctrl.dat", ebcdicRecords()), IBM037, 20);
    String shown = CtrlGlyphs.display(b.text(0));
    assertEquals(20, shown.length());
    assertTrue(shown.startsWith("HELLO"), shown);
    assertEquals('\u25A1', shown.charAt(5));   // 0x15
    assertEquals('\u25A1', shown.charAt(11));  // 0x00
    assertEquals("15", HexView.hexString(b.rowBytes(0), 5, 1, b.spaceByte()));
    assertEquals("00", HexView.hexString(b.rowBytes(0), 11, 1, b.spaceByte()));
  }

  @Test public void anySingleByteCharsetWorksForFixedRecords() throws Exception {
    // IBM500 non e' nella lista storica di --charset ma e' single-byte come i
    // charset del menu Charset Hex: i record fissi devono leggerlo
    Charset ibm500 = Charset.forName("IBM500");
    Buffer b = Adapters.loadFixed(write("i500.dat", "AB C".getBytes(ibm500)), ibm500, 6);
    assertEquals(1, b.size());
    assertEquals(6, b.getLrecl());
    assertEquals("AB C  ", b.text(0));            // padding = spazio EBCDIC
    assertEquals(ibm500.name(), b.getReadCharset());
    assertEquals(0x40, b.spaceByte());
    assertEquals("C1C240C34040", HexView.hexString(b.rowBytes(0), 0, 6, b.spaceByte()));
  }
}
