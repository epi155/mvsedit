package mvsedit.charset;

/**
 * Le famiglie del catalogo charset, nell'ordine in cui compaiono come nodi
 * dell'albero del popup di selezione.
 *
 * <p>{@code ALTRO} raccoglie tutto quello che non rientra nelle altre (KOI8,
 * US-ASCII, i charset Thai, le varianti legacy {@code x-IBM*} non DOS/EBCDIC).
 */
public enum CharsetFamily {
  UNICODE("UNICODE"),
  ISO("ISO"),
  DOS("DOS"),
  EBCDIC("EBCDIC"),
  WINDOWS("WINDOWS"),
  MAC("MAC"),
  ASIA("ASIA"),
  OTHER("ALTRO");

  private final String label;

  CharsetFamily(String label) { this.label = label; }

  /** Testo del nodo dell'albero. */
  public String label() { return label; }
}
