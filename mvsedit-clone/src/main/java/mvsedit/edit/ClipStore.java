package mvsedit.edit;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.util.*;

/**
 * Clipboard interne con nome: un piccolo file per clipboard, condiviso da tutte
 * le finestre dell'applicazione (JVM separate). Directory di default:
 * {@code ~/.mvsedit/clip}.
 *
 * <p>Formato v4: la prima riga porta i metadati di sessione
 * ({@code ISRCLIP 4 <righe> <creatore> <host> <destinatari>}), poi una riga
 * {@code R} per destinatario con la chiave pubblica effimera e la chiave di
 * contenuto avvolta (ECDH-ES), poi {@code IV} e il corpo cifrato
 * (AES-128-GCM) in righe {@code D} Base64. L'AAD del corpo e' l'header: se i
 * metadati vengono alterati la decifratura fallisce. Nessun testo in chiaro
 * finisce su disco.
 *
 * <p>Nel corpo ogni riga logica sta su una sola riga fisica: {@code \\},
 * {@code \n} e {@code \r} sono scritti come due caratteri. Serve per i record
 * fissi (file di byte): un byte 0x0A/0x0D diventa U+000A/U+000D nel testo
 * logico e deve tornare identico, non uno spazio.
 *
 * <p>Il contesto (chiavi dell'istanza e chiavi pubbliche dei destinatari) e'
 * iniettabile, quindi la classe e' headless-testabile. Con contesto {@code
 * null} resta un formato v4 in chiaro: e' il modo usato dai test, mai il
 * percorso dell'applicazione (che usa sempre {@link #defaultStore()} con una
 * sessione o un contesto di ripiego). I nomi sono {@code [A-Z0-9_]{1,32}} e non
 * possono essere nomi riservati di Windows.
 */
public final class ClipStore {
  public static final String DEFAULT_NAME = "DEFAULT";
  /** Lunghezza massima del nome (dopo l'uppercase). */
  public static final int MAX_NAME = 32;
  /** Clipboard con nome oltre alla DEFAULT. */
  public static final int MAX_CUSTOM = 50;
  /** Dimensione massima del corpo di una clipboard. */
  public static final long MAX_BYTES = 8L * 1024 * 1024;
  private static final String MAGIC = "ISRCLIP";
  private static final int VERSION = 4;
  private static final int GCM_IV_BYTES = 12;
  private static final int CHUNK_CHARS = 4096;
  /** Base64 + tag + metadati: il file cifrato e' piu' grande del corpo. */
  private static final long MAX_FILE_BYTES = MAX_BYTES + MAX_BYTES / 2 + 4L * 1024 * 1024;

  /** Nomi di device riservati di Windows: `CON.clip` e' la console, non un file. */
  private static final Set<String> WINDOWS_RESERVED = Set.of(
      "CON", "PRN", "AUX", "NUL",
      "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
      "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");

  /**
   * Contesto di sessione: chi scrive, quali istanze sono vive e le chiavi.
   * La chiave privata non viene mai scritta su disco.
   */
  public interface ClipContext {
    /** Nome dell'host (per non cancellare le clipboard di un'altra macchina). */
    String host();
    /** Id dell'istanza che scrive. */
    String instanceId();
    /** Id delle istanze vive in questo momento (questa compresa). */
    List<String> liveInstanceIds();
    /** Chiave pubblica X.509 Base64 di un'istanza viva, o null se assente. */
    String publicKeyB64(String instanceId);
    /** Chiave privata di questa istanza (per decifrare le clipboard). */
    PrivateKey privateKey();
  }

  /** Header di una clipboard: metadati di sessione, senza il corpo. */
  public static final class Header {
    public int version;
    public int lines;
    public String creator = "";
    public String host = "";
    public List<String> recipients = new ArrayList<>();
    /** Formato precedente o file estraneo. */
    public boolean legacy;
  }

  /** Clipboard piu' grande del limite. */
  public static final class TooLargeException extends IOException {
    public TooLargeException() {
      super("File too large for a clipboard (limit 8 MiB); specify a range");
    }
  }

