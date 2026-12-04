package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Limite del corpo del diff: il {@link javax.swing.JTextArea} non deve
 *  materializzare tre copie di un diff enorme. Puro, headless. */
public class DiffWindowCapTest {
  @Test public void aBodyThatFitsIsReturnedAsIs() {
    List<String> body = List.of("--- a", "+++ b", "@@ -1,1 +1,1 @@");
    assertSame(body, DiffWindow.cap(body, 10, 1000, "note"));
  }

  @Test public void tooManyLinesAreCutToThePrefix() {
    List<String> body = List.of("a", "b", "c", "d");
    assertEquals(List.of("a", "b", "note"), DiffWindow.cap(body, 2, 1000, "note"));
  }

  @Test public void theCharacterBudgetCountsTheNewlines() {
    List<String> body = List.of("abc", "de", "f");
    // "abc" = 3, "de" = 3 con il separatore, la terza riga supera 6
    assertEquals(List.of("abc", "de"), DiffWindow.cap(body, 100, 6, null));
  }

  @Test public void noNoteLineWhenTheNoteIsMissing() {
    assertEquals(List.of("a"), DiffWindow.cap(List.of("a", "b"), 1, 100, null));
    assertEquals(List.of("a"), DiffWindow.cap(List.of("a", "b"), 1, 100, ""));
  }

  @Test public void aNullBodyIsEmpty() {
    assertEquals(List.of(), DiffWindow.cap(null, 10, 10, "note"));
  }

  @Test public void zeroLimitsKeepOnlyTheNote() {
    assertEquals(List.of("note"), DiffWindow.cap(List.of("a"), 0, 100, "note"));
  }
}
