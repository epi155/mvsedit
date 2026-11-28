package mvsedit.charset;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;

/**
 * La selezione persistita: default, round-trip, casi limite (lista vuota, nomi
 * sconosciuti, attivo fuori lista, doppioni).
 */
public class CharsetSelectionTest {
  private Preferences tmp(String name) {
    return Preferences.userRoot().node("mvsedit/clone-test-" + name);
  }

  private static void clean(Preferences p) {
    try { p.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
  }

  @Test public void defaultsMatchTheSpec() {
    assertEquals(List.of("ISO-8859-1", "IBM037"), CharsetSelection.defaults(CharsetContext.HEX).names());
    assertEquals("ISO-8859-1", CharsetSelection.defaults(CharsetContext.HEX).active());
    assertEquals(List.of("UTF-8", "ISO-8859-1"), CharsetSelection.defaults(CharsetContext.FILE).names());
    assertEquals("UTF-8", CharsetSelection.defaults(CharsetContext.FILE).active());
    // il default non e' mai vuoto e sta nel catalogo
    for (CharsetContext c : CharsetContext.values())
      assertFalse(CharsetSelection.defaultNames(c).isEmpty());
  }

  @Test public void emptyPreferencesGiveTheDefaults() {
    Preferences p = tmp("charset-empty");
    try {
      assertEquals(List.of("ISO-8859-1", "IBM037"), CharsetSelection.load(CharsetContext.HEX, p).names());
      assertEquals(List.of("UTF-8", "ISO-8859-1"), CharsetSelection.load(CharsetContext.FILE, p).names());
    } finally {
      clean(p);
    }
  }

  @Test public void listAndActiveRoundTrip() {
    Preferences p = tmp("charset-rt");
    try {
      CharsetSelection sel = CharsetSelection.defaults(CharsetContext.HEX)
          .withNames(List.of("ISO-8859-1", "IBM280", "windows-1252"))
          .withActive("IBM280");
      sel.save(p);
      CharsetSelection back = CharsetSelection.load(CharsetContext.HEX, p);
      assertEquals(sel.names(), back.names());
      assertEquals("IBM280", back.active());
      // gli altri contesti non sono toccati
      assertEquals(List.of("UTF-8", "ISO-8859-1"), CharsetSelection.load(CharsetContext.FILE, p).names());
    } finally {
      clean(p);
    }
  }

  @Test public void emptySavedListFallsBackToTheDefaults() {
    Preferences p = tmp("charset-blank");
    try {
      p.put("charset.hex.list", "");
      assertEquals(List.of("ISO-8859-1", "IBM037"), CharsetSelection.load(CharsetContext.HEX, p).names());
      p.put("charset.hex.list", " , ,");
      assertEquals(List.of("ISO-8859-1", "IBM037"), CharsetSelection.load(CharsetContext.HEX, p).names());
    } finally {
      clean(p);
    }
  }

  @Test public void unknownOrForeignNamesAreDropped() {
    Preferences p = tmp("charset-junk");
    try {
      // UTF-8 non e' valido per Hex (multibyte), "NOPE" non esiste, il doppione va tolto
      p.put("charset.hex.list", "ISO-8859-1, NOPE, UTF-8, IBM280, iso-8859-1");
      assertEquals(List.of("ISO-8859-1", "IBM280"),
          CharsetSelection.load(CharsetContext.HEX, p).names());
      // un solo nome valido rimasto: la lista non si svuota
      p.put("charset.hex.list", "UTF-16");
      assertEquals(List.of("ISO-8859-1", "IBM037"),
          CharsetSelection.load(CharsetContext.HEX, p).names());
    } finally {
      clean(p);
    }
  }

  @Test public void activeOutsideTheListBecomesTheFirst() {
    Preferences p = tmp("charset-active");
    try {
      p.put("charset.hex.list", "IBM280,ISO-8859-1");
      p.put("charset.find", "IBM1047"); // non e' nella lista
      assertEquals("IBM280", CharsetSelection.load(CharsetContext.HEX, p).active());
      p.put("charset.find", "nope");
      assertEquals("IBM280", CharsetSelection.load(CharsetContext.HEX, p).active());
      // un alias viene canonizzato
      p.put("charset.find", "latin1");
      p.put("charset.hex.list", "ISO-8859-1,IBM280");
      assertEquals("ISO-8859-1", CharsetSelection.load(CharsetContext.HEX, p).active());
    } finally {
      clean(p);
    }
  }

  @Test public void withNamesKeepsTheActiveWhenItIsStillThere() {
    CharsetSelection sel = CharsetSelection.defaults(CharsetContext.HEX).withActive("IBM037");
    assertEquals("IBM037", sel.withNames(List.of("IBM037", "IBM280")).active());
    assertEquals("IBM037", sel.withNames(List.of("IBM280", "IBM037")).active());
    // attivo sparito: vale il primo della nuova lista (l'UI non lo permette, ma il modello regge)
    assertEquals("IBM280", sel.withNames(List.of("IBM280")).active());
  }

  @Test public void saveActivePersistsTheCanonicalName() {
    Preferences p = tmp("charset-save-active");
    try {
      CharsetSelection.saveActive(CharsetContext.HEX, "latin1", p);
      assertEquals("ISO-8859-1", p.get("charset.find", ""));
      CharsetSelection.saveActive(CharsetContext.HEX, "UTF-8", p); // non valido per Hex
      assertEquals("ISO-8859-1", p.get("charset.find", ""));
      CharsetSelection.saveActive(CharsetContext.FILE, "IBM037", p); // non valido per File
      assertNull(p.get("charset.save", null));
    } finally {
      clean(p);
    }
  }

  @Test public void everySelectableNameIsUsable() {
    for (CharsetContext c : CharsetContext.values()) {
      CharsetSelection sel = CharsetSelection.defaults(c)
          .withNames(CharsetSelection.selectableNames(c));
      assertEquals(CharsetSelection.selectableNames(c), sel.names());
      assertFalse(sel.names().isEmpty());
    }
  }
}