  /** Troppe clipboard con nome in uso. */
  public static final class LimitException extends IOException {
    public LimitException() { super("Clipboard limit reached"); }
  }

  /** La clipboard non e' leggibile da questa sessione (o e' corrotta). */
  public static final class UnreadableException extends IOException {
    public UnreadableException() {
      super("Clipboard is not readable by this session or is corrupt");
    }
  }

  private static volatile ClipContext fallback;

  private final Path dir;
  private final ClipContext ctx;

  public ClipStore(Path dir) { this(dir, null); }

  public ClipStore(Path dir, ClipContext ctx) {
    this.dir = dir;
    this.ctx = ctx;
  }

  /** Store condiviso sotto la home, usato dall'applicazione in esecuzione. */
  public static ClipStore defaultStore() {
    String home = System.getProperty("user.home", ".");
    ClipSession session = ClipSession.get();
    ClipContext context = session != null ? session : fallbackContext();
    return new ClipStore(Path.of(home, ".mvsedit", "clip"), context);
  }

  /**
   * Contesto di ripiego quando il registro delle istanze non e' disponibile:
   * una coppia di chiavi per processo, cosi' l'applicazione non scrive mai in
   * chiaro. Le clipboard create cosi' non sono condivisibili con le altre
   * finestre e vengono raccolte al prossimo avvio.
   */
  private static ClipContext fallbackContext() {
    ClipContext f = fallback;
    if (f != null) return f;
    synchronized (ClipStore.class) {
      if (fallback != null) return fallback;
      try {
        KeyPair keys = ClipCrypto.generateKeyPair();
        String id = "local-" + Long.toHexString(new java.security.SecureRandom().nextLong());
        String pub = ClipCrypto.encodePublic(keys.getPublic());
        String host = InstanceRegistry.hostName();
        fallback = new ClipContext() {
          @Override public String host() { return host; }
          @Override public String instanceId() { return id; }
          @Override public List<String> liveInstanceIds() { return List.of(id); }
          @Override public String publicKeyB64(String instanceId) {
            return id.equals(instanceId) ? pub : null;
          }
          @Override public PrivateKey privateKey() { return keys.getPrivate(); }
        };
        return fallback;
      } catch (GeneralSecurityException e) {
        throw new IllegalStateException("Clipboard encryption unavailable: " + e.getMessage(), e);
      }
    }
  }

  /** Uppercase, trimmed; vuoto diventa {@link #DEFAULT_NAME}. */
  public static String normalize(String name) {
    String n = name == null ? "" : name.trim().toUpperCase(Locale.ROOT);
    return n.isEmpty() ? DEFAULT_NAME : n;
  }

  /** Nomi validi: 1..32 caratteri {@code [A-Z0-9_]}, non riservati su Windows. */
  public static boolean valid(String name) {
    String n = normalize(name);
    return n.length() <= MAX_NAME && n.matches("[A-Z0-9_]+")
        && !WINDOWS_RESERVED.contains(n);
  }

  /** Byte necessari al corpo (una riga fisica per riga, UTF-8, riga escapata). */
  public static long bodyBytes(List<String> lines) {
    if (lines == null) return 0;
    long n = 0;
    for (String s : lines) {
      n += bodyBytesOf(s);
    }
    return n;
  }

  /** Byte di una singola riga nel corpo escapato (usato per il limite early). */
  public static long bodyBytesOf(String line) {
    return encodeRow(line).getBytes(StandardCharsets.UTF_8).length + 1;
  }

  private Path fileFor(String name) { return dir.resolve(normalize(name) + ".clip"); }

  public boolean exists(String name) { return Files.isRegularFile(fileFor(name)); }

