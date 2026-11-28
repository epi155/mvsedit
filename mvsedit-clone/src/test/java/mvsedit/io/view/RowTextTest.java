package mvsedit.io.view;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Il taglio del testo di una riga (tetto in byte e confine di carattere UTF-8). */
public class RowTextTest {
  private static final Charset UTF8 = StandardCharsets.UTF_8;

  @Test public void decodesTheWholeRowInsideTheLimit() {
    byte[] b = "ciao".getBytes(UTF8);
    assertEquals("ciao", RowText.decode(b, 0, b.length, 10, UTF8));
    assertEquals("ciao", RowText.decode(b, 0, b.length, 4, UTF8)); // esattamente al limite
    assertEquals("ia", RowText.decode(b, 1, 2, 10, UTF8));         // con offset
  }

  @Test public void cutsAtTheLimit() {
    byte[] b = "abcdef".getBytes(UTF8);
    assertEquals("abc", RowText.decode(b, 0, b.length, 3, UTF8));
    assertEquals("", RowText.decode(b, 0, b.length, 0, UTF8));
  }

  @Test public void aCutUtf8CharacterLosesItsReplacementChar() {
    // 'è' in UTF-8 e' C3 A8: un taglio a 4 byte lascia il primo byte di 'è'
    byte[] b = "abcèx".getBytes(UTF8);
    assertEquals("abc", RowText.decode(b, 0, b.length, 4, UTF8));
    // al limite pari il carattere c'e' tutto e resta
    assertEquals("abcè", RowText.decode(b, 0, b.length, 5, UTF8));
  }

  @Test public void aReplacementCharInsideTheRowIsNotText() {
    byte[] b = "a\uFFFDb".getBytes(UTF8); // U+FFFD scritto davvero nel file
    assertEquals("a\uFFFDb", RowText.decode(b, 0, b.length, 10, UTF8));
  }
}
