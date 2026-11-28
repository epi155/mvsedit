package mvsedit.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class PrefixFieldTest {
  @Test public void overwriteAtCursor() {
    assertEquals("C", PrefixField.writeAt("", 0, 'c')); // uppercase like 3270
    assertEquals("CX", PrefixField.writeAt("C", 1, 'x'));
    assertEquals("M", PrefixField.writeAt("C", 0, 'm'));
  }
  @Test public void deleteBlanks() {
    assertEquals("C", PrefixField.deleteAt("CC", 1));
    assertEquals("", PrefixField.deleteAt("C", 0));
    assertEquals("", PrefixField.writeAt(null, 9, 'x').isEmpty() ? "" : "unreachable");
  }
  @Test public void eraseFromCursor() {
    assertEquals("I", PrefixField.eraseFrom("I3", 1));
    assertEquals("", PrefixField.eraseFrom("I3", 0));
    assertEquals("ABC", PrefixField.eraseFrom("ABCDEF", 3));
    assertEquals("", PrefixField.eraseFrom("", 0));
    assertEquals("AB", PrefixField.eraseFrom("AB", 6)); // past the field: unchanged
    assertEquals("", PrefixField.eraseFrom("AB", -1)); // clamped to start
    assertEquals("", PrefixField.eraseFrom(null, 0));
  }
}
