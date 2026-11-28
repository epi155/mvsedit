package mvsedit.scroll;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The wheel amount: three data rows per notch, signed, clamped. */
public class WheelScrollTest {
  @Test public void threeRowsPerNotch() {
    assertEquals(3, WheelScroll.rows(1));
    assertEquals(-3, WheelScroll.rows(-1));
    assertEquals(6, WheelScroll.rows(2));
    assertEquals(-9, WheelScroll.rows(-3));
  }

  @Test public void aStillWheelDoesNotScroll() {
    assertEquals(0, WheelScroll.rows(0));
  }

  @Test public void aHugeRotationIsClamped() {
    assertEquals(WheelScroll.MAX_ROWS, WheelScroll.rows(1000));
    assertEquals(-WheelScroll.MAX_ROWS, WheelScroll.rows(-1000));
    assertEquals(-WheelScroll.MAX_ROWS, WheelScroll.rows(Integer.MIN_VALUE));
    assertEquals(WheelScroll.MAX_ROWS, WheelScroll.rows(Integer.MAX_VALUE));
  }

  @Test public void theStepIsExplicitAndPositive() {
    assertEquals(5, WheelScroll.rows(1, 5, 100));
    assertEquals(-10, WheelScroll.rows(-2, 5, 100));
    assertEquals(1, WheelScroll.rows(1, 0, 100), "a zero step still moves one row");
    assertEquals(7, WheelScroll.rows(9, 3, 7), "the bound is never below one notch");
  }
}
