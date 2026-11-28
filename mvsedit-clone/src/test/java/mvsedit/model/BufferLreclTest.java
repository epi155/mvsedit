package mvsedit.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The record width (LRECL): the maximum number of characters per line. On a
 *  mainframe it is a file attribute; here it is scanned when the file is
 *  opened and can be changed by hand. */
public class BufferLreclTest {
  @Test public void defaultIsEighty() {
    assertEquals(80, new Buffer().getLrecl());
    assertEquals(80, new Buffer().dataWidth());
  }

  @Test public void setIsClampedToOne() {
    Buffer b = new Buffer();
    b.setLrecl(0);
    assertEquals(1, b.getLrecl());
    b.setLrecl(-5);
    assertEquals(1, b.getLrecl());
    b.setLrecl(120);
    assertEquals(120, b.getLrecl());
  }

  /** La larghezza record e' un int: nessun limite piu' stretto (niente 99999). */
  @Test public void noUpperLimitBeyondTheIntRange() {
    Buffer b = new Buffer();
    b.setLrecl(1_000_000);
    assertEquals(1_000_000, b.getLrecl());
    b.setLrecl(Integer.MAX_VALUE);
    assertEquals(Integer.MAX_VALUE, b.getLrecl());
  }

  @Test public void scanFindsTheLongestLine() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("abc"));
    b.getLines().add(new Line("abcdefghij"));
    b.getLines().add(new Line("ab"));
    assertEquals(10, b.scanLrecl());
    assertEquals(10, b.getLrecl());
  }

  @Test public void scanOfAnEmptyBufferIsOne() {
    assertEquals(1, new Buffer().scanLrecl());
  }
}
