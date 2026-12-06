package mvsedit.view;

import mvsedit.edit.SysClip;

import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import javax.swing.text.JTextComponent;
import java.util.function.BooleanSupplier;

/**
 * Keeps the command row at a fixed layout: labels never shift, total length
 * stays {@code cols}. Edits touching protected spans are rejected (violation
 * callback -> keyboard lock). The value spans are fitted to their width
 * (deletions space-padded) with the caret restored right after the edit.
 *
 * <p>The {@code Command ===>} span is a window on the logical {@link CmdText}
 * (up to {@link CmdText#MAX} characters): typing past the right edge scrolls
 * the window instead of locking the keyboard, and the command is kept in full
 * outside the document. The {@code Scroll ===>} field keeps its 4-character
 * limit. Typing honours the editor's Insert/Replace mode like the data area;
 * in overwrite mode the typed characters replace the cells under the caret.
 * A command that would grow past {@link CmdText#MAX} is refused with the
 * {@link #setOnFull(Runnable)} callback (keyboard lock, "command field full"),
 * leaving the text untouched.
 *
 * <p>The command also has a <b>logical selection</b> in {@link CmdText}: the
 * document selection is only its visible projection. {@link #selectAllByArea}
 * implements Ctrl+A per caret area, {@link #extendSelection} the Shift+arrows
 * and {@link #selectToEdge} Shift+Home/End; {@link #copySelection}/
 * {@link #cutSelection} copy/cut the hidden text too
 * and {@link #pasteOverSelection} replaces the whole selection atomically.
 * Typing, Backspace/Delete and paste over a selection go through the same
 * transaction: the whole logical range is removed, and the text and the
 * selection are restored (locking the keyboard) when the result would pass
 * {@link CmdText#MAX}.
 * Programmatic writes use {@link #runBypass(Runnable)}.
 */
public class CmdRowFilter extends DocumentFilter {
  private int cols;
  private Runnable onViolation;
  private Runnable onFull; // command field at CmdText.MAX (keyboard lock)
  private boolean bypass;
  private final JTextComponent component; // nullable (headless tests)
  private final CmdText cmdText;
  /** true = insert, false = overwrite (the editor's mode). */
  private BooleanSupplier insertMode = () -> true;
  /** Copia interna del comando quando gli appunti di sistema non ci sono. */
  private String clip;
  /** True while the filter itself moves the document caret/selection. */
  private boolean projecting;
  /** Native replaceSelection handshake: the remove half has been consumed. */
  private boolean selTx;
  private int txAt;
  private String txText;
  private int txAnchor;
  private int txCaret;

  public CmdRowFilter(int cols, Runnable onViolation) {
    this(cols, onViolation, null);
  }

  public CmdRowFilter(int cols, Runnable onViolation, JTextComponent component) {
    this(cols, onViolation, component, null);
  }

  public CmdRowFilter(int cols, Runnable onViolation, JTextComponent component,
      BooleanSupplier insertMode) {
    this(cols, onViolation, component, insertMode, null);
  }

  public CmdRowFilter(int cols, Runnable onViolation, JTextComponent component,
      BooleanSupplier insertMode, CmdText cmdText) {
    this.cols = cols;
    this.onViolation = onViolation;
    this.component = component;
    this.cmdText = cmdText == null ? new CmdText() : cmdText;
    if (insertMode != null) this.insertMode = insertMode;
    if (component != null) { // a real pointer/caret move invalidates the logical selection
      component.addCaretListener(e -> {
        if (projecting) return;
        selTx = false;
        if (this.cmdText.hasSelection()) this.cmdText.clearSelection();
      });
    }
  }

  /** Logical command behind the window (shared with the frame). */
  public CmdText getCmdText() { return cmdText; }

  public void setCols(int c) {
    cols = c;
    cmdText.clampOffset(CmdRow.cmdW(c));
  }

  public void setOnViolation(Runnable r) { onViolation = r; }

  /** Callback for a command that would grow past {@link CmdText#MAX}. */
  public void setOnFull(Runnable r) { onFull = r; }

  /** Run programmatic document writes (setText) past the filter. */
  public void runBypass(Runnable r) {
    bypass = true;
    try { r.run(); } finally { bypass = false; }
  }

  private void violate() { if (onViolation != null) onViolation.run(); }

  private void full() {
    if (onFull != null) onFull.run(); else violate();
  }

