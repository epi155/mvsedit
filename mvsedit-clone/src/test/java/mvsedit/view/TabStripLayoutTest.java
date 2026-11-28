package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Disposizione dello strip: tab accodati senza riserva quando ci stanno tutti,
 * {@code +} ancorato al bordo destro in overflow, tab sul confine tagliato a
 * meta' e scroll che porta il tab attivo in vista senza finire sotto il
 * {@code +}.
 */
public class TabStripLayoutTest {
  private static final int PLUS = 20;

  @Test public void whenAllTheTabsFitThePlusFollowsTheLastOne() {
    int[] w = { 100, 100, 100 };
    TabStripLayout.Layout l = TabStripLayout.compute(w, 400, PLUS, 0);
    assertFalse(l.overflow);
    assertEquals(400, l.tabsWidth);
    assertEquals(300, l.totalWidth);
    assertEquals(0, l.offset);
    assertEquals(300, l.plusX, "il + sta subito dopo l'ultimo tab, non al bordo");
    assertEquals(PLUS, l.plusWidth);
    assertEquals(3, l.visible.size());
    assertEquals(0, l.visible.get(0).x);
    assertEquals(100, l.visible.get(1).x);
    assertEquals(200, l.visible.get(2).x);
  }

  @Test public void anExactFitIsStillNotOverflow() {
    int[] w = { 190, 190 }; // 380 + 20 = 400: ci sta esattamente
    TabStripLayout.Layout l = TabStripLayout.compute(w, 400, PLUS, 0);
    assertFalse(l.overflow);
    assertEquals(380, l.plusX);
  }

  @Test public void oneCellOverBecomesOverflowAndPinsThePlusRight() {
    int[] w = { 190, 190, 1 };
    TabStripLayout.Layout l = TabStripLayout.compute(w, 400, PLUS, 0);
    assertTrue(l.overflow);
    assertEquals(380, l.tabsWidth, "zona utile ridotta della cella +");
    assertEquals(380, l.plusX, "in overflow il + resta al bordo destro visibile");
  }

  @Test public void theTabOnTheBorderIsClippedInHalf() {
    int[] w = { 300, 300 };
    TabStripLayout.Layout l = TabStripLayout.compute(w, 400, PLUS, 0);
    assertTrue(l.overflow);
    assertEquals(2, l.visible.size());
    TabStripLayout.Slot first = l.visible.get(0);
    TabStripLayout.Slot second = l.visible.get(1);
    assertEquals(0, first.x);
    assertEquals(300, first.width, "il primo tab si vede tutto");
    assertEquals(300, second.x);
    assertEquals(80, second.width, "il secondo e' tagliato dalla cella +");
    assertEquals(l.tabsWidth, second.x + second.width);
  }

  @Test public void theOffsetIsClampedToTheContent() {
    int[] w = { 150, 150, 150, 150, 150 }; // 750
    assertEquals(370, TabStripLayout.maxOffset(w, 400, PLUS)); // 750 - 380
    assertEquals(370, TabStripLayout.compute(w, 400, PLUS, 999).offset);
    assertEquals(0, TabStripLayout.compute(w, 400, PLUS, -5).offset);
    assertFalse(TabStripLayout.compute(new int[] { 10 }, 400, PLUS, 50).offset > 0);
  }

  @Test public void revealMovesOnlyWhenTheActiveTabIsOutOfView() {
    int[] w = { 100, 100, 100, 100, 100 }; // 500, viewport 400, + 20 -> zona 380
    assertEquals(0, TabStripLayout.offsetToReveal(w, 400, PLUS, 0, 0));
    assertEquals(0, TabStripLayout.offsetToReveal(w, 400, PLUS, 0, 2)); // 200..300 dentro 0..380
    assertEquals(20, TabStripLayout.offsetToReveal(w, 400, PLUS, 0, 3)); // 300..400 -> scrolla
    assertEquals(0, TabStripLayout.offsetToReveal(w, 400, PLUS, 20, 0), "a sinistra si riallinea");
    assertEquals(20, TabStripLayout.offsetToReveal(w, 400, PLUS, 20, 1), "gia' visibile: non muove");
    assertEquals(120, TabStripLayout.offsetToReveal(w, 400, PLUS, 0, 4)); // ultimo tab in fondo
  }

  @Test public void theActiveTabNeverEndsUnderThePlus() {
    int[] w = { 120, 120, 120, 120, 120, 120 };
    for (int active = 0; active < w.length; active++) {
      int off = TabStripLayout.offsetToReveal(w, 400, PLUS, 0, active);
      TabStripLayout.Layout l = TabStripLayout.compute(w, 400, PLUS, off);
      TabStripLayout.Slot slot = null;
      for (TabStripLayout.Slot s : l.visible) if (s.index == active) slot = s;
      assertNotNull(slot, "il tab attivo " + active + " deve essere visibile");
      assertTrue(slot.x + slot.width <= l.tabsWidth,
          "tab " + active + " sotto il +: " + slot + " zona " + l.tabsWidth);
      assertTrue(slot.width > 0);
    }
  }

  @Test public void noTabsMeansNoOverflow() {
    TabStripLayout.Layout l = TabStripLayout.compute(null, 400, PLUS, 0);
    assertFalse(l.overflow);
    assertEquals(0, l.totalWidth);
    assertEquals(0, l.plusX);
    assertTrue(l.visible.isEmpty());
    assertEquals(0, TabStripLayout.totalWidth(null));
    assertEquals(0, TabStripLayout.totalWidth(new int[0]));
  }

  @Test public void degenerateViewportAndWidthsAreSafe() {
    TabStripLayout.Layout zero = TabStripLayout.compute(new int[] { 100, 100 }, 0, PLUS, 0);
    assertTrue(zero.overflow);
    assertEquals(0, zero.tabsWidth);
    assertEquals(0, zero.plusX);
    assertTrue(zero.visible.isEmpty());

    // larghezze negative (non devono capitare) contano zero
    assertEquals(100, TabStripLayout.totalWidth(new int[] { 100, -50 }));
    TabStripLayout.Layout l = TabStripLayout.compute(new int[] { -10, 100 }, 400, PLUS, 0);
    assertEquals(1, l.visible.size());
    assertEquals(1, l.visible.get(0).index);
    assertEquals(0, l.visible.get(0).x);
  }
}
