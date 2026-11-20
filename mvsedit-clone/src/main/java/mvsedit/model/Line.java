package mvsedit.model;

/** Single editable line: the text is kept as typed, up to the record width
 *  (LRECL) of the buffer it belongs to. */
public class Line implements Cloneable {
  private String text;
  private boolean excluded;
  private boolean changed;
  private String label; // without dot, uppercase, null if none
  private boolean rulerAbove; // virtual =COLS> ruler shown above this line (display only)
  private boolean bndsAbove;  // virtual =BNDS> boundary line shown above this line (display only)
  private boolean tabsAbove;  // virtual =TABS> tab-definition line shown above this line (display only)
  private boolean maskAbove;  // virtual =MASK> mask line shown above this line (display only)
  private boolean hex;        // HX/HXX: line shown as two hexadecimal rows (display only)
  private String changeFlag; // "==CHG>"/"==ERR>" shown in the line-command field, session only
  private boolean pendingInsert; // I/In: the line waits for Enter ('''''' in the prefix)
  private boolean pendingMulti;  // part of an I[n] batch (n > 1): Enter finalizes the whole batch
  private boolean textEntry;     // TE: row of the text entry area (flowed on Enter, session only)

  public Line(String text) {
    this.text = text == null ? "" : text;
    this.excluded = false;
    this.changed = false;
  }
  public String getText() { return text; }
  public void setText(String t) { this.text = t == null ? "" : t; this.changed = true; }
  public void setTextSilent(String t) { this.text = t == null ? "" : t; }
  public boolean isExcluded() { return excluded; }
  public void setExcluded(boolean e) { this.excluded = e; }
  public boolean isChanged() { return changed; }
  public void markSaved() { this.changed = false; }
  public String getLabel() { return label; }
  public void setLabel(String l) { this.label = (l == null || l.isEmpty()) ? null : l.toUpperCase(); }
  public boolean isRulerAbove() { return rulerAbove; }
  public void setRulerAbove(boolean r) { this.rulerAbove = r; }
  /** BOUNDS line command: the virtual =BNDS> boundary definition line is shown
   *  above this line (display only, never part of the file). */
  public boolean isBndsAbove() { return bndsAbove; }
  public void setBndsAbove(boolean b) { this.bndsAbove = b; }
  /** TABS line command: the virtual =TABS> tab-definition line is shown above
   *  this line (display only, never part of the file). */
  public boolean isTabsAbove() { return tabsAbove; }
  public void setTabsAbove(boolean t) { this.tabsAbove = t; }
  /** MASK line command: the virtual =MASK> mask line is shown above this line
   *  (display only, never part of the file). */
  public boolean isMaskAbove() { return maskAbove; }
  public void setMaskAbove(boolean m) { this.maskAbove = m; }
  /** HX/HXX: the record is shown with two extra hexadecimal rows. Display only:
   *  it is never part of the file, never dirties the buffer, never survives a
   *  save (HEX OFF clears it). */
  public boolean isHex() { return hex; }
  public void setHex(boolean h) { this.hex = h; }
  /** Session-only status flag shown in the line-command field (==CHG>/==ERR>);
   *  never persisted and never part of the file. RESET clears it. */
  public String getChangeFlag() { return changeFlag; }
  public void setChangeFlag(String f) { this.changeFlag = f; }
  /** Session-only: line inserted by I/In, still waiting for the Enter that
   *  commits it (six apostrophes in the line-command field). */
  public boolean isPendingInsert() { return pendingInsert; }
  public void setPendingInsert(boolean p) {
    if (pendingInsert == p) return;
    pendingInsert = p;
    PENDING_EPOCH.incrementAndGet();
  }
  /** Session-only: TE text entry area. The rows are one continuous logical line
   *  (typing wraps at the right bound); Enter flows the paragraphs into real
   *  lines inside the current BOUNDS and closes the area. */
  public boolean isTextEntry() { return textEntry; }
  public void setTextEntry(boolean t) { this.textEntry = t; }

  /** Session-only: a pending line from a batch (I[n] with n &gt; 1, or the blank
   *  rows of a TS text split). Enter finalizes the whole batch (empty rows
   *  removed, filled rows numbered) instead of opening another pending line. */
  public boolean isPendingMulti() { return pendingMulti; }
  public void setPendingMulti(boolean p) {
    if (pendingMulti == p) return;
    pendingMulti = p;
    PENDING_EPOCH.incrementAndGet();
  }

  /**
   * Bumped whenever a pending-insert flag changes: the display numbers of the
   * lines below it change too, and the view caches them (counting them row by
   * row was O(file) at every repaint).
   */
  private static final java.util.concurrent.atomic.AtomicLong PENDING_EPOCH =
      new java.util.concurrent.atomic.AtomicLong();
  /** The current pending-insert epoch (the view compares it with its cache). */
  public static long pendingEpoch() { return PENDING_EPOCH.get(); }
  /** Bump the pending-insert epoch (a store that keeps the flags off the Line). */
  public static void bumpPendingEpoch() { PENDING_EPOCH.incrementAndGet(); }

  @Override public Line clone() {
    Line c = new Line(text);
    c.excluded = excluded; c.changed = changed; c.label = label; c.rulerAbove = rulerAbove;
    c.bndsAbove = bndsAbove;
    c.tabsAbove = tabsAbove;
    c.maskAbove = maskAbove;
    c.hex = hex;
    c.changeFlag = changeFlag;
    c.pendingInsert = pendingInsert;
    c.pendingMulti = pendingMulti;
    c.textEntry = textEntry;
    return c;
  }
  @Override public String toString() { return text; }
}
