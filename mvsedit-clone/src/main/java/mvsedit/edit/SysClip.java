package mvsedit.edit;

import java.awt.*;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;

/**
 * Ponte verso gli appunti di sistema (copia/incolla fra applicazioni) e verso
 * la selezione PRIMARY di X11 (il classico incolla col tasto centrale).
 *
 * <p>Ogni metodo e' sicuro in headless/sandbox: {@code write*} inghiotte
 * l'errore, {@code read*} restituisce null quando gli appunti non sono
 * disponibili, cosi' il chiamante ripiega sugli appunti interni. La PRIMARY non
 * esiste su tutte le piattaforme ({@link Toolkit#getSystemSelection()} puo'
 * restituire null o lanciare): in quel caso si comporta come "vuota".
 */
public final class SysClip {
  private SysClip() {}

  public static boolean available() {
    return system() != null;
  }

  /** True quando la piattaforma offre la selezione PRIMARY (X11). */
  public static boolean primaryAvailable() {
    return primary() != null;
  }

  /** Appunti di sistema (CLIPBOARD), null quando non disponibili. */
  private static Clipboard system() {
    try {
      return Toolkit.getDefaultToolkit().getSystemClipboard();
    } catch (Exception e) {
      return null;
    }
  }

  /**
   * Selezione PRIMARY (X11), null quando la piattaforma non la offre o siamo in
   * headless. Su Windows/macOS di solito non esiste: il tasto centrale ripiega
   * sulla CLIPBOARD.
   */
  private static Clipboard primary() {
    try {
      return Toolkit.getDefaultToolkit().getSystemSelection();
    } catch (Exception e) {
      return null;
    }
  }

  public static void write(String text) {
    write(system(), text);
  }

  /** Scrive la selezione PRIMARY quando la piattaforma la offre (best effort). */
  public static void writePrimary(String text) {
    write(primary(), text);
  }

  private static void write(Clipboard c, String text) {
    try {
      if (c == null || text == null) return;
      c.setContents(new StringSelection(text), null);
    } catch (Exception ignored) { /* headless/sandbox/busy: caller keeps internal copy */ }
  }

  /** @return testo della CLIPBOARD, o null quando non disponibile / non testuale. */
  public static String read() {
    return read(system());
  }

  /** @return testo della selezione PRIMARY, o null quando non disponibile / non testuale. */
  public static String readPrimary() {
    return read(primary());
  }

  private static String read(Clipboard c) {
    try {
      if (c == null) return null;
      if (c.isDataFlavorAvailable(DataFlavor.stringFlavor))
        return (String) c.getData(DataFlavor.stringFlavor);
    } catch (Exception ignored) { /* headless/sandbox/busy/locked */ }
    return null;
  }

  /**
   * Sceglie il testo da incollare col tasto centrale: la PRIMARY se c'e',
   * altrimenti la CLIPBOARD. Puro e testabile in headless.
   *
   * @return il primo testo non vuoto, o null quando lo sono entrambi
   */
  public static String pick(String primary, String clipboard) {
    if (primary != null && !primary.isEmpty()) return primary;
    if (clipboard != null && !clipboard.isEmpty()) return clipboard;
    return null;
  }
}
