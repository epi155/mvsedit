package mvsedit.charset;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Il catalogo dei charset della JVM, con famiglia e descrizione breve.
 *
 * <p>Il JDK non espone una descrizione per charset ({@code displayName()}
 * restituisce il nome), quindi le descrizioni sono curate a mano per i charset
 * piu' comuni e restano vuote per gli altri: nell'albero compare il solo codice,
 * che e' comunque l'informazione che finisce nel menu e nelle preferenze.
 *
 * <p>Il catalogo si costruisce una volta sola e poi viene filtrato per contesto
 * ({@link CharsetContext}); nessuna dipendenza da Swing.
 */
public final class CharsetCatalog {
  private CharsetCatalog() {}

  /** Nome canonico -> descrizione breve (solo i charset piu' comuni). */
  private static final Map<String, String> DESCRIPTIONS = descriptions();

  /** Nomi EBCDIC che il test 0xC1->'A' non riconosce (DBCS senza lettere latine). */
  private static final List<String> EBCDIC_EXTRA = List.of("x-IBM300", "x-IBM834");

  /** Code page OEM/DOS (ASCII, non EBCDIC: IBM437 e IBM037 sono cose diverse). */
  private static final List<String> DOS = List.of(
      "IBM437", "IBM775", "IBM850", "IBM852", "IBM855", "IBM857", "IBM860", "IBM861",
      "IBM862", "IBM863", "IBM864", "IBM865", "IBM866", "IBM868", "IBM869", "IBM00858",
      "x-IBM737", "x-IBM856", "x-IBM874");

  /** Varianti legacy {@code x-IBM*} dei charset asiatici. */
  private static final List<String> ASIA_IBM = List.of(
      "x-IBM1381", "x-IBM1383", "x-IBM29626C", "x-IBM33722", "x-IBM942", "x-IBM942C",
      "x-IBM943", "x-IBM943C", "x-IBM948", "x-IBM949", "x-IBM949C", "x-IBM950",
      "x-IBM964", "x-IBM970");

  private static volatile List<CharsetEntry> all;
  private static final Map<CharsetContext, List<CharsetEntry>> BY_CONTEXT =
      new java.util.concurrent.ConcurrentHashMap<>();

  /** Tutti i charset della JVM, famiglia assegnata, ordine naturale. */
  public static List<CharsetEntry> all() {
    List<CharsetEntry> list = all;
    if (list == null) {
      synchronized (CharsetCatalog.class) {
        list = all;
        if (list == null) {
          List<CharsetEntry> built = new ArrayList<>();
          for (Charset cs : Charset.availableCharsets().values())
            built.add(new CharsetEntry(cs.name(), describe(cs.name()), familyOf(cs)));
          built.sort((a, b) -> compareNames(a.name(), b.name()));
          all = Collections.unmodifiableList(built);
          list = all;
        }
      }
    }
    return list;
  }

  /** I charset offribili nel contesto, gia' in ordine naturale. */
  public static List<CharsetEntry> entries(CharsetContext ctx) {
    return entries(ctx, true);
  }

  /**
   * Come {@link #entries(CharsetContext)}; con {@code showLegacy=false} toglie le
   * varianti legacy (i nomi {@code x-*} con cui il JDK espone charset che hanno
   * un nome canonico migliore o sono doppioni di altri JDK).
   *
   * <p>I charset Mac fanno eccezione: esistono <b>solo</b> con il prefisso
   * {@code x-} ({@code x-MacRoman}, ...), quindi restano sempre visibili.
   */
  public static List<CharsetEntry> entries(CharsetContext ctx, boolean showLegacy) {
    List<CharsetEntry> selectable = BY_CONTEXT.get(ctx);
    if (selectable == null) {
      List<CharsetEntry> out = new ArrayList<>();
      for (CharsetEntry e : all())
        if (CharsetRules.selectable(ctx, Charset.forName(e.name()))) out.add(e);
      selectable = Collections.unmodifiableList(out);
      BY_CONTEXT.put(ctx, selectable);
    }
    if (showLegacy) return selectable;
    List<CharsetEntry> out = new ArrayList<>();
    for (CharsetEntry e : selectable) if (!isLegacyVariant(e)) out.add(e);
    return Collections.unmodifiableList(out);
  }

  /** True per le varianti legacy {@code x-*} (tranne i charset Mac). */
  public static boolean isLegacyVariant(CharsetEntry e) {
    if (e == null) return false;
    if (e.family() == CharsetFamily.MAC) return false;
    String n = e.name().toLowerCase(Locale.ROOT);
    return n.startsWith("x-");
  }