  private static String sanitize(String text) {
    return text == null ? "" : text.replaceAll("[\\r\\n\\t]", " ");
  }

  private static String fit(String s, int width) {
    if (s.length() > width) return s.substring(0, width);
    StringBuilder b = new StringBuilder(s);
    while (b.length() < width) b.append(' ');
    return b.toString();
  }

  // ---- logical selection (command row, called from the controller) ----

  public boolean hasSelection() { return cmdText.hasSelection(); }

  /**
   * Ctrl+A, by the area of the caret: the command field selects the whole
   * logical command (the window scrolls to its tail), the Scroll field selects
   * only its real value, the labels do nothing.
   */
  public void selectAllByArea() {
    if (component == null) return;
    int caret = component.getCaretPosition();
    if (CmdRow.inCmdArea(caret, cols)) {
      cmdText.selectAll();
      if (!cmdText.hasSelection()) return; // empty command: nothing to select
      int width = CmdRow.cmdW(cols);
      cmdText.setOffset(CmdText.maxOffset(cmdText.length(), width)); // show the tail
      int cell = Math.max(0, Math.min(width - 1, cmdText.length() - cmdText.offset()));
      render(scroll(), CmdRow.cmdStart() + cell);
    } else if (CmdRow.inScrollArea(caret, cols)) {
      cmdText.clearSelection();
      selectScrollValue();
    }
    // labels: no effect
  }

  /**
   * Shift+Home/End, by the area of the caret: select from the logical caret
   * (or from the anchor of an existing selection) to the start/end of the
   * command text, or to the start/end of the real characters of the Scroll
   * value. The labels do nothing, like Ctrl+A.
   */
  public void selectToEdge(boolean toEnd) {
    if (component == null) return;
    int caret = component.getCaretPosition();
    if (CmdRow.inCmdArea(caret, cols)) {
      selectCommandToEdge(toEnd);
    } else if (CmdRow.inScrollArea(caret, cols)) {
      selectScrollToEdge(toEnd);
    }
    // labels: no effect
  }

  /** Select from the command anchor (or caret) to the logical start/end. */
  private void selectCommandToEdge(boolean toEnd) {
    int width = CmdRow.cmdW(cols);
    int cell = Math.max(0, Math.min(width, component.getCaretPosition() - CmdRow.cmdStart()));
    int cur = Math.min(cmdText.length(), cmdText.offset() + cell);
    boolean had = cmdText.hasSelection();
    int anchor = had ? cmdText.selAnchor() : cur;
    int target = toEnd ? cmdText.length() : 0;
    cmdText.setSelection(anchor, target);
    // Nothing to select from a padded cell past the text: keep the caret there
    // instead of jumping back to the logical edge (same rule as Shift+Right).
    if (!had && !cmdText.hasSelection()) return;
    cmdText.setOffset(cmdText.offsetForCaret(target, width));
    render(scroll(), CmdRow.cmdStart() + (target - cmdText.offset()));
  }

  /** Select from the Scroll anchor (or caret) to the value start/end. */
  private void selectScrollToEdge(boolean toEnd) {
    int[] r = CmdRow.scrollValueRange(component.getText(), cols);
    int lo = r[0], hi = r[1];
    cmdText.clearSelection();
    int caret = component.getCaretPosition();
    int selStart = component.getSelectionStart();
    int selEnd = component.getSelectionEnd();
    int anchor = (selStart != selEnd && caret == selStart) ? selEnd : selStart;
    if (selStart == selEnd) anchor = caret;
    anchor = Math.max(lo, Math.min(hi, anchor));
    int target = toEnd ? hi : lo;
    projecting = true;
    try {
      if (anchor == target) {
        component.setCaretPosition(target);
      } else {
        component.setCaretPosition(anchor);
        component.moveCaretPosition(target);
      }
    } finally {
      projecting = false;
    }
  }

  /** Select only the real characters of the Scroll value (a visible selection). */
  private void selectScrollValue() {
    int[] r = CmdRow.scrollValueRange(component.getText(), cols);
    projecting = true;
    try {
      if (r[1] > r[0]) {
        // the caret ends on the right (like Ctrl+A): Shift+Left then shrinks
        component.setCaretPosition(r[0]);
        component.moveCaretPosition(r[1]);
      } else {
        component.setCaretPosition(r[0]);
      }
    } finally {
      projecting = false;
    }
  }

