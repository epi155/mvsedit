package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Edit menu: undo/redo, then the rectangular clipboard, each entry with its
 * mnemonic letter (Alt+E opens the menu, then the letter picks the entry).
 */
public class EditMenuTest {
  @Test public void theEntriesKeepTheirOrder() {
    List<String> n = Arrays.asList(EditFrame.editItemNames());
    assertTrue(n.indexOf("Undo (Ctrl+Z)") < n.indexOf("Redo (Ctrl+Shift+Z)"));
    assertTrue(n.indexOf("Cut (Ctrl+X)") < n.indexOf("Copy (Ctrl+C)"));
    assertTrue(n.indexOf("Copy (Ctrl+C)") < n.indexOf("Paste (Ctrl+V)"));
    assertTrue(n.indexOf("Paste (Ctrl+V)") < n.indexOf("Select All (Ctrl+A)"));
  }

  @Test public void theSeparatorIsBetweenRedoAndCut() {
    String[] n = EditFrame.editItemNames();
    assertNull(n[2], "the separator comes after Redo");
    assertEquals("Cut (Ctrl+X)", n[3]);
  }

  @Test public void thereIsASeparatorBeforeSelectAll() {
    String[] n = EditFrame.editItemNames();
    assertNull(n[6], "a separator before Select All");
    assertEquals("Select All (Ctrl+A)", n[7]);
  }

  @Test public void altEOpensTheEditMenu() {
    assertEquals('E', EditFrame.menuBarMnemonic("Edit"));
    assertEquals('F', EditFrame.menuBarMnemonic("File"));
  }

  @Test public void everyEntryHasItsLetter() {
    char[] m = EditFrame.editItemMnemonics();
    String[] n = EditFrame.editItemNames();
    assertEquals(n.length, m.length, "one mnemonic slot per entry");
    assertEquals('U', m[0]); // Undo
    assertEquals('R', m[1]); // Redo
    assertEquals(0, m[2]);   // the separator has none
    assertEquals('T', m[3]); // Cut
    assertEquals('C', m[4]); // Copy
    assertEquals('P', m[5]); // Paste
    assertEquals(0, m[6]);   // the separator has none
    assertEquals('A', m[7]); // Select All
  }

  @Test public void theMnemonicLettersAreUnique() {
    Set<Character> seen = new HashSet<>();
    for (char c : EditFrame.editItemMnemonics()) {
      if (c == 0) continue;
      assertTrue(seen.add(c), "duplicate mnemonic '" + c + "'");
    }
  }
}
