package mvsedit.control;

import mvsedit.io.FileStamp;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.prefs.Preferences;

/**
 * Elenco dei file aperti di recente ({@code File > Open Recent}), salvato nelle
 * preferenze dell'utente ({@code mvsedit/clone}).
 *
 * <p>Ogni voce ricorda il path assoluto, il charset usato per leggerlo e
 * scriverlo e, per i record fissi, l'LRECL, così il click la riapre con lo
 * stesso formato. La lista è per utente (non per finestra): tutte le finestre
 * la condividono e la rileggono quando aprono il menu File.</p>
 *
 * <p>Regole: al massimo {@link #MAX} voci, la più recente per prima, nessun
 * duplicato (identità canonica del path); una voce più vecchia di
 * {@link #MAX_AGE_DAYS} giorni viene scartata; i file non più esistenti li
 * toglie il chiamante con {@link #removeMissing}. Persistenza: una chiave
 * {@code recent.0}..{@code recent.9} per voce (un path lungo non supera il
 * limite di 8 KB per valore di {@link Preferences}), campi separati da tab e
 * con {@code \}, tab, LF e CR protetti.</p>
 *
 * <p>Classe pura e testabile headless: orologio e nodo delle preferenze sono
 * iniettabili.</p>
 */
public final class RecentFiles {
  /** Numero massimo di voci mostrate nel sottomenu. */
  public static final int MAX = 10;
  /** Età oltre la quale una voce viene scartata, in giorni. */
  public static final int MAX_AGE_DAYS = 90;

  /** Nodo delle preferenze condiviso con le altre impostazioni dell'editor. */
  public static final String NODE = "mvsedit/clone";
  /** Prefisso delle chiavi, seguite dall'indice della voce (0 = più recente). */
  public static final String KEY_PREFIX = "recent.";

  private static final long DAY_MS = 24L * 60L * 60L * 1000L;
  private static final long MAX_AGE_MS = MAX_AGE_DAYS * DAY_MS;

  /** Una voce: file, charset, LRECL (0 = testo) e istante dell'ultima apertura. */
  public static final class Entry {
    public final Path path;
    public final String charset;
    public final int lrecl;
    public final long openedAt;

    public Entry(Path path, String charset, int lrecl, long openedAt) {
      this.path = path;
      this.charset = charset == null ? "" : charset;
      this.lrecl = Math.max(0, lrecl);
      this.openedAt = openedAt;
    }

    /** True quando la voce è un file a record fissi. */
    public boolean fixed() { return lrecl > 0; }

    /**
     * Testo della voce nel menu: {@code name [directory] charset} (la
     * directory, non il path completo, così il nome non si ripete), con
     * l'LRECL appeso alla directory per i record fissi
     * ({@code data.bin [/tmp:250] IBM1047}).
     */
    public String label() {
      Path p = path == null ? Path.of("") : path;
      Path name = p.getFileName();
      String shown = name == null ? p.toString() : name.toString();
      Path dir = p.getParent();
      String where;
      if (dir != null) where = dir.toString();
      else where = p.getRoot() != null ? p.getRoot().toString() : "";
      if (lrecl > 0) where = where + ":" + lrecl;
      return shown + " [" + where + "] " + charset;
    }
  }

  private final Preferences prefs;
  private final LongSupplier now;
  private final List<Entry> entries = new ArrayList<>();

  /** Voci dell'utente reale, lette subito dal nodo {@code mvsedit/clone}. */
  public RecentFiles() {
    this(Preferences.userRoot().node(NODE), System::currentTimeMillis);
  }

  /** Nodo e orologio iniettati (test). La lista viene caricata subito. */
  public RecentFiles(Preferences prefs, LongSupplier now) {
    this.prefs = prefs;
    this.now = now == null ? System::currentTimeMillis : now;
    reload();
  }

  /** Le voci attuali, dalla più recente alla più vecchia. */
  public List<Entry> entries() { return List.copyOf(entries); }

  public boolean isEmpty() { return entries.isEmpty(); }

  /**
   * Rilegge la lista dalle preferenze (le altre finestre scrivono lo stesso
   * nodo) e la compatta: niente duplicati, niente voci scadute, al massimo
   * {@link #MAX}. Se la compattazione ha tolto qualcosa riscrive il nodo.
   */
  public void reload() {
    try { prefs.sync(); } catch (Exception ignored) { /* piattaforma senza sync */ }
    List<Entry> read = new ArrayList<>();
    for (int i = 0; i < MAX; i++) {
      String raw;
      try { raw = prefs.get(KEY_PREFIX + i, ""); } catch (Exception e) { raw = ""; }
      Entry e = decode(raw);
      if (e != null) read.add(e);
    }
    List<Entry> kept = trim(read, now.getAsLong());
    entries.clear();
    entries.addAll(kept);
    if (kept.size() != read.size()) save(); // store compatto: via le voci scadute/doppie
  }

