package mvsedit.view;

import mvsedit.highlight.Language;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.awt.event.MouseEvent;

import static org.junit.jupiter.api.Assertions.*;

/** Double click on a data cell selects the word under the cursor. */
public class DoubleClickTest {
  private static final String TEXT = "HELLO W-DT-OGGI-MM X";

  private static EditPanel panel(Language lang) {
    Buffer b = new Buffer();
    b.getLines().add(new Line(TEXT));
    EditPanel p = new EditPanel(b);
    p.setLanguage(lang);
    p.setSize(1200, 600);
    p.doLayout();
    return p;
  }

  private static void click(EditPanel p, int col, int count) {
    int cw = Math.max(1, p.cellWidth());
    int ch = Math.max(1, p.cellHeight());
    int x = ScreenGrid.screenCol(col) * cw + cw / 2;
    int y = ch + ch / 2; // the Top marker row sits above the first data line
    long now = System.currentTimeMillis();
    p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_PRESSED, now, 0, x, y, count, false,
        MouseEvent.BUTTON1));
    p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_RELEASED, now, 0, x, y, count, false,
        MouseEvent.BUTTON1));
  }

  @Test public void doubleClickOnACobolNameSelectsTheHyphensToo() {
    EditPanel p = panel(Language.COBOL);
    try {
      click(p, 8, 2); // inside W-DT-OGGI-MM (cols 6..17)
      assertNotNull(p.getSelection());
      assertArrayEquals(new int[] {0, 6, 0, 17}, p.getSelection().normalized());
      assertEquals(6, p.getGridCol(), "the cursor goes to the start of the word");
      assertFalse(p.isInPrefix());
    } finally { p.stopBlink(); }
  }

  @Test public void doubleClickWithTheLanguageOffSplitsAtTheHyphen() {
    EditPanel p = panel(Language.NONE);
    try {
      click(p, 8, 2); // inside DT
      assertNotNull(p.getSelection());
      assertArrayEquals(new int[] {0, 8, 0, 9}, p.getSelection().normalized());
    } finally { p.stopBlink(); }
  }

  @Test public void doubleClickOnAJavaIdentifierKeepsTheDollar() {
    Buffer b = new Buffer();
    b.getLines().add(new Line("a$b = 1"));
    EditPanel p = new EditPanel(b);
    try {
      p.setLanguage(Language.JAVA);
      p.setSize(1200, 600);
      p.doLayout();
      click(p, 1, 2);
      assertNotNull(p.getSelection());
      assertArrayEquals(new int[] {0, 0, 0, 2}, p.getSelection().normalized());
    } finally { p.stopBlink(); }
  }

  @Test public void singleClickDoesNotSelect() {
    EditPanel p = panel(Language.COBOL);
    try {
      click(p, 8, 1);
      assertNull(p.getSelection());
      assertEquals(8, p.getGridCol());
    } finally { p.stopBlink(); }
  }

  @Test public void doubleClickOnABlankSelectsNothing() {
    EditPanel p = panel(Language.COBOL);
    try {
      click(p, 5, 2); // the blank between HELLO and the name
      assertNull(p.getSelection());
    } finally { p.stopBlink(); }
  }

  @Test public void aPlainClickAfterTheWordDropsTheSelection() {
    EditPanel p = panel(Language.COBOL);
    try {
      click(p, 8, 2);
      assertNotNull(p.getSelection());
      click(p, 2, 1); // inside HELLO
      assertNull(p.getSelection());
      assertEquals(2, p.getGridCol());
    } finally { p.stopBlink(); }
  }

  @Test public void doubleClickPastTheTextSelectsNothing() {
    EditPanel p = panel(Language.NONE);
    try {
      click(p, 25, 2); // the line is 20 chars long
      assertNull(p.getSelection());
    } finally { p.stopBlink(); }
  }
}