  /**
   * Le famiglie del contesto, nell'ordine di {@link CharsetFamily}, con dentro i
   * charset selezionabili. Le famiglie vuote non compaiono (nell'albero di
   * {@code Charset Hex} non c'e' il nodo UNICODE, in quello di {@code Charset
   * File} non c'e' il nodo EBCDIC).
   */
  public static List<Family> families(CharsetContext ctx) {
    return families(ctx, true);
  }

  /** Come {@link #families(CharsetContext)}, filtrando le varianti legacy. */
  public static List<Family> families(CharsetContext ctx, boolean showLegacy) {
    return familiesOf(entries(ctx, showLegacy));
  }

  /**
   * Le voci dell'albero del popup, con i due filtri di sola visualizzazione:
   *
   * <ul>
   *   <li>{@code showLegacy=false} toglie le varianti {@code x-*} (come
   *       {@link #entries(CharsetContext, boolean)});</li>
   *   <li>{@code showOneToOne=false} toglie tutte le varianti {@code -B};
   *       {@code true} mostra solo gli EBCDIC biunivoci del gruppo A
   *       ({@code -B}) e del gruppo D, e omette A base, B, C ed E.</li>
   * </ul>
   *
   * <p>Non e' il catalogo generale: {@link #entries(CharsetContext)} continua a
   * offrire tutto, perche' il menu puo' contenere sia un base sia la sua
   * variante. Questo metodo serve solo all'albero.
   */
  public static List<CharsetEntry> treeEntries(CharsetContext ctx, boolean showLegacy,
                                               boolean showOneToOne) {
    List<CharsetEntry> out = new ArrayList<>();
    for (CharsetEntry e : entries(ctx, true)) {
      if (e.family() == CharsetFamily.EBCDIC) {
        if (!showOneToOne) {
          if (EbcdicVariants.isVariant(e.name())) continue;
        } else if (!EbcdicVariants.isOneToOne(e.name())) {
          continue;
        }
      }
      if (!showLegacy && isLegacyVariant(e)) continue;
      out.add(e);
    }
    return Collections.unmodifiableList(out);
  }

  /** Come {@link #families(CharsetContext, boolean)}, con il filtro one-to-one. */
  public static List<Family> treeFamilies(CharsetContext ctx, boolean showLegacy,
                                          boolean showOneToOne) {
    return familiesOf(treeEntries(ctx, showLegacy, showOneToOne));
  }

  private static List<Family> familiesOf(List<CharsetEntry> entries) {
    Map<CharsetFamily, List<CharsetEntry>> groups = new LinkedHashMap<>();
    for (CharsetFamily f : CharsetFamily.values()) groups.put(f, new ArrayList<>());
    for (CharsetEntry e : entries) groups.get(e.family()).add(e);
    List<Family> out = new ArrayList<>();
    for (Map.Entry<CharsetFamily, List<CharsetEntry>> g : groups.entrySet())
      if (!g.getValue().isEmpty()) out.add(new Family(g.getKey(), g.getValue()));
    return out;
  }

  /** Descrizione breve del charset (vuota quando non ne abbiamo una). */
  public static String describe(String name) {
    if (name == null) return "";
    String d = DESCRIPTIONS.get(name);
    if (d != null) return d;
    // un alias ("latin1", "cp1252") vale come il nome canonico
    try {
      d = DESCRIPTIONS.get(Charset.forName(name).name());
    } catch (Exception e) {
      d = null;
    }
    if (d != null) return d;
    // Le varianti -B ereditano la descrizione del base: il suffisso non ne ha
    // una propria, e non aggiunge "(glibc)" o simili.
    String base = EbcdicVariants.baseOfVariant(name);
    if (base == null) return "";
    d = DESCRIPTIONS.get(base);
    if (d != null) return d;
    try {
      d = DESCRIPTIONS.get(Charset.forName(base).name());
    } catch (Exception e) {
      d = null;
    }
    return d == null ? "" : d;
  }

  /** Nome canonico del charset ({@code Charset.forName}), o null se sconosciuto. */
  public static String canonical(String name) {
    if (name == null) return null;
    try {
      return Charset.forName(name.trim()).name();
    } catch (Exception e) {
      return null;
    }
  }

  /** Una famiglia con i suoi charset (sola lettura per il chiamante). */
  public static final class Family {
    private final CharsetFamily family;
    private final List<CharsetEntry> entries;

    Family(CharsetFamily family, List<CharsetEntry> entries) {
      this.family = family;
      this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
    }

    public CharsetFamily family() { return family; }
    public String label() { return family.label(); }
    public List<CharsetEntry> entries() { return entries; }
    @Override public String toString() { return label(); }
  }