  /**
   * Riporta in cima il file appena aperto, con il formato e il charset con cui
   * è stato letto; un file già presente non viene duplicato.
   */
  public void add(Path p, String charset, int lrecl) {
    if (p == null) return;
    Path key = FileStamp.identity(p);
    entries.removeIf(e -> e.path != null && FileStamp.identity(e.path).equals(key));
    entries.add(0, new Entry(p.toAbsolutePath().normalize(), charset, lrecl, now.getAsLong()));
    while (entries.size() > MAX) entries.remove(entries.size() - 1);
    save();
  }

  /**
   * Toglie le voci per cui {@code missing} è vero (file cancellato). Salva se
   * qualcosa è cambiato e restituisce il numero di voci rimosse.
   */
  public int removeMissing(Predicate<Path> missing) {
    if (missing == null) return 0;
    int before = entries.size();
    entries.removeIf(e -> e.path == null || missing.test(e.path));
    int removed = before - entries.size();
    if (removed > 0) save();
    return removed;
  }

  /** Svuota la lista (voce {@code Clear List}). */
  public void clear() {
    entries.clear();
    save();
  }

  /** Scrittura best effort: un errore delle preferenze non deve fermare l'editor. */
  void save() {
    try {
      for (int i = 0; i < MAX; i++) {
        if (i < entries.size()) prefs.put(KEY_PREFIX + i, encode(entries.get(i)));
        else prefs.remove(KEY_PREFIX + i);
      }
    } catch (Exception ignored) { /* sandbox: la lista resta in memoria */ }
  }

  /**
   * Scarta le voci malformate, doppie o scadute e taglia a {@link #MAX}.
   * La deduplica usa il path assoluto normalizzato (nessun accesso al disco).
   */
  static List<Entry> trim(List<Entry> read, long now) {
    List<Entry> out = new ArrayList<>();
    for (Entry e : read) {
      if (e == null || e.path == null || e.openedAt <= 0) continue;
      if (e.openedAt <= now && now - e.openedAt > MAX_AGE_MS) continue;
      Path key = e.path.toAbsolutePath().normalize();
      boolean dup = false;
      for (Entry kept : out) {
        if (kept.path.toAbsolutePath().normalize().equals(key)) { dup = true; break; }
      }
      if (dup) continue;
      out.add(e);
      if (out.size() == MAX) break;
    }
    return out;
  }

  /** Serializza una voce: quattro campi separati da tab, con escaping. */
  static String encode(Entry e) {
    return e.openedAt + "\t" + e.lrecl + "\t" + escape(e.charset) + "\t"
        + escape(e.path == null ? "" : e.path.toString());
  }

  /** Legge una voce; null quando la riga è vuota o malformata. */
  static Entry decode(String raw) {
    if (raw == null || raw.isEmpty()) return null;
    String[] f = raw.split("\t", -1);
    if (f.length != 4) return null;
    long at;
    int lrecl;
    try {
      at = Long.parseLong(f[0].trim());
      lrecl = Integer.parseInt(f[1].trim());
    } catch (NumberFormatException e) {
      return null;
    }
    if (lrecl < 0) return null;
    String charset = unescape(f[2]);
    String path = unescape(f[3]);
    if (path.isEmpty()) return null;
    try {
      return new Entry(Path.of(path), charset, lrecl, at);
    } catch (RuntimeException e) {
      return null; // path non valido per questa piattaforma
    }
  }

  /** Protegge {@code \}, tab, LF e CR, così i campi restano separabili. */
  static String escape(String s) {
    if (s == null) return "";
    StringBuilder out = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '\\': out.append("\\\\"); break;
        case '\t': out.append("\\t"); break;
        case '\n': out.append("\\n"); break;
        case '\r': out.append("\\r"); break;
        default: out.append(c);
      }
    }
    return out.toString();
  }

  /** Inversa di {@link #escape}. Una sequenza sconosciuta resta com'è. */
  static String unescape(String s) {
    if (s == null || s.isEmpty()) return "";
    StringBuilder out = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c != '\\' || i + 1 >= s.length()) { out.append(c); continue; }
      char n = s.charAt(++i);
      switch (n) {
        case '\\': out.append('\\'); break;
        case 't': out.append('\t'); break;
        case 'n': out.append('\n'); break;
        case 'r': out.append('\r'); break;
        default: out.append('\\').append(n);
      }
    }
    return out.toString();
  }
}
