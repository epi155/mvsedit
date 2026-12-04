package mvsedit.edit;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Risoluzione di un path digitato sulla command row dei comandi che aprono o
 * scrivono file ({@code EDIT}, {@code VIEW}, e in seguito {@code COPY},
 * {@code CREATE}, {@code REPLACE}, {@code COMPARE}).
 *
 * <p>Regole ISPF adattate al filesystem del PC:
 * <ul>
 *   <li>un path tra apici singoli o doppi puo' contenere spazi; gli apici
 *       vengono tolti ({@code 'dir/a b.txt'});</li>
 *   <li>{@code ~} e {@code ~/...} sono espansi nella home dell'utente;</li>
 *   <li>un path relativo e' risolto rispetto alla directory del tab attivo
 *       ({@link #baseFor(Path)}), non alla working directory del processo;</li>
 *   <li>il risultato e' normalizzato ({@code a/../b} diventa {@code b}).</li>
 * </ul>
 *
 * <p>Classe pura e headless-testabile: non tocca il disco e non verifica
 * l'esistenza (la decide il chiamante, che deve distinguere "non trovato" da
 * una directory da mostrare nel chooser).
 */
public final class PathRef {
  private PathRef() {}

  /** Toglie gli apici di apertura e chiusura se sono appaiati; trim del resto. */
  public static String unquote(String raw) {
    if (raw == null) return "";
    String s = raw.trim();
    if (s.length() >= 2) {
      char q = s.charAt(0);
      if ((q == '\'' || q == '"') && s.charAt(s.length() - 1) == q) {
        s = s.substring(1, s.length() - 1);
      }
    }
    return s;
  }

  /**
   * Risolve il path digitato, oppure null quando e' vuoto o non e' un path
   * valido per la piattaforma (caratteri illegali, NUL, ...).
   *
   * @param raw  il token come arriva da {@code PrimaryParser} (apici compresi)
   * @param base la directory di base, di norma {@link #baseFor(Path)} del tab
   */
  public static Path resolve(String raw, Path base) {
    String s = unquote(raw).trim();
    if (s.isEmpty()) return null;
    Path home = home();
    if (s.equals("~")) return home;
    if (s.startsWith("~/") || s.startsWith("~\\")) return home.resolve(s.substring(2)).normalize();
    Path p;
    try {
      p = Path.of(s);
    } catch (InvalidPathException e) {
      return null;
    }
    if (p.isAbsolute()) return p.normalize();
    Path b = base == null ? home : base;
    return b.resolve(p).normalize();
  }

  /**
   * Directory di base per i path relativi: quella del file del tab attivo,
   * altrimenti la home (tab vuoto o senza nome).
   */
  public static Path baseFor(Path file) {
    if (file == null) return home();
    Path abs = file.toAbsolutePath().normalize();
    Path parent = abs.getParent();
    return parent != null ? parent : abs;
  }

  private static Path home() {
    String h = System.getProperty("user.home");
    if (h == null || h.isEmpty()) return Path.of(".");
    try {
      return Path.of(h);
    } catch (InvalidPathException e) {
      return Path.of(".");
    }
  }
}
