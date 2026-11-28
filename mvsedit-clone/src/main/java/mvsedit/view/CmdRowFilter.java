package mvsedit.view;

import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import javax.swing.text.JTextComponent;
import java.util.function.BooleanSupplier;

/**
 * Keeps the command row at a fixed layout: labels never shift, total length
 * stays {@code cols}. Edits touching protected spans are rejected (violation
 * callback -> keyboard lock); writable-span edits are fitted to the span width
 * (overflow truncated, deletions space-padded) with the caret restored right
 * after the edit (a whole-span replace would otherwise fling it to span end).
 *
 * <p>Typing honours the editor's Insert/Replace mode like the data area: in
 * overwrite mode (the 3270 default) the typed characters replace the cells
 * under the caret; in insert mode the rest of the span shifts right (and the
 * overflow is truncated). Programmatic writes use {@link #runBypass(Runnable)}.
 */
public class CmdRowFilter extends DocumentFilter {
  private int cols;
  private Runnable onViolation;
  private boolean bypass;
  private final JTextComponent component; // nullable (headless tests)
  /** true = insert, false = overwrite (the editor's mode). */
  private BooleanSupplier insertMode = () -> true;

  public CmdRowFilter(int cols, Runnable onViolation) {
    this(cols, onViolation, null);
  }

  public CmdRowFilter(int cols, Runnable onViolation, JTextComponent component) {
    this(cols, onViolation, component, null);
  }

  public CmdRowFilter(int cols, Runnable onViolation, JTextComponent component,
      BooleanSupplier insertMode) {
    this.cols = cols;
    this.onViolation = onViolation;
    this.component = component;
    if (insertMode != null) this.insertMode = insertMode;
  }

  public void setCols(int c) { cols = c; }
  public void setOnViolation(Runnable r) { onViolation = r; }

  /** Run programmatic document writes (setText) past the filter. */
  public void runBypass(Runnable r) {
    bypass = true;
    try { r.run(); } finally { bypass = false; }
  }

  private void violate() { if (onViolation != null) onViolation.run(); }

  /** Start of the writable span strictly containing offset, or -1. */
  private int spanStartAt(int off) {
    int cs = CmdRow.cmdStart(), ce = cs + CmdRow.cmdW(cols);
    int ss = CmdRow.scrollStart(cols), se = ss + CmdRow.SCROLL_W;
    if (off >= cs && off < ce) return cs;
    if (off >= ss && off < se) return ss;
    return -1;
  }

  private int spanEnd(int start) {
    return start == CmdRow.cmdStart() ? start + CmdRow.cmdW(cols) : start + CmdRow.SCROLL_W;
  }

  /** Removal range fully inside one writable span. */
  private boolean removable(int off, int len) {
    int cs = CmdRow.cmdStart(), ce = cs + CmdRow.cmdW(cols);
    int ss = CmdRow.scrollStart(cols), se = ss + CmdRow.SCROLL_W;
    return (off >= cs && off + len <= ce) || (off >= ss && off + len <= se);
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
    int span;
    if (len > 0) {
      if (!removable(off, len)) { violate(); return; }
      span = spanStartAt(off); // inside: removal range lies within one span
    } else if (!ins.isEmpty()) {
      span = spanStartAt(off);
      if (span < 0) {
        // caret past the very end (native END key): the scroll field's fifth
        // cell is already over the 4-character limit, so typing there is ignored
        int ss = CmdRow.scrollStart(cols);
        if (off == docLen && docLen == ss + CmdRow.SCROLL_W) return;
        violate(); return;
      }
    } else {
      return; // pure no-op
    }
    if (span < 0) { violate(); return; } // defensive, unreachable
    int end = spanEnd(span);
    String cur = fb.getDocument().getText(span, end - span);
    int rel = Math.max(0, Math.min(cur.length(), off - span));
    int cut = Math.max(0, Math.min(cur.length() - rel, len));
    // Insert/Replace like the data area: in overwrite mode the typed
    // characters take the place of the cells under the caret, in insert mode
    // the rest of the span shifts right (the tail is truncated by fit()).
    if (len == 0 && !ins.isEmpty() && !insertMode.getAsBoolean())
      cut = Math.max(0, Math.min(cur.length() - rel, ins.length()));
    String next = fit(cur.substring(0, rel) + ins + cur.substring(rel + cut), end - span);
    // the scroll value accepts at most 4 characters (PAGE/HALF/DATA are the
    // longest values); the fifth cell of the field stays blank
    if (span == CmdRow.scrollStart(cols) && next.length() > CmdRow.SCROLL_MAX)
      next = fit(next.substring(0, CmdRow.SCROLL_MAX), end - span);
    fb.replace(span, end - span, next, a); // whole span: total length constant
    placeCaret(Math.min(off + ins.length(), end)); // typing advances one cell, backspace stays
  }

  /** Caret right after the edited chars (null-safe for headless use). */
  private void placeCaret(int dot) {
    if (component == null) return;
    int len = component.getDocument().getLength();
    component.setCaretPosition(Math.max(0, Math.min(len, dot)));
  }
}
