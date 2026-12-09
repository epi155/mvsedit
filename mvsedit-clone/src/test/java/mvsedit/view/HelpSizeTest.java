package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/** The help panel is one fixed width for every page; long pages scroll. */
public class HelpSizeTest {
  private static final Locale EN = Locale.ENGLISH;
  private static final Locale IT = Locale.ITALIAN;

  @Test public void countsTheLines() {
    assertEquals(1, HelpSize.lines(null));
    assertEquals(1, HelpSize.lines(""));
    assertEquals(1, HelpSize.lines("one line"));
    assertEquals(3, HelpSize.lines("a\nb\nc"));
    assertEquals(3, HelpSize.lines("a\nb\n")); // the trailing empty line is a row
  }

  @Test public void rowsAreCappedAtTheVisibleHeight() {
    assertEquals(7, HelpSize.rows("1\n2\n3\n4\n5\n6\n7"));
    assertEquals(HelpSize.MAX_ROWS, HelpSize.rows("x\n".repeat(HelpSize.MAX_ROWS + 1)));
    assertFalse(HelpSize.scrolls("1\n2\n3"));
    assertTrue(HelpSize.scrolls("x\n".repeat(HelpSize.MAX_ROWS + 1)));
  }

  @Test public void widthFollowsThePageUpToTheMaximum() {
    assertEquals(HelpSize.widest("abcde\nab") + 2, HelpSize.columns("abcde\nab"));
    assertEquals(HelpSize.COLUMNS, HelpSize.columns("x".repeat(HelpSize.COLUMNS)));
    assertEquals(2, HelpSize.columns(null));
    // a short page is narrower than a long one
    assertTrue(HelpSize.columns("short") < HelpSize.columns("x".repeat(60)));
  }

  @Test public void widestLineAndFit() {
    assertEquals(0, HelpSize.widest(null));
    assertEquals(6, HelpSize.widest("abcde\nab\n\nabcdef"));
    assertEquals(HelpSize.COLUMNS, HelpSize.widest("x".repeat(HelpSize.COLUMNS)));
    assertTrue(HelpSize.fits("x".repeat(HelpSize.COLUMNS)));
    assertFalse(HelpSize.fits("x".repeat(HelpSize.COLUMNS + 1)));
  }

  /** No help page is wider than the panel: they share the same window width. */
  @Test public void everyPageFitsThePanel() {
    for (Locale locale : new Locale[] { EN, IT })
      for (String body : new String[] {
          HelpText.body(locale), HelpText.prefixBody(locale), HelpText.primaryBody(locale),
          HelpText.extensionsBody(locale), HelpText.aboutBody(locale, "1.0.0-B2-SNAPSHOT") })
        assertTrue(HelpSize.fits(body), () -> "riga troppo larga: " + HelpSize.widest(body));
  }

  /** The extensions page is the long one: it scrolls instead of growing. */
  @Test public void theExtensionsPageScrolls() {
    for (Locale locale : new Locale[] { EN, IT }) {
      String body = HelpText.extensionsBody(locale);
      assertTrue(HelpSize.scrolls(body));
      assertEquals(HelpSize.MAX_ROWS, HelpSize.rows(body));
    }
  }

  /** A short page (About) stays narrow instead of filling the maximum width. */
  @Test public void aShortPageStaysNarrow() {
    for (Locale locale : new Locale[] { EN, IT }) {
      int about = HelpSize.columns(HelpText.aboutBody(locale, "1.0.0"));
      int primary = HelpSize.columns(HelpText.primaryBody(locale));
      assertTrue(about < HelpSize.COLUMNS, "about " + about);
      assertTrue(about < primary, "about " + about + " primary " + primary);
    }
  }
}