  /** Nomi delle clipboard presenti (solo nomi validi), in ordine alfabetico. */
  public List<String> names() {
    List<String> out = new ArrayList<>();
    if (!Files.isDirectory(dir)) return out;
    try (var stream = Files.list(dir)) {
      stream.forEach(p -> {
        String f = p.getFileName().toString();
        if (!f.endsWith(".clip")) return;
        String n = f.substring(0, f.length() - ".clip".length());
        if (valid(n)) out.add(n);
      });
    } catch (IOException ignored) {
      return out;
    }
    Collections.sort(out);
    return out;
  }

  /** Clipboard con nome in uso (la DEFAULT non conta). */
  public int countCustom() {
    int n = 0;
    for (String s : names()) if (!s.equals(DEFAULT_NAME)) n++;
    return n;
  }

  /** Header della clipboard, oppure null se assente/illeggibile. */
  public Header header(String name) {
    Path p = fileFor(name);
    if (!Files.isRegularFile(p)) return null;
    try {
      List<String> raw = readLines(p);
      return parseHeader(raw);
    } catch (IOException e) {
      return null;
    }
  }

  /**
   * True quando questa sessione compare fra i destinatari della clipboard.
   * Una clipboard creata prima che questa istanza nascesse non e' leggibile
   * (limite accettato: un APPEND/REPLACE da una finestra viva la riapre).
   * Senza contesto (test, sessione non disponibile) non si applica il filtro.
   */
  public boolean readableBySession(String name) {
    if (ctx == null) return true;
    Header h = header(name);
    if (h == null || h.legacy) return false;
    if (h.recipients.isEmpty()) return true;
    return h.recipients.contains(token(ctx.instanceId()));
  }

  /** Salva le righe nella clipboard indicata (sostituisce). */
  public void save(String name, List<String> lines) throws IOException {
    if (!valid(name)) throw new IllegalArgumentException("Invalid buffer name '" + name + "'");
    List<String> rows = lines == null ? new ArrayList<>() : lines;
    if (bodyBytes(rows) > MAX_BYTES) throw new TooLargeException();
    write(name, rows, ctx == null ? "" : ctx.instanceId());
  }

  /**
   * Salva nella clipboard indicata controllando il limite delle clipboard con
   * nome: se il nome e' nuovo e ce ne sono gia' {@link #MAX_CUSTOM}, solleva
   * {@link LimitException}. Controllo e scrittura avvengono sotto lock, cosi'
   * due finestre non possono superare il limite insieme.
   */
  public void saveNew(String name, List<String> lines) throws IOException {
    if (!valid(name)) throw new IllegalArgumentException("Invalid buffer name '" + name + "'");
    List<String> rows = lines == null ? new ArrayList<>() : lines;
    if (bodyBytes(rows) > MAX_BYTES) throw new TooLargeException();
    String creator = ctx == null ? "" : ctx.instanceId();
    withLock(() -> {
      if (!name.equals(DEFAULT_NAME) && !exists(name) && countCustom() >= MAX_CUSTOM)
        throw new LimitException();
      write(name, rows, creator);
    });
  }

  /**
   * Aggiunge le righe alla clipboard (la crea se assente). Il limite di 8 MiB
   * vale sul risultato finale; i destinatari vengono ri-fotografati adesso, cosi'
   * un'istanza aperta dopo il CUT puo' leggere la clipboard dopo un APPEND.
   */
  public void append(String name, List<String> lines) throws IOException {
    if (!valid(name)) throw new IllegalArgumentException("Invalid buffer name '" + name + "'");
    List<String> add = lines == null ? new ArrayList<>() : lines;
    withLock(() -> {
      List<String> base = load(name);
      List<String> all = new ArrayList<>(base);
      all.addAll(add);
      if (bodyBytes(all) > MAX_BYTES) throw new TooLargeException();
      Header old = header(name);
      String creator = old != null && !old.legacy && !old.creator.isEmpty()
          ? old.creator : (ctx == null ? "" : ctx.instanceId());
      write(name, all, creator);
    });
  }

  /** Cancella la clipboard (no-op se assente). */
  public void delete(String name) throws IOException {
    Files.deleteIfExists(fileFor(name));
  }

