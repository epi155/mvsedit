package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.Line;

/**
 * Row flags of the buffer rows, read on demand.
 *
 * <p>The excluded / ruler / hex / bounds flags used to be snapshotted into four
 * whole-buffer {@code boolean[]} on every paint, and on every keystroke in the
 * controller and the scroll engine: on a 100k-line file that was 13 ms and
 * 400 KB of garbage per repaint, for flags that are only read for the rows
 * actually on screen. Reading the flag of the row being painted costs nothing.
 *
 * <p>Implementations must answer {@code false} for a row outside the buffer.
 * Pure and headless-testable.
 */
public interface RowFlags {
  /** True when the row is excluded (X/XX) and collapsed into a placeholder. */
  boolean excluded(int row);
  /** True when the row is preceded by the virtual =COLS&gt; ruler. */
  boolean rulerAbove(int row);
  /** True when the row is shown as three hexadecimal rows (HX/HXX). */
  boolean hex(int row);
  /** True when the row is preceded by the virtual =BNDS&gt; boundary row. */
  boolean bndsAbove(int row);
  /** True when the row is preceded by the virtual =TABS&gt; tab-definition row. */
  default boolean tabsAbove(int row) { return false; }
  /** True when the row is preceded by the virtual =MASK&gt; mask row. */
  default boolean maskAbove(int row) { return false; }

  /**
   * Last row of the excluded run that contains {@code row} ({@code row} itself
   * when it is not excluded or out of range). The default scans row by row; a
   * buffer-backed instance resolves the run in one step: the VIEW keeps the
   * flags in a {@code BitSet}, so a run of 10 million rows costs a few
   * microseconds instead of freezing every paint.
   */
  default int runEnd(int row, int size) {
    if (row < 0 || row >= size || !excluded(row)) return row;
    int k = row;
    while (k + 1 < size && excluded(k + 1)) k++;
    return k;
  }

  /** First row of the excluded run that contains {@code row} (as above). */
  default int runStart(int row, int size) {
    if (row < 0 || row >= size || !excluded(row)) return row;
    int k = row;
    while (k > 0 && excluded(k - 1)) k--;
    return k;
  }

  /** The flags of a buffer, read straight from its lines (no snapshot). */
  static RowFlags of(Buffer b) {
    if (b == null) return NONE;
    return new RowFlags() {
      @Override public boolean excluded(int row) {
        return row >= 0 && row < b.size() && b.isExcluded(row);
      }
      @Override public boolean rulerAbove(int row) {
        return row >= 0 && row < b.size() && b.isRulerAbove(row);
      }
      @Override public boolean hex(int row) {
        return row >= 0 && row < b.size() && b.isHex(row);
      }
      @Override public boolean bndsAbove(int row) {
        return row >= 0 && row < b.size() && b.isBndsAbove(row);
      }
      @Override public boolean tabsAbove(int row) {
        return row >= 0 && row < b.size() && b.isTabsAbove(row);
      }
      @Override public boolean maskAbove(int row) {
        return row >= 0 && row < b.size() && b.isMaskAbove(row);
      }
      @Override public int runEnd(int row, int size) {
        return row < 0 || row >= size || !excluded(row) ? row : b.excludedRunEnd(row);
      }
      @Override public int runStart(int row, int size) {
        return row < 0 || row >= size || !excluded(row) ? row : b.excludedRunStart(row);
      }
    };
  }

  /** The flags of a list of lines (no snapshot: the lines are read on demand). */
  static RowFlags of(java.util.List<Line> lines) {
    if (lines == null) return NONE;
    return new RowFlags() {
      @Override public boolean excluded(int row) {
        Line l = row >= 0 && row < lines.size() ? lines.get(row) : null;
        return l != null && l.isExcluded();
      }
      @Override public boolean rulerAbove(int row) {
        Line l = row >= 0 && row < lines.size() ? lines.get(row) : null;
        return l != null && l.isRulerAbove();
      }
      @Override public boolean hex(int row) {
        Line l = row >= 0 && row < lines.size() ? lines.get(row) : null;
        return l != null && l.isHex();
      }
      @Override public boolean bndsAbove(int row) {
        Line l = row >= 0 && row < lines.size() ? lines.get(row) : null;
        return l != null && l.isBndsAbove();
      }
      @Override public boolean tabsAbove(int row) {
        Line l = row >= 0 && row < lines.size() ? lines.get(row) : null;
        return l != null && l.isTabsAbove();
      }
      @Override public boolean maskAbove(int row) {
        Line l = row >= 0 && row < lines.size() ? lines.get(row) : null;
        return l != null && l.isMaskAbove();
      }
    };
  }

  /**
   * The flags of the old snapshots: the array-based API is kept for the tests
   * and for the callers that still hold a snapshot.
   */
  static RowFlags of(boolean[] excluded, boolean[] rulerAbove, boolean[] hex, boolean[] bndsAbove) {
    return of(excluded, rulerAbove, hex, bndsAbove, null);
  }

  /** Snapshot form with the =TABS&gt; row flags. */
  static RowFlags of(boolean[] excluded, boolean[] rulerAbove, boolean[] hex, boolean[] bndsAbove,
      boolean[] tabsAbove) {
    return of(excluded, rulerAbove, hex, bndsAbove, tabsAbove, null);
  }

  /** Snapshot form with the =TABS&gt; and =MASK&gt; row flags. */
  static RowFlags of(boolean[] excluded, boolean[] rulerAbove, boolean[] hex, boolean[] bndsAbove,
      boolean[] tabsAbove, boolean[] maskAbove) {
    return new RowFlags() {
      @Override public boolean excluded(int row) {
        return excluded != null && row >= 0 && row < excluded.length && excluded[row];
      }
      @Override public boolean rulerAbove(int row) {
        return rulerAbove != null && row >= 0 && row < rulerAbove.length && rulerAbove[row];
      }
      @Override public boolean hex(int row) {
        return hex != null && row >= 0 && row < hex.length && hex[row];
      }
      @Override public boolean bndsAbove(int row) {
        return bndsAbove != null && row >= 0 && row < bndsAbove.length && bndsAbove[row];
      }
      @Override public boolean tabsAbove(int row) {
        return tabsAbove != null && row >= 0 && row < tabsAbove.length && tabsAbove[row];
      }
      @Override public boolean maskAbove(int row) {
        return maskAbove != null && row >= 0 && row < maskAbove.length && maskAbove[row];
      }
    };
  }

  /** No row is flagged (the "highlight off" case). */
  RowFlags NONE = of(null, null, null, null);
}
