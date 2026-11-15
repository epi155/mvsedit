package mvsedit.control;

import java.util.ArrayList;
import java.util.List;

/**
 * Command-line history for RETRIEVE / F12. Executed commands are appended and
 * the retrieve cursor is parked past the end; each back-step surfaces an older
 * command without consuming it. In-memory, per window. Headless-testable.
 */
public final class CommandHistory {
  public static final int DEFAULT_LIMIT = 50;

  private final List<String> items = new ArrayList<>();
  private final int limit;
  private int cursor; // 0..items.size(); items.size() = "past the end" (nothing retrieved)

  public CommandHistory() { this(DEFAULT_LIMIT); }

  public CommandHistory(int limit) {
    this.limit = Math.max(1, limit);
    this.cursor = 0;
  }

  /** Record an executed command (blank ignored); moves the cursor back past the end. */
  public void add(String cmd) {
    String c = cmd == null ? "" : cmd.trim();
    if (c.isEmpty()) { cursor = items.size(); return; }
    items.add(c);
    while (items.size() > limit) items.remove(0);
    cursor = items.size();
  }

  public boolean isEmpty() { return items.isEmpty(); }
  public int size() { return items.size(); }
  public boolean atOldest() { return !items.isEmpty() && cursor == 0; }
  /** Command under the cursor, or null when the cursor is past the end / empty. */
  public String current() { return cursor >= 0 && cursor < items.size() ? items.get(cursor) : null; }

  /** Step one command back; a no-op at the oldest. @return current under the cursor. */
  public String previous() {
    if (cursor > 0) cursor--;
    return current();
  }

  /** Step up to {@code n} commands back (clamped at the oldest). @return current under the cursor. */
  public String back(int n) {
    if (n <= 0) n = 1;
    cursor = Math.max(0, cursor - n);
    return current();
  }

  /** Park the cursor past the end (next retrieve starts from the newest again). */
  public void reset() { cursor = items.size(); }
}
