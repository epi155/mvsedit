package mvsedit.view;

/**
 * Sequenza monotona delle chiavi del {@link java.awt.CardLayout} usate per i
 * pannelli dei tab.
 *
 * <p>La chiave non deve mai essere riusata: con {@code "p" + panels.size()} la
 * chiusura di un tab faceva scendere la dimensione e il pannello successivo
 * riceveva la chiave di un tab ancora aperto, sovrascrivendone la card (due
 * tab mostravano lo stesso contenuto). Classe pura e headless-testabile.
 */
public final class CardKeySequence {
  private int next = 1;

  /** Una chiave nuova, diversa da tutte quelle gia' emesse. */
  public String next() { return "p" + next++; }
}
