package mvsedit.view;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Modello puro della barra tab: l'ordine dei tab reali e quello attivo.
 * Headless-testabile, nessun componente Swing.
 *
 * <p>La cella virtuale {@code +} <b>non</b> e' un tab di questo modello: e'
 * disegnata dalla barra in coda ai tab, quindi {@link #next()}/{@link #prev()}
 * e la regola dell'ultimo tab non la vedono mai e non ci si possono fermare.
 *
 * <p>{@link TabItem} e' immutabile: nome visibile gia' pronto per il disegno
 * (vedi {@link TabLabel}), path completo per il tooltip e stato "modificato".
 * La chiudibilita' e' derivata ({@link #canClose(int)}: serve piu' di un tab),
 * non memorizzata: l'ultimo tab non ha la {@code x} e chiuderlo chiude l'app.
 */
public final class TabModel {
  /** Un tab: etichetta visibile, path del tooltip (puo' essere null) e dirty. */
  public static final class TabItem {
    public final String name;
    public final String path;
    public final boolean dirty;

    public TabItem(String name, String path, boolean dirty) {
      this.name = name == null ? TabLabel.NONAME : name;
      this.path = path;
      this.dirty = dirty;
    }

    public TabItem withName(String newName) {
      return new TabItem(newName, path, dirty);
    }

    public TabItem withDirty(boolean newDirty) {
      return newDirty == dirty ? this : new TabItem(name, path, newDirty);
    }

    public TabItem withPath(String newPath) {
      return new TabItem(name, newPath, dirty);
    }

    @Override public String toString() {
      return name + (dirty ? "*" : "") + (path == null ? "" : " [" + path + "]");
    }
  }

  private final List<TabItem> items = new ArrayList<>();
  private int active;

  /** Numero di tab reali. */
  public int size() { return items.size(); }

  public boolean isEmpty() { return items.isEmpty(); }

  /** Indice del tab attivo, -1 quando non ci sono tab. */
  public int active() { return items.isEmpty() ? -1 : active; }

  public TabItem get(int index) { return items.get(index); }

  /** Vista non modificabile dei tab, in ordine. */
  public List<TabItem> items() { return Collections.unmodifiableList(items); }

  /**
   * Sostituisce l'intero contenuto (usato dal controller, che e' l'autorita'
   * sui tab) e ri-ancora l'attivo nell'intervallo valido.
   */
  public void setAll(List<TabItem> newItems, int activeIndex) {
    items.clear();
    if (newItems != null) items.addAll(newItems);
    if (items.isEmpty()) { active = 0; return; }
    active = Math.max(0, Math.min(activeIndex, items.size() - 1));
  }

  /** Aggiunge in coda senza attivare; ritorna l'indice del nuovo tab. */
  public int add(TabItem item) {
    items.add(item);
    return items.size() - 1;
  }

  /** Aggiunge in coda e attiva (il comportamento di Open/DnD/{@code +}). */
  public int addAndSelect(TabItem item) {
    int i = add(item);
    active = i;
    return i;
  }

  /** Un tab si chiude solo se ce n'e' piu' di uno e l'indice esiste. */
  public boolean canClose(int index) {
    return items.size() > 1 && index >= 0 && index < items.size();
  }

  /**
   * Rimuove un tab chiudibile e ri-ancora l'attivo: se si chiude quello
   * attivo si passa al precedente, o al primo quando era il primo. Ritorna
   * l'elemento rimosso, oppure {@code null} quando {@link #canClose(int)} e'
   * falso (non si rimuove niente).
   */
  public TabItem remove(int index) {
    if (!canClose(index)) return null;
    TabItem removed = items.remove(index);
    if (index < active) active--;
    else if (index == active) active = index > 0 ? index - 1 : 0;
    if (active >= items.size()) active = items.size() - 1;
    return removed;
  }

  /** Attiva un tab; ignora un indice inesistente e ritorna false. */
  public boolean select(int index) {
    if (index < 0 || index >= items.size()) return false;
    active = index;
    return true;
  }

  /** Tab successivo, ciclico. Ritorna l'indice attivo, -1 senza tab. */
  public int next() {
    if (items.isEmpty()) return -1;
    active = (active + 1) % items.size();
    return active;
  }

  /** Tab precedente, ciclico. Ritorna l'indice attivo, -1 senza tab. */
  public int prev() {
    if (items.isEmpty()) return -1;
    active = (active - 1 + items.size()) % items.size();
    return active;
  }

  /** Aggiorna lo stato "modificato" di un tab (nome nero/rosso). */
  public void setDirty(int index, boolean dirty) {
    if (index < 0 || index >= items.size()) return;
    items.set(index, items.get(index).withDirty(dirty));
  }

  /** Aggiorna etichetta e path (apertura, Save As, rinomina del file). */
  public void setLabel(int index, String name, String path) {
    if (index < 0 || index >= items.size()) return;
    items.set(index, new TabItem(name, path, items.get(index).dirty));
  }
}
