package mvsedit.prefix;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class TextSplitTest {

  @Test public void splitsAtTheColumn() {
    TextSplit.Split s = TextSplit.split("* crea lista giacenza_magazzino", 13);
    assertEquals("* crea lista ", s.head);
    assertEquals("giacenza_magazzino", s.tail);
  }

  @Test public void columnZeroMovesTheWholeLine() {
    TextSplit.Split s = TextSplit.split(" riga intera", 0);
    assertEquals("", s.head);
    assertEquals(" riga intera", s.tail);
  }

  @Test public void aNegativeColumnIsClampedToZero() {
    TextSplit.Split s = TextSplit.split("abc", -7);
    assertEquals("", s.head);
    assertEquals("abc", s.tail);
  }

  @Test public void aColumnAtTheEndLeavesAnEmptyTail() {
    TextSplit.Split s = TextSplit.split("abc", 3);
    assertEquals("abc", s.head);
    assertEquals("", s.tail);
  }

  @Test public void aColumnPastTheEndIsClamped() {
    TextSplit.Split s = TextSplit.split("abc", 999);
    assertEquals("abc", s.head);
    assertEquals("", s.tail);
  }

  @Test public void aNullTextIsBlank() {
    TextSplit.Split s = TextSplit.split(null, 5);
    assertEquals("", s.head);
    assertEquals("", s.tail);
  }

  @Test public void trailingBlanksStayInTheTail() {
    TextSplit.Split s = TextSplit.split("ab   cd   ", 2);
    assertEquals("ab", s.head);
    assertEquals("   cd   ", s.tail);
  }
}
