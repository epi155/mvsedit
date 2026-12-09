package mvsedit.io;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** A text row must never contain a line terminator: the save adds exactly one. */
public class TextRowsTest {
  @Test public void detectsLfAndCr() {
    assertTrue(TextRows.hasLineBreak("a\nb"));
    assertTrue(TextRows.hasLineBreak("a\rb"));
    assertTrue(TextRows.hasLineBreak("\n"));
    assertTrue(TextRows.hasLineBreak("\r"));
    assertFalse(TextRows.hasLineBreak("plain"));
    assertFalse(TextRows.hasLineBreak(""));
    assertFalse(TextRows.hasLineBreak(null));
  }

  @Test public void theRefusalNamesTheRow() {
    IOException e = assertThrows(IOException.class, () -> TextRows.check("a\nb", 3));
    assertTrue(e.getMessage().contains("line 3"), e.getMessage());
    assertTrue(e.getMessage().contains("embedded line break"), e.getMessage());
  }

  @Test public void aPlainRowIsAccepted() throws Exception {
    TextRows.check("plain", 1);
    TextRows.check(null, 2);
  }
}