  /**
   * Shift+Left/Right on the command row: extend the logical selection and
   * scroll the window with it. In the Scroll field the selection stays inside
   * the value; on the labels nothing happens.
   */
  public void extendSelection(boolean right) {
    if (component == null) return;
    int caret = component.getCaretPosition();
    int cell = caret - CmdRow.cmdStart();
    int width = CmdRow.cmdW(cols);
    if (cell >= 0 && cell <= width) {
      extendCommand(right);
    } else if (CmdRow.inScrollArea(caret, cols)) {
      extendScroll(right);
    }
    // labels: no effect
  }

  private void extendCommand(boolean right) {
    int width = CmdRow.cmdW(cols);
    int cell = Math.max(0, Math.min(width, component.getCaretPosition() - CmdRow.cmdStart()));
    int cur = Math.min(cmdText.length(), cmdText.offset() + cell);
    boolean had = cmdText.hasSelection();
    int anchor, caret;
    if (had) {
      anchor = cmdText.selAnchor();
      caret = cmdText.selCaret() + (right ? 1 : -1);
    } else {
      anchor = cur;
      caret = cur + (right ? 1 : -1);
    }
    caret = Math.max(0, Math.min(cmdText.length(), caret));
    cmdText.setSelection(anchor, caret);
    // Nothing to extend from a cell past the text: keep the caret where it is
    // instead of jumping back to the logical end.
    if (!had && !cmdText.hasSelection()) return;
    int target = cmdText.hasSelection() ? cmdText.selCaret() : caret;
    cmdText.setOffset(cmdText.offsetForCaret(target, width));
    int out = CmdRow.cmdStart() + (target - cmdText.offset());
    render(scroll(), out);
  }

  private void extendScroll(boolean right) {
    int[] r = CmdRow.scrollValueRange(component.getText(), cols);
    int lo = r[0], hi = r[1];
    int caret = component.getCaretPosition();
    int selStart = component.getSelectionStart();
    int selEnd = component.getSelectionEnd();
    int anchor = (selStart != selEnd && caret == selStart) ? selEnd : selStart;
    if (selStart == selEnd) anchor = caret;
    int c = Math.max(lo, Math.min(hi, caret + (right ? 1 : -1)));
    int a = Math.max(lo, Math.min(hi, anchor));
    cmdText.clearSelection();
    projecting = true;
    try {
      if (a == c) component.setCaretPosition(c);
      else { component.setCaretPosition(a); component.moveCaretPosition(c); }
    } finally {
      projecting = false;
    }
  }

  /** Plain arrows with a selection collapse it to the start/end (no extra move). */
  public void collapseSelection(boolean toEnd) {
    if (!cmdText.hasSelection()) return;
    int target = toEnd ? cmdText.selEnd() : cmdText.selStart();
    cmdText.clearSelection();
    int width = CmdRow.cmdW(cols);
    cmdText.setOffset(cmdText.offsetForCaret(target, width));
    render(scroll(), CmdRow.cmdStart() + (target - cmdText.offset()));
  }

  /** Drop the logical selection and the visible highlight. */
  public void clearSelection() {
    if (!cmdText.hasSelection()) return;
    cmdText.clearSelection();
    if (component != null) {
      int p = Math.max(0, Math.min(component.getDocument().getLength(), component.getCaretPosition()));
      projecting = true;
      try {
        component.setSelectionStart(p);
        component.setSelectionEnd(p);
      } finally {
        projecting = false;
      }
    }
  }

  /** Ctrl+C: copy the whole logical selection (hidden text included). */
  public boolean copySelection() {
    if (!cmdText.hasSelection()) return false;
    clip = cmdText.selected();
    SysClip.write(clip);
    return true;
  }

  /** Ctrl+X: copy the whole logical selection, then delete it. */
  public boolean cutSelection() {
    if (!cmdText.hasSelection()) return false;
    clip = cmdText.selected();
    SysClip.write(clip);
    int caret = cmdText.deleteSelection();
    placeLogicalCaret(caret);
    return true;
  }

  /**
   * Paste over the logical selection.
   *
   * @return {@code false} only when the result would pass {@link CmdText#MAX}:
   *         the text and the selection are kept.
   */
  public boolean pasteOverSelection() {
    if (!cmdText.hasSelection()) return false;
    String txt = SysClip.read();
    if (txt == null || txt.isEmpty()) txt = clip;
    if (txt == null || txt.isEmpty()) return true; // nothing to paste: keep it
    int caret = cmdText.replaceSelection(txt);
    if (caret < 0) return false;
    placeLogicalCaret(caret);
    return true;
  }

