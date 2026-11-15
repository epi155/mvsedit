package mvsedit.charset;

/**
 * Una voce del catalogo charset: nome canonico (quello che finisce nel menu e
 * nelle preferenze), descrizione breve (vuota quando non ne abbiamo una) e
 * famiglia.
 *
 * <p>Solo dati: nessuna dipendenza da Swing, cosi' il popup resta sottile e
 * l'albero e' testabile senza aprire finestre.
 */
public final class CharsetEntry {
  private final String name;
  private final String description;
  private final CharsetFamily family;

  public CharsetEntry(String name, String description, CharsetFamily family) {
    this.name = name;
    this.description = description == null ? "" : description;
    this.family = family == null ? CharsetFamily.OTHER : family;
  }

  /** Nome canonico del charset (unico, usato come testo del menu e nelle prefs). */
  public String name() { return name; }

  /** Descrizione breve ("Western European"), vuota quando non disponibile. */
  public String description() { return description; }

  public CharsetFamily family() { return family; }

  /**
   * Testo del nodo dell'albero: codice del charset e, quando c'e', la
   * descrizione allineata nella colonna di destra (il font e' monospazio, quindi
   * il padding basta e non serve un renderer a due colonne).
   */
  public String label() {
    return description.isEmpty() ? name : String.format("%-18s %s", name, description);
  }

  @Override public String toString() { return label(); }

  @Override public boolean equals(Object o) {
    return o instanceof CharsetEntry && name.equals(((CharsetEntry) o).name);
  }

  @Override public int hashCode() { return name.hashCode(); }
}
