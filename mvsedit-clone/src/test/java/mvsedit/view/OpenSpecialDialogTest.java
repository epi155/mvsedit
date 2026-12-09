package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Scelta del file in <i>Open Special</i>: il nome digitato o incollato nel
 * campo "File Name" deve vincere sulla selezione dell'elenco, come fa il
 * pulsante standard del {@code JFileChooser}.
 */
public class OpenSpecialDialogTest {

  @Test public void typedNameWinsOverTheListSelection() {
    File dir = new File("/tmp/work");
    assertEquals(new File("/tmp/work/foo.txt"),
        OpenSpecialDialog.chosenFile(dir, "foo.txt", new File("/tmp/work/other.txt")));
  }

  @Test public void blankTypedNameFallsBackToTheSelection() {
    File dir = new File("/tmp/work");
    File selected = new File("/tmp/work/other.txt");
    assertSame(selected, OpenSpecialDialog.chosenFile(dir, "", selected));
    assertSame(selected, OpenSpecialDialog.chosenFile(dir, "   ", selected));
    assertSame(selected, OpenSpecialDialog.chosenFile(dir, null, selected));
  }

  @Test public void noSelectionAndNoTextIsNull() {
    assertNull(OpenSpecialDialog.chosenFile(new File("/tmp/work"), "", null));
  }

  @Test public void absoluteTypedNameIgnoresTheCurrentDirectory() {
    assertEquals(new File("/tmp/elsewhere/foo.txt"),
        OpenSpecialDialog.chosenFile(new File("/tmp/work"), "/tmp/elsewhere/foo.txt", null));
  }

  @Test public void surroundingBlanksAreIgnored() {
    assertEquals(new File("/tmp/work/foo.txt"),
        OpenSpecialDialog.chosenFile(new File("/tmp/work"), "  foo.txt  ", null));
  }

  @Test public void typedSubdirectoryStaysRelativeToTheCurrentDirectory() {
    assertEquals(new File(new File("/tmp/work"), "sub/foo.txt"),
        OpenSpecialDialog.chosenFile(new File("/tmp/work"), "sub/foo.txt", null));
  }

  @Test public void homeShorthandExpandsOnUnix() {
    assumeTrue(File.separatorChar == '/');
    String home = System.getProperty("user.home");
    assertEquals(new File(home, "foo.txt"),
        OpenSpecialDialog.chosenFile(new File("/tmp/work"), "~/foo.txt", null));
    assertEquals(new File(home), OpenSpecialDialog.chosenFile(new File("/tmp/work"), "~", null));
  }
}
