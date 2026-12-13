package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The File menu: the three opening entries come first, {@code Replace...}
 * (this window) before {@code Open...} (a new window).
 */
public class FileMenuTest {
  private List<String> names() {
    return Arrays.asList(EditFrame.fileItemNames());
  }

  @Test public void theOpeningEntriesComeFirst() {
    String[] n = EditFrame.fileItemNames();
    assertEquals("New Window (Ctrl+N)", n[0]);
    assertEquals("New Tab (Ctrl+T)", n[1]);
    assertEquals("Replace...", n[2]);
    assertEquals("Open... (Ctrl+O)", n[3]);
    assertEquals("Open Recent", n[4]);
    assertEquals("Open Special...", n[5]);
  }

  @Test public void theSeparatorIsAfterTheOpeningEntries() {
    String[] n = EditFrame.fileItemNames();
    assertNull(n[6], "the separator comes after the opening entries");
    assertEquals("Save (Ctrl+S)", n[7]);
  }

  @Test public void openRecentComesRightAfterOpen() {
    List<String> n = names();
    assertEquals(n.indexOf("Open... (Ctrl+O)") + 1, n.indexOf("Open Recent"));
    assertTrue(n.indexOf("Open Recent") < n.indexOf("Open Special..."));
  }

  @Test public void replaceComesBeforeOpen() {
    List<String> n = names();
    assertTrue(n.indexOf("Replace...") < n.indexOf("Open... (Ctrl+O)"));
  }

  @Test public void newTabComesRightAfterNewWindow() {
    List<String> n = names();
    assertEquals(n.indexOf("New Window (Ctrl+N)") + 1, n.indexOf("New Tab (Ctrl+T)"));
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
    assertEquals('T', m[1]); // New Tab
    assertEquals('R', m[2]); // Replace...
    assertEquals('O', m[3]); // Open...
    assertEquals('L', m[4]); // Open Recent
    assertEquals('P', m[5]); // Open Special...
    assertEquals(0, m[6]);   // the separator has none
    assertEquals('S', m[7]); // Save
    assertEquals('A', m[8]); // Save As...
    assertEquals('E', m[9]); // End
    assertEquals('C', m[10]); // Cancel
    assertEquals('Q', m[11]); // Quit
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
