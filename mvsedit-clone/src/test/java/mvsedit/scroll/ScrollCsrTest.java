package mvsedit.scroll;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.model.ScrollMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ScrollCsrTest {
  private Buffer buf(int n) {
    Buffer b = new Buffer();
    for (int i = 0; i < n; i++) b.getLines().add(new Line("L" + i));
    return b;
  }

  @Test public void csrDownPutsCursorLineFirst() {
    Buffer b = buf(100);
    b.setCursorRow(30);
    new ScrollEngine().down(b, ScrollMode.parse("CSR"), 20);
    assertEquals(30, b.getTopLine());
  }

  @Test public void csrUpPutsCursorLineLast() {
    Buffer b = buf(100);
    b.setTopLine(20);
    b.setCursorRow(30); // mid-view: aligns
    new ScrollEngine().up(b, ScrollMode.parse("CSR"), 20);
    assertEquals(11, b.getTopLine()); // 30-20+1
  }

  @Test public void csrUpPastViewIsPage() {
    Buffer b = buf(100);
    b.setCursorRow(30); // below the shown page: edge -> full page up, clamped
    new ScrollEngine().up(b, ScrollMode.parse("CSR"), 20);
    assertEquals(0, b.getTopLine());
  }

  @Test public void csrHorizontalFollowsCursor() {
    Buffer b = buf(10);
    b.setLrecl(200); // wide record: the scroll may follow the cursor
    b.setCursorCol(40);
    new ScrollEngine().right(b, ScrollMode.parse("CSR"), 72);
    assertEquals(40, b.getLeftCol());
    new ScrollEngine().left(b, ScrollMode.parse("CSR"), 20);
    assertEquals(21, b.getLeftCol()); // 40-20+1
  }

  @Test public void horizontalScrollStopsAtTheRecordWidth() {
    Buffer b = buf(10);
    b.setLrecl(80); // the record width is the right limit of the scroll
    ScrollEngine s = new ScrollEngine();
    s.right(b, ScrollMode.parse("PAGE"), 20);
    assertEquals(20, b.getLeftCol());
    s.right(b, ScrollMode.parse("PAGE"), 20);
    s.right(b, ScrollMode.parse("PAGE"), 20);
    assertEquals(60, b.getLeftCol()); // 80 - 20 visible columns
    s.right(b, ScrollMode.parse("PAGE"), 20);
    assertEquals(60, b.getLeftCol()); // already at the limit
    s.left(b, ScrollMode.parse("MAX"), 20);
    assertEquals(0, b.getLeftCol());
  }

  @Test public void csrHorizontalEdgeIsPage() {
    Buffer b = buf(10);
    ScrollEngine s = new ScrollEngine();
    ScrollMode csr = ScrollMode.parse("CSR");
    b.setLeftCol(20);
    b.setCursorCol(39); // last visible of width 20 -> PAGE left
    assertTrue(ScrollEngine.csrAtEdgeH(39, 20, 20, true));
    s.left(b, csr, 20);
    assertEquals(0, b.getLeftCol());
    b.setLeftCol(39);
    b.setCursorCol(39); // first visible -> PAGE right
    assertTrue(ScrollEngine.csrAtEdgeH(39, 39, 20, false));
    s.right(b, csr, 20);
    assertEquals(59, b.getLeftCol());
    // mid-view aligns, predicate false
    b.setLeftCol(10);
    b.setCursorCol(15);
    assertFalse(ScrollEngine.csrAtEdgeH(15, 10, 20, true));
    assertFalse(ScrollEngine.csrAtEdgeH(15, 10, 20, false));
    s.left(b, csr, 20);
    assertEquals(0, b.getLeftCol()); // 15-20+1 clamped
  }
  @Test public void aliases() {
    assertEquals(ScrollMode.Kind.CSR, ScrollMode.parse("CURSOR").getKind());
    assertEquals(ScrollMode.Kind.CSR, ScrollMode.parse("CRS").getKind());
    assertEquals(ScrollMode.Kind.CSR, ScrollMode.parse("CSR").getKind());
    assertEquals(ScrollMode.Kind.PAGE, ScrollMode.parse("PAGE").getKind());
    assertEquals(ScrollMode.Kind.HALF, ScrollMode.parse("HALF").getKind());
  }
}
