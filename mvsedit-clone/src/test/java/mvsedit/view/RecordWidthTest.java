package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Il testo della larghezza record nella status bar bassa: "LRECL nnn" quando e'
 * un valore del profilo, "FIXED nnn" quando viene dal file (--lrecl) e non si
 * puo' cambiare.
 */
public class RecordWidthTest {
  @Test public void fixedReplacesTheWordLrecl() {
    assertEquals("LRECL 80", RecordWidth.label(80, false));
    assertEquals("FIXED 250", RecordWidth.label(250, true));
    assertEquals("FIXED 1", RecordWidth.label(1, true));
    // niente valori negativi nel testo (non devono capitare, ma il testo regge)
    assertEquals("FIXED 0", RecordWidth.label(-7, true));
  }

  @Test public void theTooltipSaysWhetherItCanBeChanged() {
    assertTrue(RecordWidth.tooltip(false).contains("double click"));
    String fixed = RecordWidth.tooltip(true);
    assertTrue(fixed.startsWith("FIXED"), fixed);
    assertTrue(fixed.contains("cannot be changed"), fixed);
  }

  @Test public void theRefusalMessageNamesTheLength() {
    String msg = RecordWidth.fixedMessage(250);
    assertTrue(msg.startsWith("FIXED"), msg);
    assertTrue(msg.contains("250"), msg);
    assertTrue(msg.contains("--lrecl"), msg);
  }

  /** Il campo del popup: interi positivi, niente tetto oltre a quello dell'int. */
  @Test public void thePopupValueIsAnyPositiveInt() {
    assertEquals(1, RecordWidth.parse("1"));
    assertEquals(80, RecordWidth.parse("80"));
    assertEquals(80, RecordWidth.parse("  80 "));
    assertEquals(1_000_000, RecordWidth.parse("1000000"));
    assertEquals(Integer.MAX_VALUE, RecordWidth.parse(String.valueOf(Integer.MAX_VALUE)));
    // fuori valore: vuoto, zero, negativi, non cifre, oltre l'int (10 cifre)
    assertEquals(-1, RecordWidth.parse(null));
    assertEquals(-1, RecordWidth.parse(""));
    assertEquals(-1, RecordWidth.parse("0"));
    assertEquals(-1, RecordWidth.parse("000"));
    assertEquals(-1, RecordWidth.parse("-5"));
    assertEquals(-1, RecordWidth.parse("12a"));
    assertEquals(-1, RecordWidth.parse("2147483648"));
    assertEquals(-1, RecordWidth.parse("9999999999"));
  }

  @Test public void theFieldKeepsTenDigitsForIntegerMaxValue() {
    assertEquals(10, RecordWidth.MAX_DIGITS); // Integer.MAX_VALUE = 10 cifre
  }
}