  /** Place the document caret after a successful logical edit. */
  private void placeLogicalCaret(int caret) {
    int width = CmdRow.cmdW(cols);
    cmdText.setOffset(cmdText.offsetForCaret(caret, width));
    render(scroll(), CmdRow.cmdStart() + (caret - cmdText.offset()));
  }

  /** Re-render the whole row from the logical text and project the selection. */
  public void render(String scroll, int caretCell) {
    if (component == null) return;
    selTx = false; // a programmatic render cancels a pending native edit
    String row = CmdRow.formatWindow(cmdText, scroll == null ? "" : scroll, cols);
    projecting = true;
    try {
      runBypass(() -> component.setText(row));
      placeCaretAndSelection(caretCell);
    } finally {
      projecting = false;
    }
  }

  private String scroll() {
    return component == null ? "" : CmdRow.getScrollText(component.getText(), cols);
  }

  // ---- document filter ----

  @Override public void insertString(FilterBypass fb, int off, String text, AttributeSet a)
      throws BadLocationException {
    replace(fb, off, 0, text, a);
  }

  @Override public void remove(FilterBypass fb, int off, int len) throws BadLocationException {
    replace(fb, off, len, "", null);
  }

  @Override public void replace(FilterBypass fb, int off, int len, String text, AttributeSet a)
      throws BadLocationException {
    if (bypass) { super.replace(fb, off, len, text, a); return; }
    String ins = sanitize(text);
    int docLen = fb.getDocument().getLength();
    int cs = CmdRow.cmdStart(), ce = cs + CmdRow.cmdW(cols);
    int ss = CmdRow.scrollStart(cols), se = ss + CmdRow.SCROLL_W;

    // Typing/Backspace/Delete/paste over the logical selection: the whole
    // logical range is affected, never only the visible projection.
    if (cmdText.hasSelection() && off >= cs - 1 && off <= ce) {
      if (len > 0 && !ins.isEmpty()) {
        // native replaceSelection: one replace over the visible projection,
        // applied atomically on the whole logical range
        int caret = cmdText.replaceSelection(ins);
        if (caret < 0) { full(); return; } // text and selection untouched
        renderCommand(fb, caret, a);
        return;
      }
      if (len > 0) { // remove half of a native replaceSelection, or Backspace/Delete
        if (!selTx) snapshotTx();
        int caret = cmdText.deleteSelection();
        if (caret >= 0) {
          selTx = true;
          txAt = caret;
          renderCommand(fb, caret, a);
          return;
        }
        selTx = false;
      } else if (!ins.isEmpty()) { // insert with an empty visible projection
        int caret = cmdText.replaceSelection(ins);
        if (caret < 0) {
          full();
          return;
        }
        renderCommand(fb, caret, a);
        return;
      }
    }

    // Insert half of a native replaceSelection whose remove we already applied.
    if (selTx && len == 0 && !ins.isEmpty()) {
      boolean ok = cmdText.insert(txAt, ins, false);
      int caret = ok ? txAt + ins.length() : -1;
      selTx = false;
      if (!ok) {
        cmdText.setText(txText);
        cmdText.setSelection(txAnchor, txCaret);
        renderCommand(fb, cmdText.selCaret(), a);
        full(); // command field full: the previous text and selection are back
        return;
      }
      renderCommand(fb, caret, a);
      return;
    }
    selTx = false;

    if (len > 0) {
      if (off >= cs && off + len <= ce) { // removal inside the command window
        commandRemove(fb, off - cs, len, a);
        return;
      }
      if (off >= ss && off + len <= se) { // removal inside the scroll field
        scrollReplace(fb, off, len, "", a);
        return;
      }
      // backspace at the left edge of a scrolled command window: delete the
      // hidden character instead of eating into the "Command ===>" label
      if (off == cs - 1 && len == 1 && cmdText.offset() > 0) {
        commandRemove(fb, off - cs, len, a);
        return;
      }
      violate();
      return;
    }

    if (ins.isEmpty()) return; // pure no-op
    if (off >= cs && off < ce) {
      commandInsert(fb, off - cs, ins, a);
      return;
    }
    if (off >= ss && off < se) {
      scrollReplace(fb, off, 0, ins, a);
      return;
    }
    // caret past the very end (native END key): the scroll field's fifth cell
    // is already over the 4-character limit, so typing there is ignored
    if (off == docLen && docLen == se) return;
    violate();
  }