  private static CharsetFamily familyOf(Charset cs) {
    String n = cs.name();
    String l = n.toLowerCase(Locale.ROOT);
    if (n.startsWith("UTF-") || n.startsWith("CESU-8") || l.startsWith("x-utf")
        || l.startsWith("utf")) return CharsetFamily.UNICODE;
    if (CharsetRules.isEbcdic(cs) || EBCDIC_EXTRA.contains(n)) return CharsetFamily.EBCDIC;
    if (n.startsWith("ISO-8859") || l.startsWith("x-iso-8859") || n.equals("TIS-620"))
      return CharsetFamily.ISO;
    if (DOS.contains(n)) return CharsetFamily.DOS;
    if (n.startsWith("windows-")) return CharsetFamily.WINDOWS;
    if (n.startsWith("x-Mac")) return CharsetFamily.MAC;
    if (n.startsWith("Big5") || n.startsWith("EUC-") || n.startsWith("GB")
        || n.equals("Shift_JIS") || n.equals("windows-31j") || n.equals("JIS_X0201")
        || l.startsWith("x-big5") || l.startsWith("x-euc") || n.startsWith("x-MS")
        || n.equals("x-mswin-936") || n.startsWith("x-SJIS") || n.equals("x-Johab")
        || n.equals("x-ISCII91") || n.equals("x-PCK") || l.startsWith("x-windows-")
        || ASIA_IBM.contains(n)) return CharsetFamily.ASIA;
    return CharsetFamily.OTHER;
  }

  /**
   * Ordine "umano": i numeri si confrontano come numeri, cosi' ISO-8859-2 viene
   * prima di ISO-8859-13 (con l'ordine alfabetico sarebbe il contrario).
   */
  static int compareNames(String a, String b) {
    int i = 0, j = 0;
    while (i < a.length() && j < b.length()) {
      char ca = a.charAt(i), cb = b.charAt(j);
      if (Character.isDigit(ca) && Character.isDigit(cb)) {
        int si = i, sj = j;
        while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
        while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
        long na = Long.parseLong(a.substring(si, i));
        long nb = Long.parseLong(b.substring(sj, j));
        if (na != nb) return Long.compare(na, nb);
        continue; // stesso numero: prosegue il confronto carattere per carattere
      }
      int c = Character.toLowerCase(ca) - Character.toLowerCase(cb);
      if (c != 0) return c;
      i++;
      j++;
    }
    return Integer.compare(a.length() - i, b.length() - j);
  }

