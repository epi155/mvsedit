package mvsedit.charset;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * La lista in modifica del popup <i>Select...</i>: aggiunge e toglie charset con
 * le regole del contesto.
 *
 * <p>Regole: si aggiungono solo charset offribili nel contesto e mai due volte;
 * il charset attivo non si toglie (il menu resterebbe senza pallino). Nessuna
 * dipendenza da Swing: il popup chiama questi metodi e ridisegna.
 */
public final class CharsetPicker {
  private final CharsetContext ctx;
  private final String active;
  private final List<String> names = new ArrayList<>();

  public CharsetPicker(CharsetSelection initial) {
    this.ctx = initial.context();
    this.active = initial.active();
    names.addAll(initial.names());
  }

  public CharsetContext context() { return ctx; }

  /** Il charset attivo (quello col pallino nel menu): non e' removibile. */
  public String active() { return active; }

  public List<String> names() { return Collections.unmodifiableList(names); }

  public boolean contains(String name) { return name != null && names.contains(name); }

  public boolean isActive(String name) { return active != null && active.equals(name); }

  /**
   * Aggiunge un charset in fondo alla lista.
   *
   * @return false quando il nome non e' offribile nel contesto o c'e' gia'
   */
  public boolean add(String name) {
    String n = CharsetSelection.canonical(ctx, name);
    if (n == null || names.contains(n)) return false;
    names.add(n);
    return true;
  }

  /**
   * Toglie un charset dalla lista.
   *
   * @return false quando non c'e' o quando e' il charset attivo
   */
  public boolean remove(String name) {
    String n = CharsetSelection.canonical(ctx, name);
    if (n == null || isActive(n)) return false;
    return names.remove(n);
  }
}
