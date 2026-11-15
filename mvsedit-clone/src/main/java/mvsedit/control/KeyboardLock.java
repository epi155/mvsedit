package mvsedit.control;

/** 3270 keyboard lock: writing on a protected cell inhibits input until Reset (Esc). */
public class KeyboardLock {
  private boolean locked = false;
  private String reason = "";

  public boolean isLocked() { return locked; }
  public String getReason() { return reason; }

  public void lock(String reason) { this.locked = true; this.reason = reason == null ? "" : reason; }

  /** @return true if a lock was actually cleared */
  public boolean reset() {
    if (!locked) return false;
    locked = false; reason = "";
    return true;
  }
}
