package mvsedit.view;

import javax.swing.text.BadLocationException;
import javax.swing.text.PlainDocument;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Il campo numerico del popup `LRECL`: solo cifre, al massimo 10 (quante ne
 * servono a `Integer.MAX_VALUE`). Il filtro e' logica pura di documento, quindi
 * si prova headless come se si digitasse.
 */
public class DigitsFilterTest {
  private static PlainDocument doc(int max) {
    PlainDocument d = new PlainDocument();
    d.setDocumentFilter(new DigitsFilter(max));
    return d;
  }

  @Test public void lettersAndSignsNeverEnter() throws Exception {
    PlainDocument d = doc(10);
    d.insertString(0, "12a3", null);
    assertEquals("123", d.getText(0, d.getLength()));
    d.insertString(0, "-5", null);
    assertEquals("5123", d.getText(0, d.getLength()));
    d.insertString(0, "x", null);
    assertEquals("5123", d.getText(0, d.getLength()));
  }

  @Test public void theFieldStopsAtTheMaximum() throws Exception {
    PlainDocument d = doc(3);
    d.insertString(0, "1234", null);
    assertEquals("123", d.getText(0, d.getLength()));
    d.insertString(3, "9", null);
    assertEquals("123", d.getText(0, d.getLength()));
    // cancellare libera posto
    d.remove(1, 1);
    assertEquals("13", d.getText(0, d.getLength()));
    d.insertString(2, "456", null); // resta posto per una sola cifra
    assertEquals("134", d.getText(0, d.getLength()));
  }

  @Test public void replacingASelectionCountsTheFreedDigits() throws Exception {
    PlainDocument d = doc(4);
    d.insertString(0, "1234", null);
    // sostituire 2 cifre con 5: c'e' posto solo per 2 (il campo tiene 4 cifre)
    d.replace(1, 2, "98765", null);
    assertEquals("1984", d.getText(0, d.getLength()));
  }

  @Test public void aNonDigitOverASelectionDeletesIt() throws Exception {
    PlainDocument d = doc(5);
    d.insertString(0, "123", null);
    d.replace(0, 2, "ab", null);
    assertEquals("3", d.getText(0, d.getLength()));
  }

  @Test public void maxDigitsIsAtLeastOne() {
    assertEquals(1, new DigitsFilter(0).maxDigits());
    assertEquals(1, new DigitsFilter(-3).maxDigits());
    assertEquals(10, new DigitsFilter(10).maxDigits());
    assertEquals(RecordWidth.MAX_DIGITS, new DigitsFilter(RecordWidth.MAX_DIGITS).maxDigits());
  }

  @Test public void aTenDigitValueFitsTheLreclPopup() throws Exception {
    PlainDocument d = doc(RecordWidth.MAX_DIGITS);
    String max = String.valueOf(Integer.MAX_VALUE); // 2147483647, 10 cifre
    d.insertString(0, max, null);
    assertEquals(max, d.getText(0, d.getLength()));
    assertEquals(Integer.MAX_VALUE, RecordWidth.parse(d.getText(0, d.getLength())));
  }
}