  /**
   * @return le righe salvate, o lista vuota se la clipboard non esiste
   * @throws TooLargeException se il file supera il limite (file estraneo enorme)
   * @throws UnreadableException se la clipboard non e' decifrabile da questa sessione
   */
  public List<String> load(String name) throws IOException {
    Path p = fileFor(name);
    if (!Files.isRegularFile(p)) return new ArrayList<>();
    List<String> raw = readLines(p);
    if (raw.isEmpty()) return new ArrayList<>();
    Header h = parseHeader(raw);
    if (h == null) return new ArrayList<>();
    if (h.version == VERSION && !h.legacy) {
      // v4 in chiaro (scritta senza contesto, solo test): nessun destinatario
      if (ctx == null && h.recipients.isEmpty()) return plainRows(raw, h);
      return decrypt(raw, h);
    }
    // v1/v2/v3 o file estraneo: nessun header riconoscibile, righe cosi' come sono
    List<String> out = new ArrayList<>(raw);
    if (!out.isEmpty() && out.get(0).startsWith(MAGIC + " ")) out.remove(0);
    return out;
  }

  /** Righe di una v4 in chiaro (scritta senza contesto, solo test). */
  private static List<String> plainRows(List<String> raw, Header h) {
    List<String> out = new ArrayList<>(Math.max(0, h.lines));
    for (int i = 1; i < raw.size() && out.size() < h.lines; i++) out.add(decodeRow(raw.get(i)));
    return out;
  }

  // ---- scrittura ----

  /** Scrive la clipboard: cifrata con un contesto, v4 in chiaro senza (test). */
  private void write(String name, List<String> rows, String creator) throws IOException {
    byte[] file = ctx == null ? plainFile(rows, creator) : encryptedFile(rows, creator);
    writeFile(name, file);
  }

  private byte[] plainFile(List<String> rows, String creator) {
    StringBuilder sb = new StringBuilder();
    sb.append(MAGIC).append(' ').append(VERSION).append(' ').append(rows.size())
        .append(' ').append(token(creator))
        .append(' ').append(token(ctx == null ? "" : ctx.host()))
        .append(" 0\n");
    for (String s : rows) sb.append(encodeRow(s)).append('\n');
    return sb.toString().getBytes(StandardCharsets.UTF_8);
  }

  private byte[] encryptedFile(List<String> rows, String creator) throws IOException {
    try {
      LinkedHashSet<String> ids = new LinkedHashSet<>(ctx.liveInstanceIds());
      if (ctx.instanceId() != null && !ctx.instanceId().isEmpty()) ids.add(ctx.instanceId());
      if (creator != null && !creator.isEmpty()) ids.add(creator);

      byte[] contentKey = ClipCrypto.newContentKey();
      List<String> recLines = new ArrayList<>();
      for (String id : ids) {
        String pub = ctx.publicKeyB64(id);
        if (pub == null) continue; // istanza senza chiave pubblica: non puo' leggere
        ClipCrypto.Wrapped w = ClipCrypto.wrap(contentKey, ClipCrypto.decodePublic(pub));
        recLines.add("R " + token(id) + " " + w.ephemeralPublicB64
            + " " + b64(w.iv) + " " + b64(w.key));
      }
      if (recLines.isEmpty())
        throw new IOException("Cannot encrypt the clipboard: no recipient key available");

      String first = MAGIC + " " + VERSION + " " + rows.size() + " " + token(creator)
          + " " + token(ctx.host()) + " " + recLines.size();
      String aadText = first + "\n" + String.join("\n", recLines);
      byte[] iv = ClipCrypto.random(GCM_IV_BYTES);
      byte[] plain = encodeRows(rows);
      byte[] cipher = ClipCrypto.body(true, contentKey, iv, aadText.getBytes(StandardCharsets.UTF_8), plain);

      StringBuilder sb = new StringBuilder();
      sb.append(first).append('\n');
      for (String r : recLines) sb.append(r).append('\n');
      sb.append("IV ").append(b64(iv)).append('\n');
      String body = b64(cipher);
      for (int i = 0; i < body.length(); i += CHUNK_CHARS)
        sb.append("D ").append(body, i, Math.min(body.length(), i + CHUNK_CHARS)).append('\n');
      return sb.toString().getBytes(StandardCharsets.US_ASCII);
    } catch (GeneralSecurityException e) {
      throw new IOException("Clipboard encryption failed: " + e.getMessage(), e);
    }
  }

