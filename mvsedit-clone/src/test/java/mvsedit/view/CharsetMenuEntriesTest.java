package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Voci del sotto-menu Charset Hex: quelle scelte col Select... piu' l'eventuale
 * charset di apertura ({@code --charset}) che nella lista non c'e'. Quella voce
 * in piu' non viene mai salvata e non deve duplicare una voce gia' presente.
 */
public class CharsetMenuEntriesTest {
  @Test public void theSavedListIsLeftAloneWithoutAnOpeningCharset() {
    List<String> saved = Arrays.asList("ISO-8859-1", "IBM037");
    assertEquals(saved, EditFrame.charsetMenuNames(saved, null));
    assertEquals(saved, EditFrame.charsetMenuNames(saved, ""));
  }

  @Test public void theOpeningCharsetIsAppendedWhenItIsNotInTheList() {
    assertEquals(Arrays.asList("ISO-8859-1", "IBM037", "IBM1047"),
        EditFrame.charsetMenuNames(Arrays.asList("ISO-8859-1", "IBM037"), "IBM1047"));
  }

  @Test public void anOpeningCharsetAlreadyInTheListIsNotDuplicated() {
    List<String> saved = Arrays.asList("ISO-8859-1", "IBM037");
    assertEquals(saved, EditFrame.charsetMenuNames(saved, "IBM037"));
  }

  @Test public void theDuplicateCheckIgnoresTheCase() {
    List<String> saved = Arrays.asList("ISO-8859-1", "IBM037");
    assertEquals(saved, EditFrame.charsetMenuNames(saved, "ibm037"));
  }

  @Test public void anEmptySavedListStillShowsTheOpeningCharset() {
    assertEquals(Arrays.asList("IBM280"), EditFrame.charsetMenuNames(List.of(), "IBM280"));
    assertEquals(Arrays.asList("IBM280"), EditFrame.charsetMenuNames(null, "IBM280"));
  }
}
