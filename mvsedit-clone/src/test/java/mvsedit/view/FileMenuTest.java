package mvsedit.view;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The File menu: the three opening entries come first, {@code Replace...}
 * (this window) before {@code Open...} (a new window).
 */
public class FileMenuTest {
  private List<String> names() {
    return Arrays.asList(EditFrame.fileItemNames());
  }

  @Test public void theThreeOpeningEntriesComeFirst() {
    String[] n = EditFrame.fileItemNames();
    assertEquals("New Window (Ctrl+N)", n[0]);
    assertEquals("Replace...", n[1]);
    assertEquals("Open... (Ctrl+O)", n[2]);
  }

  @Test public void theSeparatorIsAfterTheOpeningEntries() {
    String[] n = EditFrame.fileItemNames();
    assertNull(n[3], "the separator comes after the three opening entries");
    assertEquals("Save (Ctrl+S)", n[4]);
  }

  @Test public void replaceComesBeforeOpen() {
    List<String> n = names();
    assertTrue(n.indexOf("Replace...") < n.indexOf("Open... (Ctrl+O)"));
  }

  @Test public void thereIsNoOpenInNewWindowAnyMore() {
    for (String s : names()) {
      if (s == null) continue;
      assertFalse(s.contains("Open in New Window"), s);
    }
  }

  @Test public void theOtherEntriesAreUnchanged() {
    List<String> n = names();
    for (String s : new String[] { "Save (Ctrl+S)", "Save As...", "End (F3)", "Cancel (Ctrl+W)", "Quit (Ctrl+Q)" })
      assertTrue(n.contains(s), s);
  }

  @Test public void theCancelKeyIsNoLongerF4() {
    for (String s : names()) {
      if (s == null) continue;
      assertFalse(s.contains("F4"), s);
    }
  }

  @Test public void altFOpensTheFileMenu() {
    assertEquals('F', EditFrame.menuBarMnemonic("File"));
    assertEquals('E', EditFrame.menuBarMnemonic("Edit"));
    assertEquals('S', EditFrame.menuBarMnemonic("Settings"));
    assertEquals('L', EditFrame.menuBarMnemonic("Language"));
    assertEquals('H', EditFrame.menuBarMnemonic("Help"));
    // every bar entry has one, and they are all different
    java.util.Set<Character> seen = new java.util.HashSet<>();
    for (String name : EditFrame.menuBarNames()) {
      char c = EditFrame.menuBarMnemonic(name);
      assertTrue(c != 0, name);
      assertTrue(seen.add(c), "duplicate mnemonic '" + c + "'");
    }
  }

  @Test public void everyFileEntryHasItsLetter() {
    char[] m = EditFrame.fileItemMnemonics();
    String[] n = EditFrame.fileItemNames();
    assertEquals(n.length, m.length, "one mnemonic slot per entry");
    assertEquals('N', m[0]); // New Window
    assertEquals('R', m[1]); // Replace...
    assertEquals('O', m[2]); // Open...
    assertEquals(0, m[3]);   // the separator has none
    assertEquals('S', m[4]); // Save
    assertEquals('A', m[5]); // Save As...
    assertEquals('E', m[6]); // End
    assertEquals('C', m[7]); // Cancel
    assertEquals('Q', m[8]); // Quit
  }

  @Test public void theMnemonicLettersAreUnique() {
    char[] m = EditFrame.fileItemMnemonics();
    java.util.Set<Character> seen = new java.util.HashSet<>();
    for (char c : m) {
      if (c == 0) continue;
      assertTrue(seen.add(c), "duplicate mnemonic '" + c + "'");
    }
  }
}