  private static byte[] encodeRows(List<String> rows) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    for (String s : rows) {
      byte[] b = encodeRow(s).getBytes(StandardCharsets.UTF_8);
      out.write(b, 0, b.length);
      out.write('\n');
    }
    return out.toByteArray();
  }

  private void writeFile(String name, byte[] content) throws IOException {
    Files.createDirectories(dir);
    dirPerms(dir);
    Path tmp = Files.createTempFile(dir, ".clip", ".tmp");
    Files.write(tmp, content);
    filePerms(tmp);
    try {
      Files.move(tmp, fileFor(name), StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING);
    } catch (Exception e) {
      Files.move(tmp, fileFor(name), StandardCopyOption.REPLACE_EXISTING);
    }
    filePerms(fileFor(name));
  }

  // ---- lettura ----

  private List<String> decrypt(List<String> raw, Header h) throws IOException {
    int idx = 1;
    List<String> recLines = new ArrayList<>();
    for (int i = 0; i < h.recipients.size() && idx < raw.size(); i++) {
      String line = raw.get(idx++);
      if (!line.startsWith("R ")) break;
      recLines.add(line);
    }
    if (idx >= raw.size() || !raw.get(idx).startsWith("IV ")) throw new UnreadableException();
    String ivLine = raw.get(idx++);
    StringBuilder body = new StringBuilder();
    while (idx < raw.size()) {
      String line = raw.get(idx++);
      if (line.startsWith("D ")) body.append(line.substring(2));
    }
    if (ctx == null || ctx.privateKey() == null) throw new UnreadableException();
    String me = token(ctx.instanceId());
    String rec = null;
    for (String line : recLines) {
      String[] tok = line.split(" ", 5);
      if (tok.length == 5 && tok[1].equals(me)) { rec = line; break; }
    }
    if (rec == null) throw new UnreadableException();
    try {
      String[] tok = rec.split(" ", 5);
      byte[] wrapped = Base64.getDecoder().decode(tok[4]);
      byte[] wrapIv = Base64.getDecoder().decode(tok[3]);
      byte[] contentKey = ClipCrypto.unwrap(tok[2], wrapIv, wrapped, ctx.privateKey());
      byte[] iv = Base64.getDecoder().decode(ivLine.substring(3).trim());
      String aadText = raw.get(0) + "\n" + String.join("\n", recLines);
      byte[] plain = ClipCrypto.body(false, contentKey, iv,
          aadText.getBytes(StandardCharsets.UTF_8), Base64.getDecoder().decode(body.toString()));
      List<String> rows = decodeRows(plain);
      if (rows.size() != h.lines) throw new UnreadableException();
      return rows;
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      throw new UnreadableException();
    }
  }

  private static List<String> decodeRows(byte[] plain) {
    String s = new String(plain, StandardCharsets.UTF_8);
    List<String> out = new ArrayList<>();
    int start = 0;
    for (int i = 0; i < s.length(); i++) {
      if (s.charAt(i) == '\n') {
        out.add(decodeRow(s.substring(start, i)));
        start = i + 1;
      }
    }
    if (start < s.length()) out.add(decodeRow(s.substring(start)));
    return out;
  }

  /**
   * Riga logica su una sola riga fisica: {@code \} &rarr; {@code \\},
   * {@code \n} &rarr; {@code \n}, {@code \r} &rarr; {@code \r}. Cosi' un record
   * fisso che contiene i byte 0x0A/0x0D (U+000A/U+000D nel testo) attraversa la
   * clipboard senza diventare uno spazio ne' spezzare la riga.
   */
  static String encodeRow(String s) {
    if (s == null || s.isEmpty()) return "";
    int extra = 0;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '\\' || c == '\n' || c == '\r') extra++;
    }
    if (extra == 0) return s;
    StringBuilder sb = new StringBuilder(s.length() + extra);
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '\\': sb.append("\\\\"); break;
        case '\n': sb.append("\\n"); break;
        case '\r': sb.append("\\r"); break;
        default: sb.append(c);
      }
    }
    return sb.toString();
  }

  /** Inversa di {@link #encodeRow}; una sequenza sconosciuta resta com'e'. */
  static String decodeRow(String s) {
    if (s == null || s.isEmpty() || s.indexOf('\\') < 0) return s == null ? "" : s;
    StringBuilder sb = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c != '\\' || i + 1 >= s.length()) { sb.append(c); continue; }
      char n = s.charAt(++i);
      if (n == 'n') sb.append('\n');
      else if (n == 'r') sb.append('\r');
      else if (n == '\\') sb.append('\\');
      else sb.append('\\').append(n);
    }
    return sb.toString();
  }

  private static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }

  /** Un token dell'header non puo' contenere spazi ne' separatori di riga. */
  private static String token(String s) {
    if (s == null) return "-";
    String t = s.trim().replaceAll("[^A-Za-z0-9_.@-]", "_");
    return t.isEmpty() ? "-" : t;
  }

  /** Header v4, oppure v1/v2/v3/estraneo (legacy=true). null se il file e' vuoto. */
  static Header parseHeader(List<String> raw) {
    if (raw == null || raw.isEmpty()) return null;
    String[] tok = raw.get(0).split(" ", 6);
    if (tok.length >= 2 && tok[0].equals(MAGIC)) {
      if (tok[1].equals(String.valueOf(VERSION)) && tok.length >= 6) {
        Header h = new Header();
        h.version = VERSION;
        try { h.lines = Integer.parseInt(tok[2]); } catch (NumberFormatException e) { return null; }
        if (h.lines < 0) return null;
        h.creator = dash(tok[3]);
        h.host = dash(tok[4]);
        int count;
        try { count = Integer.parseInt(tok[5]); } catch (NumberFormatException e) { return null; }
        if (count < 0) return null;
        for (int i = 0; i < count && 1 + i < raw.size(); i++) {
          String line = raw.get(1 + i);
          if (!line.startsWith("R ")) break;
          String[] r = line.split(" ", 3);
          h.recipients.add(r.length >= 2 ? dash(r[1]) : "");
        }
        h.recipients.removeIf(String::isEmpty);
        return h;
      }
      // v1/v2/v3: formato precedente (senza cifratura o con il corpo non binario)
      Header h = new Header();
      h.legacy = true;
      h.lines = -1;
      return h;
    }
    Header h = new Header();
    h.legacy = true;
    h.lines = -1;
    return h;
  }

  private static String dash(String s) { return s == null || s.equals("-") ? "" : s; }

  private List<String> readLines(Path p) throws IOException {
    long size = Files.size(p);
    if (size > MAX_FILE_BYTES) throw new TooLargeException();
    return Files.readAllLines(p, StandardCharsets.UTF_8);
  }

  private interface Action { void run() throws IOException; }

  /** Serializza append e creazione di un nome nuovo (read-modify-write). */
  private void withLock(Action action) throws IOException {
    Files.createDirectories(dir);
    dirPerms(dir);
    Path lockFile = dir.resolve(".lock");
    try (FileChannel ch = FileChannel.open(lockFile,
        StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
      filePerms(lockFile);
      try (FileLock ignored = ch.lock()) {
        action.run();
      }
    }
  }

  private static void dirPerms(Path p) {
    try {
      Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwx------"));
    } catch (IOException | UnsupportedOperationException ignored) {
      // Windows: nessun permesso POSIX, l'ACL della home vale gia'
    }
  }

  private static void filePerms(Path p) {
    try {
      Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rw-------"));
    } catch (IOException | UnsupportedOperationException ignored) {
      // Windows: vedi sopra
    }
  }
}
