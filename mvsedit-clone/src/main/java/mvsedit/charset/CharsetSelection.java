package mvsedit.charset;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.prefs.Preferences;

/**
 * La selezione dei charset di un contesto: la lista che compare nel menu e il
 * charset attivo (quello con il pallino).
 *
 * <p>Regole:
 * <ul>
 *   <li>la lista contiene solo charset offribili nel contesto, senza doppioni e
 *       in ordine di scelta (il primo e' anche il ripiego quando l'attivo non
 *       c'e' piu');</li>
 *   <li>lista vuota (o chiave assente) = default del contesto: Hex
 *       {@code ISO-8859-1, IBM037}, File {@code UTF-8, ISO-8859-1};</li>
 *   <li>l'attivo deve stare nella lista, altrimenti vale il primo elemento;</li>
 *   <li>un nome salvato da un'altra JVM (charset che qui non esiste) viene
 *       scartato in lettura, senza svuotare la lista e senza errori.</li>
 * </ul>
 *
 * <p>Nessuna dipendenza da Swing: il popup usa questa classe e resta sottile.
 */
public final class CharsetSelection {
  private static final String NODE = "mvsedit/clone";
  private static final String SEP = ",";

  private final CharsetContext ctx;
  private final List<String> names;
  private final String active;

  private CharsetSelection(CharsetContext ctx, List<String> names, String active) {
    this.ctx = ctx;
    List<String> copy = new ArrayList<>(names == null ? List.of() : names);
    this.names = Collections.unmodifiableList(copy);
    this.active = active != null && copy.contains(active) ? active
        : (copy.isEmpty() ? null : copy.get(0));
  }

  /** La selezione salvata nelle preferenze dell'utente (o i default). */
  public static CharsetSelection load(CharsetContext ctx) {
    return load(ctx, Preferences.userRoot().node(NODE));
  }

  /** Come {@link #load(CharsetContext)} ma su un nodo di preferenze esplicito (test). */
  public static CharsetSelection load(CharsetContext ctx, Preferences prefs) {
    List<String> saved = new ArrayList<>();
    String raw = get(prefs, ctx.listKey());
    if (raw != null) Collections.addAll(saved, raw.split(SEP));
    List<String> names = normalize(ctx, saved);
    if (names.isEmpty()) names = defaultNames(ctx);
    String act = canonical(ctx, get(prefs, ctx.activeKey()));
    return new CharsetSelection(ctx, names, act);
  }

  /** La selezione di default del contesto (list non vuota). */
  public static CharsetSelection defaults(CharsetContext ctx) {
    List<String> d = defaultNames(ctx);
    return new CharsetSelection(ctx, d, d.get(0));
  }

  /**
   * I default del contesto, filtrati su quello che questa JVM offre davvero. Se
   * il default non c'e' (JVM diversa) si ripiega sul primo charset del catalogo,
   * cosi' la lista non e' mai vuota.
   */
  public static List<String> defaultNames(CharsetContext ctx) {
    List<String> out = normalize(ctx, ctx.defaultNames());
    if (out.isEmpty()) {
      List<CharsetEntry> all = CharsetCatalog.entries(ctx);
      if (!all.isEmpty()) out.add(all.get(0).name());
    }
    if (out.isEmpty()) out.add(ctx.defaultNames().get(0)); // non dovrebbe mai servire
    return Collections.unmodifiableList(out);
  }

  /** I nomi offribili nel contesto, in ordine naturale (tutto il catalogo). */
  public static List<String> selectableNames(CharsetContext ctx) {
    List<String> out = new ArrayList<>();
    for (CharsetEntry e : CharsetCatalog.entries(ctx)) out.add(e.name());
    return Collections.unmodifiableList(out);
  }

  /** Il charset attivo di <i>Charset File</i> (lettura/scrittura su disco). */
  public static Charset fileCharset() { return load(CharsetContext.FILE).activeCharset(); }

  /** Il charset attivo di <i>Charset Hex</i> (FIND X'..', righe HX/HXX). */
  public static Charset hexCharset() { return load(CharsetContext.HEX).activeCharset(); }

  public CharsetContext context() { return ctx; }

  /** La lista del menu (mai vuota, sola lettura). */
  public List<String> names() { return names; }

  /** Il charset attivo (mai null: sta sempre nella lista). */
  public String active() { return active; }

  /** Il charset attivo come {@link Charset}. */
  public Charset activeCharset() {
    return Charset.forName(active == null ? ctx.defaultNames().get(0) : active);
  }

  public boolean contains(String name) { return name != null && names.contains(name); }

  public boolean isActive(String name) { return active != null && active.equals(name); }

  /** La stessa selezione con una lista nuova (l'attivo resta, se c'e' ancora). */
  public CharsetSelection withNames(List<String> newNames) {
    List<String> norm = normalize(ctx, newNames);
    if (norm.isEmpty()) norm = defaultNames(ctx); // "nessuna selezione" = default
    return new CharsetSelection(ctx, norm, active);
  }

  /** La stessa lista con un altro charset attivo (deve essere nella lista). */
  public CharsetSelection withActive(String name) {
    String n = canonical(ctx, name);
    return n == null ? this : new CharsetSelection(ctx, names, n);
  }

  /** Scrive lista e attivo, subito (come le altre preferenze dei charset). */
  public void save() { save(Preferences.userRoot().node(NODE)); }

  /** Come {@link #save()} su un nodo esplicito (test). */
  public void save(Preferences prefs) {
    try {
      prefs.put(ctx.listKey(), String.join(SEP, names));
      if (active != null) prefs.put(ctx.activeKey(), active);
      prefs.flush();
    } catch (Exception ignored) {
      // preferenze best-effort
    }
  }

  /** Salva solo il charset attivo (scelta dal menu). */
  public static void saveActive(CharsetContext ctx, String name) {
    saveActive(ctx, name, Preferences.userRoot().node(NODE));
  }

  static void saveActive(CharsetContext ctx, String name, Preferences prefs) {
    String n = canonical(ctx, name);
    if (n == null) return;
    try {
      prefs.put(ctx.activeKey(), n);
      prefs.flush();
    } catch (Exception ignored) {
      // preferenze best-effort
    }
  }

  /** Nome canonico se il charset e' offribile nel contesto, altrimenti null. */
  static String canonical(CharsetContext ctx, String name) {
    String n = CharsetCatalog.canonical(name);
    if (n == null) return null;
    try {
      return CharsetRules.selectable(ctx, Charset.forName(n)) ? n : null;
    } catch (Exception e) {
      return null;
    }
  }

  /** Nomi validi, canonici, senza doppioni, nell'ordine dato. */
  static List<String> normalize(CharsetContext ctx, List<String> raw) {
    List<String> out = new ArrayList<>();
    if (raw == null) return out;
    for (String s : raw) {
      String n = canonical(ctx, s);
      if (n != null && !out.contains(n)) out.add(n);
    }
    return out;
  }

  private static String get(Preferences prefs, String key) {
    try {
      return prefs.get(key, null);
    } catch (Exception e) {
      return null;
    }
  }
}
