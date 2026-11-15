package mvsedit.prefix;

import java.util.Map;

/**
 * ISPF MOVE/COPY pending mode. While a C/CC/M/MM source (or one of its
 * A/B/O/OO destinations) is still waiting for its partner mark, FIND and
 * LOCATE keep working but CHANGE may not change data until the copy/move
 * completes (ISPF manual, "M-Move Lines": "While in MOVE/COPY pending mode,
 * you can issue FIND and LOCATE primary commands, but you cannot use a CHANGE
 * command to change data until after the copy completes.").
 *
 * <p>The check reads the prefix marks that survived the last Enter, so it is
 * pure and headless-testable.
 */
public final class PendingCopyMove {
  /** Message shown when CHANGE is refused during a pending move/copy. */
  public static final String MESSAGE = "CHANGE not allowed while MOVE/COPY pending";

  private PendingCopyMove() {}

  public static boolean blocksChange(Map<Integer, String> marks) {
    if (marks == null || marks.isEmpty()) return false;
    for (String raw : marks.values()) {
      PrefixParser.Parsed p = PrefixParser.parse(raw);
      if (!p.valid) continue;
      switch (p.op) {
        case "C": case "CC": case "M": case "MM":
        case "A": case "B": case "O": case "OO":
          return true;
        default:
          break;
      }
    }
    return false;
  }
}
