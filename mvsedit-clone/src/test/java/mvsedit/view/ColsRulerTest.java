package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure COLS ruler glyph rules (headless). */
public class ColsRulerTest {
  @Test public void ruleUnitsDigit() {
    assertEquals('-', ColsRuler.at(1));
    assertEquals('-', ColsRuler.at(4));
    assertEquals('+', ColsRuler.at(5));   // units 5 -> '+'
    assertEquals('-', ColsRuler.at(6));
    assertEquals('1', ColsRuler.at(10));  // units 0 -> tens digit
    assertEquals('+', ColsRuler.at(15));
    assertEquals('2', ColsRuler.at(20));
    assertEquals('7', ColsRuler.at(70));
    assertEquals('-', ColsRuler.at(72));
    assertEquals('+', ColsRuler.at(75));
    assertEquals('0', ColsRuler.at(100)); // tens digit of 100 is 0
    assertEquals('1', ColsRuler.at(110));
  }

  @Test public void textMatchesScreenshot() {
    // =COLS> ----+----1----+----2----+----3----+----4----+----5----+----6----+----7--
    String r = ColsRuler.text(0, 72);
    assertEquals("----+----1----+----2----+----3----+----4----+----5----+----6----+----7--", r);
    assertEquals(72, r.length());
  }

  @Test public void textScrollsHorizontally() {
    // window starting at absolute column 10 -> first glyph is the '1' of column 10
    String s = ColsRuler.text(9, 10);
    assertEquals('1', s.charAt(0));
    assertEquals(10, s.length());
    // column 11..14 dashes, column 15 '+'
    assertEquals('+', s.charAt(5));
  }
}
