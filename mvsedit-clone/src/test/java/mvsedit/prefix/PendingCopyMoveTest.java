package mvsedit.prefix;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ISPF MOVE/COPY pending mode: CHANGE is refused until the copy/move completes. */
public class PendingCopyMoveTest {

  private Map<Integer,String> marks(Object... kv) {
    Map<Integer,String> m = new HashMap<>();
    for (int i = 0; i < kv.length; i += 2) m.put((Integer) kv[i], (String) kv[i + 1]);
    return m;
  }

  @Test public void moveAndCopyMarksBlockChange() {
    for (String op : new String[] {"C", "C3", "CC", "M", "M2", "MM"}) {
      assertTrue(PendingCopyMove.blocksChange(marks(1, op)), op);
    }
  }

  @Test public void destinationsWaitingForTheirSourceBlockChange() {
    for (String op : new String[] {"A", "A2", "B", "O", "O3", "OO"}) {
      assertTrue(PendingCopyMove.blocksChange(marks(1, op)), op);
    }
  }

  @Test public void unrelatedPendingMarksLetChangeRun() {
    assertFalse(PendingCopyMove.blocksChange(marks(1, "RR")));
    assertFalse(PendingCopyMove.blocksChange(marks(1, "SS")));
    assertFalse(PendingCopyMove.blocksChange(marks(1, "<<")));
    assertFalse(PendingCopyMove.blocksChange(marks(1, "HXX")));
    assertFalse(PendingCopyMove.blocksChange(marks(1, "D")));
    assertFalse(PendingCopyMove.blocksChange(marks(1, "not a command")));
  }

  @Test public void noPendingMarksMeansNoBlock() {
    assertFalse(PendingCopyMove.blocksChange(null));
    assertFalse(PendingCopyMove.blocksChange(new HashMap<>()));
  }
}