  private static Map<String, String> descriptions() {
    Map<String, String> m = new HashMap<>();
    m.put("UTF-8", "Unicode");
    m.put("CESU-8", "Unicode (CESU-8)");
    // ISO
    m.put("ISO-8859-1", "Western European");
    m.put("ISO-8859-2", "Central European");
    m.put("ISO-8859-3", "South European");
    m.put("ISO-8859-4", "North European");
    m.put("ISO-8859-5", "Cyrillic");
    m.put("ISO-8859-6", "Arabic");
    m.put("ISO-8859-7", "Greek");
    m.put("ISO-8859-8", "Hebrew");
    m.put("ISO-8859-9", "Turkish");
    m.put("ISO-8859-13", "Baltic");
    m.put("ISO-8859-15", "Western European (Euro)");
    m.put("ISO-8859-16", "Romanian");
    m.put("TIS-620", "Thai");
    m.put("x-iso-8859-11", "Thai");
    // DOS / OEM
    m.put("IBM437", "OEM United States");
    m.put("IBM775", "OEM Baltic");
    m.put("IBM850", "OEM Western European");
    m.put("IBM852", "OEM Central European");
    m.put("IBM855", "OEM Cyrillic");
    m.put("IBM857", "OEM Turkish");
    m.put("IBM860", "OEM Portuguese");
    m.put("IBM861", "OEM Icelandic");
    m.put("IBM862", "OEM Hebrew");
    m.put("IBM863", "OEM French Canadian");
    m.put("IBM864", "OEM Arabic");
    m.put("IBM865", "OEM Nordic");
    m.put("IBM866", "OEM Cyrillic (Russian)");
    m.put("IBM868", "OEM Urdu");
    m.put("IBM869", "OEM Greek");
    m.put("IBM00858", "OEM W. European (Euro)");
    m.put("x-IBM737", "OEM Greek");
    m.put("x-IBM856", "OEM Hebrew");
    m.put("x-IBM874", "OEM Thai");
    // EBCDIC
    m.put("IBM037", "EBCDIC US-Canada");
    m.put("IBM273", "EBCDIC Germany");
    m.put("IBM277", "EBCDIC Denmark-Norway");
    m.put("IBM278", "EBCDIC Finland-Sweden");
    m.put("IBM280", "EBCDIC Italy");
    m.put("IBM284", "EBCDIC Spain");
    m.put("IBM285", "EBCDIC United Kingdom");
    m.put("IBM290", "EBCDIC Japanese Katakana");
    m.put("IBM297", "EBCDIC France");
    m.put("IBM420", "EBCDIC Arabic");
    m.put("IBM424", "EBCDIC Hebrew");
    m.put("IBM500", "EBCDIC International");
    m.put("IBM870", "EBCDIC Central European");
    m.put("IBM871", "EBCDIC Iceland");
    m.put("IBM918", "EBCDIC Arabic (Urdu)");
    m.put("IBM1026", "EBCDIC Turkish");
    m.put("IBM1047", "EBCDIC US (AIX)");
    m.put("IBM-Thai", "EBCDIC Thai");
    m.put("IBM01140", "EBCDIC US-Canada (Euro)");
    m.put("IBM01141", "EBCDIC Germany (Euro)");
    m.put("IBM01142", "EBCDIC Denmark (Euro)");
    m.put("IBM01143", "EBCDIC Nordic (Euro)");
    m.put("IBM01144", "EBCDIC Italy (Euro)");
    m.put("IBM01145", "EBCDIC Spain (Euro)");
    m.put("IBM01146", "EBCDIC UK (Euro)");
    m.put("IBM01147", "EBCDIC France (Euro)");
    m.put("IBM01148", "EBCDIC Intl. (Euro)");
    m.put("IBM01149", "EBCDIC Iceland (Euro)");
    // WINDOWS
    m.put("windows-1250", "Central European");
    m.put("windows-1251", "Cyrillic");
    m.put("windows-1252", "Western European");
    m.put("windows-1253", "Greek");
    m.put("windows-1254", "Turkish");
    m.put("windows-1255", "Hebrew");
    m.put("windows-1256", "Arabic");
    m.put("windows-1257", "Baltic");
    m.put("windows-1258", "Vietnamese");
    // MAC
    m.put("x-MacRoman", "Western European");
    m.put("x-MacCentralEurope", "Central European");
    m.put("x-MacCroatian", "Croatian");
    m.put("x-MacCyrillic", "Cyrillic");
    m.put("x-MacGreek", "Greek");
    m.put("x-MacHebrew", "Hebrew");
    m.put("x-MacIceland", "Icelandic");
    m.put("x-MacRomania", "Romanian");
    m.put("x-MacThai", "Thai");
    m.put("x-MacTurkish", "Turkish");
    m.put("x-MacUkraine", "Ukrainian");
    m.put("x-MacArabic", "Arabic");
    // ASIA
    m.put("Big5", "Traditional Chinese");
    m.put("Big5-HKSCS", "Hong Kong Chinese");
    m.put("x-Big5-HKSCS-2001", "Hong Kong Chinese");
    m.put("x-Big5-Solaris", "Traditional Chinese");
    m.put("EUC-JP", "Japanese");
    m.put("EUC-KR", "Korean");
    m.put("x-EUC-TW", "Taiwanese");
    m.put("GB18030", "Chinese (GB18030)");
    m.put("GB2312", "Simplified Chinese");
    m.put("GBK", "Chinese (GBK)");
    m.put("Shift_JIS", "Japanese");
    m.put("windows-31j", "Japanese (Windows)");
    m.put("JIS_X0201", "Japanese half-width");
    m.put("x-Johab", "Korean (Johab)");
    m.put("x-ISCII91", "Indian (Devanagari)");
    m.put("x-PCK", "Japanese (Windows)");
    m.put("x-windows-949", "Korean (Windows)");
    m.put("x-windows-950", "Traditional Chinese");
    m.put("x-mswin-936", "Simplified Chinese");
    m.put("x-MS932_0213", "Japanese (Windows)");
    m.put("x-SJIS_0213", "Japanese");
    m.put("x-MS950-HKSCS", "Hong Kong Chinese");
    m.put("x-MS950-HKSCS-XP", "Hong Kong Chinese (XP)");
    m.put("x-euc-jp-linux", "Japanese (Linux)");
    m.put("x-eucJP-Open", "Japanese (Solaris)");
    // ALTRO
    m.put("US-ASCII", "ASCII");
    m.put("KOI8-R", "Russian");
    m.put("KOI8-U", "Ukrainian");
    m.put("x-IBM921", "Baltic");
    m.put("x-IBM922", "Estonian");
    m.put("x-IBM1006", "Ukrainian");
    m.put("x-IBM1046", "Arabic");
    m.put("x-IBM1098", "Farsi");
    m.put("x-IBM1124", "Ukrainian");
    m.put("x-IBM1129", "Vietnamese");
    return Collections.unmodifiableMap(m);
  }
}
