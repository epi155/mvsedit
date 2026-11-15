package mvsedit.primary;

import java.awt.AWTEvent;
import java.awt.event.KeyEvent;

/**
 * Svuotamento della coda eventi durante una scansione lunga ({@code FIND} /
 * {@code CHANGE} su file enormi), per poterla interrompere con {@code Esc}.
 *
 * <p>La scansione gira sull'EDT: gli eventi dell'utente restano in coda finche'
 * il comando non finisce. Qui la coda viene <b>solo svuotata, mai dispatchata</b>
 * (un comando rientrante modificherebbe il buffer a meta' lavoro): l'unico
 * evento letto e' {@code Esc} premuto, gli altri tasti digitati durante la
 * scansione vengono scartati e gli eventi non-tastiera vengono rimessi in coda
 * per dopo la scansione.</p>
 *
 * <p>La lettura e' non bloccante per contratto: {@link Source#poll()} restituisce
 * {@code null} quando la coda e' vuota (l'implementazione EDT usa un evento
 * sentinella, perche' {@code EventQueue.peekEvent()} bloccherebbe). La classe
 * resta cosi' testabile senza EDT e senza display.</p>
 */
public final class ScanPump {
  private ScanPump() { }

  /** Sorgente non bloccante di eventi ({@code null} = coda vuota). */
  public interface Source {
    AWTEvent poll();
  }

  /** RImmissione in coda di un evento da dispatchare a scansione finita. */
  public interface Sink {
    void repost(AWTEvent event);
  }

  /**
   * Svuota la coda senza dispatchare.
   *
   * @return true quando l'utente ha premuto {@code Esc}: la scansione si ferma
   *         al prossimo confine di chunk, come a fine file
   */
  public static boolean drain(Source source, Sink sink) {
    boolean cancel = false;
    AWTEvent e;
    while ((e = source.poll()) != null) {
      if (e instanceof KeyEvent) {
        KeyEvent k = (KeyEvent) e;
        // solo la PRESSIONE di Esc interrompe (il rilascio e i tasti digitati
        // nel frattempo sono scartati: l'utente sta aspettando la fine)
        if (k.getID() == KeyEvent.KEY_PRESSED && k.getKeyCode() == KeyEvent.VK_ESCAPE) cancel = true;
        continue;
      }
      sink.repost(e);
    }
    return cancel;
  }
}
