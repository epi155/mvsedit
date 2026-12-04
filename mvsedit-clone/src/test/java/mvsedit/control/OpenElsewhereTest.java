package mvsedit.control;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

public class OpenElsewhereTest {
  @Test public void theTextIsLocalized() {
    assertEquals("File already open", OpenElsewhere.title(Locale.ENGLISH));
    assertEquals("File già aperto", OpenElsewhere.title(Locale.ITALIAN));
    assertTrue(OpenElsewhere.message("notes.txt", Locale.ENGLISH).contains("notes.txt"));
    assertTrue(OpenElsewhere.message("notes.txt", Locale.ITALIAN).contains("notes.txt"));
  }

  @Test public void theMessageNamesTheFileAndWarnsAboutOverwriting() {
    String en = OpenElsewhere.message("a.cbl", Locale.ENGLISH);
    assertTrue(en.contains("another window"), en);
    assertTrue(en.contains("overwrite"), en);
    String it = OpenElsewhere.message("a.cbl", Locale.ITALIAN);
    assertTrue(it.contains("un'altra finestra"), it); // apostrofo raddoppiato nel pattern
  }

  @Test public void anEmptyNameBecomesNoname() {
    assertTrue(OpenElsewhere.message("", Locale.ENGLISH).contains("noname"));
    assertTrue(OpenElsewhere.message(null, Locale.ENGLISH).contains("noname"));
  }

  @Test public void theFirstButtonProceedsAndAnythingElseCancels() {
    assertTrue(OpenElsewhere.proceed(0));
    assertFalse(OpenElsewhere.proceed(1));
    assertFalse(OpenElsewhere.proceed(-1));
    assertEquals(2, OpenElsewhere.labels(Locale.ENGLISH).length);
    assertEquals("Open Anyway", OpenElsewhere.labels(Locale.ENGLISH)[0]);
    assertEquals("Apri comunque", OpenElsewhere.labels(Locale.ITALIAN)[0]);
  }
}
