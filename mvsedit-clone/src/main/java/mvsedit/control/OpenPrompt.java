package mvsedit.control;

import mvsedit.i18n.Messages;
import mvsedit.io.Adapters;
import mvsedit.io.FixedPolicy;
import mvsedit.io.disk.DiskSpace;
import mvsedit.io.view.OpenPolicy;
import mvsedit.model.Buffer;
import mvsedit.view.WindowPlace;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Path;

/**
 * Apertura di un file con la scelta a tre esiti:
 *
 * <ol>
 *   <li>il file sta in memoria: EDIT normale (nessun popup);</li>
 *   <li>non sta in memoria ma c'e' spazio per l'EDIT su disco: popup
 *       <b>[View] / [Edit] / [Cancel]</b> (View preselezionato) che avvisa del
 *       degrado (FIND, CHANGE e SAVE piu' lenti);</li>
 *   <li>nemmeno lo swap basta: VIEW come prima, con il messaggio attuale.</li>
 * </ol>
 *
 * <p>{@code --view} forza VIEW senza popup. {@code --edit-large} sceglie EDIT
 * su disco senza popup. In un ambiente headless il popup non esiste: default
 * View. {@code Cancel} (o la chiusura della finestra) annulla l'apertura: i
 * metodi restituiscono {@code null} e il chiamante non apre nulla.
 *
 * <p>I record fissi ({@code --lrecl}) seguono la stessa scala: EDIT in memoria
 * quando ci stanno, EDIT su disco quando il charset e' biunivoco e lo swap ha
 * spazio, altrimenti VIEW.
 */
public final class OpenPrompt {
  private OpenPrompt() {}

  /** Esito del popup: View, Edit oppure apertura annullata. */
  public enum Choice { VIEW, EDIT, CANCEL }

  /** Cartella di swap dell'utente: {@code --swap-dir}, {@code MVSEDIT_SWAP_DIR}, default. */
  public static Path swapDir() {
    return mvsedit.io.disk.SwapLocation.resolve();
  }

  /**
   * Apre {@code p} secondo la politica, chiedendo conferma quando serve.
   *
   * @param forceView {@code --view}: sola lettura, nessuna domanda
   * @param editLarge {@code --edit-large}: EDIT su disco senza domanda
   * @param parent    finestra per il popup (null = schermo)
   * @return il buffer, oppure null quando l'utente annulla l'apertura
   */
  public static Buffer open(Path p, Charset preferred, boolean forceView, boolean editLarge,
                            Component parent) throws IOException {
    return open(p, preferred, forceView, editLarge, parent, 0, 1);
  }

  /**
   * Come {@link #open(Path, Charset, boolean, boolean, Component)} ma con la
   * memoria gia' occupata dagli altri tab ({@code usedBytes}, da
   * {@code Buffer.memoryBytes()}) e il numero di tab aperti (per dividere il
   * budget delle cache VIEW). Il primo file della finestra passa 0 e 1.
   */
  public static Buffer open(Path p, Charset preferred, boolean forceView, boolean editLarge,
                            Component parent, long usedBytes, int openTabs) throws IOException {
    long maxHeap = Runtime.getRuntime().maxMemory();
    if (!forceView) {
      OpenPolicy.Decision d = OpenPolicy.decideFor(p, maxHeap, usedBytes);
      if (d.mode != OpenPolicy.Mode.EDIT) {
        DiskSpace.Plan plan = DiskSpace.check(p, swapDir());
        if (plan.possible) {
          Choice c = editLarge ? Choice.EDIT : askChoice(parent, d.fileSize);
          if (c == Choice.CANCEL) return null;
          if (c == Choice.EDIT)
            return Adapters.loadDiskEdit(p, preferred, swapDir(), plan.journalCap);
        }
      }
    }
    return Adapters.loadAsync(p, preferred, forceView, usedBytes,
        OpenPolicy.viewCacheBytes(maxHeap, openTabs));
  }

  /**
   * Apertura di un file a <b>record fissi</b> ({@code --lrecl}): EDIT in
   * memoria se ci sta, altrimenti EDIT su disco con lo stesso popup (solo con
   * un charset biunivoco, deciso da {@link FixedPolicy}), altrimenti VIEW.
   *
   * @return il buffer, oppure null quando l'utente annulla l'apertura
   */
  public static Buffer openFixed(Path p, Charset preferred, int lrecl, boolean forceView,
                                 boolean editLarge, Component parent) throws IOException {
    return openFixed(p, preferred, lrecl, forceView, editLarge, parent, 0, 1);
  }

