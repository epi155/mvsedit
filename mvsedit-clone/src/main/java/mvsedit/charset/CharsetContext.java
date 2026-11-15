package mvsedit.charset;

import java.util.List;

/**
 * I due contesti in cui l'applicazione usa un charset:
 *
 * <pre>
 *   HEX   - byte di FIND X'..' e righe HEX (HX/HXX): un byte deve essere un
 *           carattere, quindi solo charset single-byte
 *   FILE  - lettura e scrittura del file su disco: solo charset con i
 *           terminatori di riga ASCII (niente EBCDIC, niente UTF-16/32)
 * </pre>
 *
 * <p>Titolo del menu, chiavi delle preferenze e selezione di default stanno qui,
 * cosi' il modello non dipende dai menu.
 */
public enum CharsetContext {
  HEX("Charset Hex", "charset.find", "charset.hex.list",
      List.of("ISO-8859-1", "IBM037")),
  FILE("Charset File", "charset.save", "charset.file.list",
      List.of("UTF-8", "ISO-8859-1"));

  private final String title;
  private final String activeKey;
  private final String listKey;
  private final List<String> defaults;

  CharsetContext(String title, String activeKey, String listKey, List<String> defaults) {
    this.title = title;
    this.activeKey = activeKey;
    this.listKey = listKey;
    this.defaults = defaults;
  }

  /** Titolo del menu e del popup ("Charset Hex" / "Charset File"). */
  public String title() { return title; }

  /** Chiave delle preferenze del charset attivo (quella storica). */
  public String activeKey() { return activeKey; }

  /** Chiave delle preferenze della lista dei charset selezionati. */
  public String listKey() { return listKey; }

  /** Default della lista quando non ce n'e' nessuno salvato (immutabile). */
  public List<String> defaultNames() { return defaults; }
}
