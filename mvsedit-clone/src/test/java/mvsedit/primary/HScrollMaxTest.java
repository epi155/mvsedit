package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** LEFT MAX / RIGHT MAX: the horizontal extremes of the record. */
public class HScrollMaxTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    b.setLrecl(100);
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void rightMaxGoesToTheLastColumnOfTheRecord() {
    Buffer b = buf("a", "bb");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "RIGHT MAX", 20, 20);
    assertEquals(100 - 20, b.getLeftCol()); // the last record column at the right edge
    assertTrue(e.exec(b, "COLS", 20, 20).message.contains("00081 00100"));
  }

  @Test public void leftMaxGoesToTheFirstColumn() {
    Buffer b = buf("a", "bb");
    b.setLeftCol(40);
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "LEFT MAX", 20, 20);
    assertEquals(0, b.getLeftCol());
    assertTrue(e.exec(b, "COLS", 20, 20).message.contains("00001"));
  }

  @Test public void maxIsAcceptedAsScrollAmount() {
    Buffer b = buf("a");
    PrimaryEngine e = new PrimaryEngine();
    assertTrue(e.exec(b, "RIGHT MAX", 20, 20).ok);
    assertTrue(e.exec(b, "LEFT MAX", 20, 20).ok);
    assertTrue(e.exec(b, "UP MAX", 20, 20).ok);
    assertTrue(e.exec(b, "DOWN MAX", 20, 20).ok);
  }
}
