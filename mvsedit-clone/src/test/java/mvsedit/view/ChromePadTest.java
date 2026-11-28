package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class ChromePadTest {
  @Test public void padsShorter() {
    assertEquals("AB   ", ChromePad.padToWidth("AB", 5));
  }
  @Test public void exactUnchanged() {
    assertEquals("ABC", ChromePad.padToWidth("ABC", 3));
  }
  @Test public void truncatesLonger() {
    assertEquals("AB", ChromePad.padToWidth("ABCD", 2));
  }
  @Test public void nullAndEmpty() {
    assertEquals("   ", ChromePad.padToWidth(null, 3));
    assertEquals("", ChromePad.padToWidth("AB", 0));
    assertEquals("", ChromePad.padToWidth("AB", -1));
  }
}