  private void snapshotTx() {
    txText = cmdText.text();
    txAnchor = cmdText.selAnchor();
    txCaret = cmdText.selCaret();
  }

  /** Insert/overwrite at a cell of the command window. */
  private void commandInsert(FilterBypass fb, int cell, String ins, AttributeSet a)
      throws BadLocationException {
    int at = cmdText.offset() + cell;
    boolean overwrite = !insertMode.getAsBoolean();
    if (!cmdText.insert(at, ins, overwrite)) {
      full(); // command field full (CmdText.MAX): the text is left untouched
      return;
    }
    renderCommand(fb, at + ins.length(), a);
  }

  /** Remove at a cell of the command window (negative for the left backspace). */
  private void commandRemove(FilterBypass fb, int cell, int len, AttributeSet a)
      throws BadLocationException {
    int at = cmdText.offset() + cell;
    if (at < 0) { violate(); return; } // unreachable: guarded by the offset check
    cmdText.remove(at, len);
    renderCommand(fb, at, a);
  }

  /** Re-render the window on the logical text and place the caret after it. */
  private void renderCommand(FilterBypass fb, int caret, AttributeSet a)
      throws BadLocationException {
    int width = CmdRow.cmdW(cols);
    cmdText.clampOffset(width);
    int off = cmdText.offsetForCaret(caret, width);
    cmdText.setOffset(off);
    int docLen = fb.getDocument().getLength();
    String old = fb.getDocument().getText(0, docLen);
    String scroll = CmdRow.getScrollText(old, cols);
    String row = CmdRow.formatWindow(cmdText, scroll, cols);
    projecting = true;
    try {
      fb.replace(0, docLen, row, a); // whole row: total length constant
      placeCaretAndSelection(CmdRow.cmdStart() + (caret - off));
    } finally {
      projecting = false;
    }
  }

  /**
   * Place the caret and project the visible part of the logical selection.
   * The caret stays on the logical side (selection start or end).
   */
  private void placeCaretAndSelection(int caretCell) {
    if (component == null) return;
    int len = component.getDocument().getLength();
    int width = CmdRow.cmdW(cols);
    int[] vis = cmdText.hasSelection() ? cmdText.visibleSelection(width) : null;
    if (vis == null) {
      component.setCaretPosition(Math.max(0, Math.min(len, caretCell)));
      return;
    }
    int p0 = Math.max(0, Math.min(len, CmdRow.cmdStart() + vis[0]));
    int p1 = Math.max(0, Math.min(len, CmdRow.cmdStart() + vis[1]));
    if (p0 == p1) { component.setCaretPosition(p1); return; }
    int logicalCaretCell = cmdText.selCaret() - cmdText.offset();
    if (logicalCaretCell <= vis[0]) { // reversed: caret on the left edge
      component.setCaretPosition(p1);
      component.moveCaretPosition(p0);
    } else {
      component.setCaretPosition(p0);
      component.moveCaretPosition(p1);
    }
  }

  /** Same fit/limit rules as before, applied to the small scroll span. */
  private void scrollReplace(FilterBypass fb, int off, int len, String ins, AttributeSet a)
      throws BadLocationException {
    int ss = CmdRow.scrollStart(cols);
    int end = ss + CmdRow.SCROLL_W;
    String cur = fb.getDocument().getText(ss, end - ss);
    int rel = Math.max(0, Math.min(cur.length(), off - ss));
    int cut = Math.max(0, Math.min(cur.length() - rel, len));
    if (len == 0 && !ins.isEmpty() && !insertMode.getAsBoolean())
      cut = Math.max(0, Math.min(cur.length() - rel, ins.length()));
    String next = fit(cur.substring(0, rel) + ins + cur.substring(rel + cut), end - ss);
    // the scroll value accepts at most 4 characters (PAGE/HALF/DATA are the
    // longest values); the fifth cell of the field stays blank
    if (next.length() > CmdRow.SCROLL_MAX)
      next = fit(next.substring(0, CmdRow.SCROLL_MAX), end - ss);
    fb.replace(ss, end - ss, next, a);
    placeCaret(Math.min(off + ins.length(), end));
  }

  /** Caret right after the edited chars (null-safe for headless use). */
  private void placeCaret(int dot) {
    if (component == null) return;
    int len = component.getDocument().getLength();
    component.setCaretPosition(Math.max(0, Math.min(len, dot)));
  }
}
