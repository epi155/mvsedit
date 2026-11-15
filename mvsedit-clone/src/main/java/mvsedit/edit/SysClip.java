package mvsedit.edit;

import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;

/**
 * System clipboard bridge (cross-application copy/paste).
 * Every method is headless/sandbox-safe: write() swallows, read() returns
 * null when unavailable, so callers fall back to the internal clipboard.
 */
public final class SysClip {
  private SysClip() {}

  public static boolean available() {
    try {
      Toolkit.getDefaultToolkit().getSystemClipboard();
      return true;
    } catch (Exception e) {
      return false;
    }
  }

  public static void write(String text) {
    try {
      if (text == null) return;
      Toolkit.getDefaultToolkit().getSystemClipboard()
          .setContents(new StringSelection(text), null);
    } catch (Exception ignored) { /* headless/sandbox/busy: caller keeps internal copy */ }
  }

  /** @return clipboard text, or null when unavailable / non-textual. */
  public static String read() {
    try {
      Clipboard c = Toolkit.getDefaultToolkit().getSystemClipboard();
      if (c.isDataFlavorAvailable(DataFlavor.stringFlavor))
        return (String) c.getData(DataFlavor.stringFlavor);
    } catch (Exception ignored) { /* headless/sandbox/busy/locked */ }
    return null;
  }
}