  /** Come {@link #openFixed(Path, Charset, int, boolean, boolean, Component)} con i tab. */
  public static Buffer openFixed(Path p, Charset preferred, int lrecl, boolean forceView,
                                 boolean editLarge, Component parent, long usedBytes,
                                 int openTabs) throws IOException {
    long maxHeap = Runtime.getRuntime().maxMemory();
    Charset cs = preferred;
    FixedPolicy.Plan fp = FixedPolicy.choose(cs, forceView);
    if (fp.edit) {
      OpenPolicy.Decision d = OpenPolicy.decideFixedFor(p, lrecl, maxHeap, usedBytes);
      if (d.mode == OpenPolicy.Mode.EDIT) {
        try {
          Buffer b = Adapters.loadFixedEdit(p, fp.readCharset, lrecl);
          if (!fp.notice.isEmpty()) b.setOpenNote(fp.notice);
          return b;
        } catch (OutOfMemoryError oom) {
          Buffer b = Adapters.loadFixed(p, fp.readCharset, lrecl,
              OpenPolicy.viewCacheBytes(maxHeap, openTabs));
          b.setOpenNote("Opened in VIEW: out of memory");
          return b;
        }
      }
      DiskSpace.Plan plan = DiskSpace.check(p, swapDir());
      if (plan.possible) {
        Choice c = editLarge ? Choice.EDIT : askChoice(parent, d.fileSize);
        if (c == Choice.CANCEL) return null;
        if (c == Choice.EDIT)
          return Adapters.loadDiskEditFixed(p, fp.readCharset, lrecl, swapDir(),
              plan.journalCap);
      }
    }
    // VIEW: lo stesso charset byte-fedele dell'EDIT (base EBCDIC -> -B)
    Buffer b = Adapters.loadFixed(p, fp.readCharset, lrecl,
        OpenPolicy.viewCacheBytes(maxHeap, openTabs));
    String note = fp.edit ? "Opened in VIEW: file too large for EDIT" : fp.notice;
    if (note != null && !note.isEmpty()) b.setOpenNote(note);
    return b;
  }

  /** Scelta del popup; in headless il default e' View (come prima). */
  public static Choice askChoice(Component parent, long fileSize) {
    if (GraphicsEnvironment.isHeadless()) return Choice.VIEW;
    String[] options = {
        Messages.get("open.disk.view"),
        Messages.get("open.disk.edit"),
        Messages.get("open.disk.cancel"),
    };
    String msg = Messages.format("open.disk.message", fileSize / (1024 * 1024));
    final Object[] value = {JOptionPane.UNINITIALIZED_VALUE};
    Runnable show = () -> {
      JOptionPane pane = new JOptionPane(msg, JOptionPane.QUESTION_MESSAGE,
          JOptionPane.DEFAULT_OPTION, null, options, options[0]);
      JDialog d = pane.createDialog(parent, Messages.get("open.disk.title"));
      try {
        d.setResizable(false);
        centerPopup(d, parent);
        d.setVisible(true);
        value[0] = pane.getValue();
      } finally {
        d.dispose();
      }
    };
    if (SwingUtilities.isEventDispatchThread()) {
      show.run();
    } else {
      try {
        SwingUtilities.invokeAndWait(show);
      } catch (Exception e) {
        return Choice.VIEW;
      }
    }
    if (options[1].equals(value[0])) return Choice.EDIT;
    if (options[2].equals(value[0])) return Choice.CANCEL;
    return Choice.VIEW; // View, chiusura della finestra o Esc
  }

  /**
   * Centra il popup sullo schermo salvato dall'applicazione quando non c'e' una
   * finestra proprietaria visibile (apertura da riga di comando: il frame non
   * esiste ancora e un dialog senza owner finirebbe sullo schermo principale).
   * Con un frame visibile resta il centro del frame, che e' gia' sullo schermo
   * giusto.
   */
  private static void centerPopup(java.awt.Window d, Component parent) {
    if (parent != null && parent.isShowing()) {
      d.setLocationRelativeTo(parent);
      return;
    }
    try {
      java.awt.GraphicsDevice[] devs =
          GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
      String[] ids = new String[devs.length];
      java.awt.Rectangle[] bounds = new java.awt.Rectangle[devs.length];
      for (int i = 0; i < devs.length; i++) {
        try { ids[i] = devs[i].getIDstring(); } catch (Exception e) { ids[i] = ""; }
        try { bounds[i] = devs[i].getDefaultConfiguration().getBounds(); }
        catch (Exception e) { bounds[i] = new java.awt.Rectangle(); }
      }
      java.awt.Rectangle s = WindowPlace.screenFor(ids, bounds, WindowPlace.loadWin());
      d.setLocation(WindowPlace.centerIn(s, d.getWidth(), d.getHeight()));
    } catch (Exception ignored) { /* posizione di default del sistema */ }
  }
}
