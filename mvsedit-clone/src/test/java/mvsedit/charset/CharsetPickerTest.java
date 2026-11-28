package mvsedit.charset;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** La lista in modifica del popup: aggiunte, rimozioni e protezione dell'attivo. */
public class CharsetPickerTest {
  private static CharsetPicker picker(CharsetContext ctx, List<String> names, String active) {
    return new CharsetPicker(CharsetSelection.defaults(ctx).withNames(names).withActive(active));
  }

  @Test public void addAppendsOnlySelectableNamesOnce() {
    CharsetPicker p = picker(CharsetContext.HEX, List.of("ISO-8859-1"), "ISO-8859-1");
    assertTrue(p.add("IBM280"));
    assertFalse(p.add("IBM280"), "doppione");
    assertFalse(p.add("utf8"), "UTF-8 non e' single-byte: non si aggiunge in Hex");
    assertFalse(p.add("NOPE"));
    assertFalse(p.add(null));
    assertEquals(List.of("ISO-8859-1", "IBM280"), p.names());
  }

  @Test public void aliasesAreCanonicalized() {
    CharsetPicker p = picker(CharsetContext.HEX, List.of("ISO-8859-1"), "ISO-8859-1");
    assertFalse(p.add("latin1"), "alias di un charset gia' presente");
    assertEquals(1, p.names().size());
    assertTrue(p.add("cp037"));
    assertTrue(p.contains("IBM037"));
  }

  @Test public void theActiveCharsetCannotBeRemoved() {
    CharsetPicker p = picker(CharsetContext.HEX, List.of("ISO-8859-1", "IBM037"), "IBM037");
    assertFalse(p.remove("IBM037"), "l'attivo e' protetto");
    assertTrue(p.contains("IBM037"));
    assertTrue(p.remove("ISO-8859-1"));
    assertFalse(p.remove("ISO-8859-1"), "gia' tolto");
    assertFalse(p.remove("NOPE"));
    assertEquals(List.of("IBM037"), p.names());
  }

  @Test public void removalNeverEmptiesTheList() {
    // l'unico elemento rimasto e' sempre l'attivo, quindi non e' removibile
    CharsetPicker p = picker(CharsetContext.FILE, List.of("UTF-8"), "UTF-8");
    assertFalse(p.remove("UTF-8"));
    assertFalse(p.names().isEmpty());
  }

  @Test public void fileContextAcceptsMultibyteButNotEbcdic() {
    CharsetPicker p = picker(CharsetContext.FILE, List.of("UTF-8"), "UTF-8");
    assertTrue(p.add("Shift_JIS"));
    assertFalse(p.add("IBM037"));
    assertEquals(List.of("UTF-8", "Shift_JIS"), p.names());
  }
}
