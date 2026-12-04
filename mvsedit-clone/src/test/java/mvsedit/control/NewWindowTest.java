package mvsedit.control;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class NewWindowTest {
  @Test public void javaBinIsJavawOnWindows() {
    assertEquals("C:\\jdk\\bin\\javaw.exe", NewWindow.javaBin("C:\\jdk", true));
    assertEquals("/usr/lib/jvm/bin/java", NewWindow.javaBin("/usr/lib/jvm", false));
    // unknown home: rely on PATH
    assertEquals("javaw.exe", NewWindow.javaBin("", true));
    assertEquals("javaw.exe", NewWindow.javaBin(null, true));
    assertEquals("java", NewWindow.javaBin("", false));
  }

  @Test public void jarCommand() {
    List<String> c = NewWindow.commandFor("/opt/app/mvsedit-clone-1.0.0.jar",
        "/usr/lib/jvm/bin/java", "whatever", "/tmp/my file.cbl", null, null);
    assertNotNull(c);
    assertEquals(List.of("/usr/lib/jvm/bin/java", "-jar",
        "/opt/app/mvsedit-clone-1.0.0.jar", "/tmp/my file.cbl"), c);
  }

  @Test public void jarCommandWithCascade() {
    List<String> c = NewWindow.commandFor("/opt/app/mvsedit-clone-1.0.0.jar",
        "java", "whatever", "f.cbl", 100, 200);
    assertNotNull(c);
    assertEquals(List.of("java", "-jar", "/opt/app/mvsedit-clone-1.0.0.jar",
        "f.cbl", "--at", "100", "200"), c);
  }

  @Test public void classesCommand() {
    List<String> c = NewWindow.commandFor("/proj/target/classes",
        "java", "/proj/target/classes:/dep.jar", "f.cbl", null, null);
    assertNotNull(c);
    assertEquals(List.of("java", "-cp", "/proj/target/classes:/dep.jar", "mvsedit.App", "f.cbl"), c);
  }

  @Test public void unknownLayoutGivesNull() {
    assertNull(NewWindow.commandFor(null, "java", "cp", "f.cbl", null, null));
    assertNull(NewWindow.commandFor("", "java", "cp", "f.cbl", null, null));
    assertNull(NewWindow.commandFor("/proj/classes", "java", "", "f.cbl", null, null)); // no classpath
    assertNull(NewWindow.commandFor("/proj/classes", "java", "cp", null, null, null));
    assertNull(NewWindow.commandFor("/proj/classes", "java", "cp", "", null, null));
  }

  @Test public void emptyJarCommandHasNoFileArgument() {
    List<String> c = NewWindow.emptyCommandFor("/opt/app/mvsedit-clone-1.0.0.jar",
        "java", "whatever", 100, 200);
    assertNotNull(c);
    assertEquals(List.of("java", "-jar", "/opt/app/mvsedit-clone-1.0.0.jar",
        "--at", "100", "200"), c);
  }

  @Test public void emptyClassesCommand() {
    List<String> c = NewWindow.emptyCommandFor("/proj/target/classes",
        "java", "/proj/target/classes:/dep.jar", null, null);
    assertNotNull(c);
    assertEquals(List.of("java", "-cp", "/proj/target/classes:/dep.jar", "mvsedit.App"), c);
  }

  @Test public void emptyCommandUnknownLayoutGivesNull() {
    assertNull(NewWindow.emptyCommandFor(null, "java", "cp", null, null));
    assertNull(NewWindow.emptyCommandFor("", "java", "cp", null, null));
    assertNull(NewWindow.emptyCommandFor("/proj/classes", "java", "", null, null));
  }

  @Test public void spawnNullSafe() {
    assertNotNull(NewWindow.spawn(null, null, null)); // error text, never throws
  }

  @Test public void openGoesToTheCurrentWindowWhenItShowsNoFile() {
    // the argument-less launch: an empty terminal takes the file itself
    assertTrue(EditController.openInCurrentWindow(false, 0));
    // a window with a file (even an empty one) keeps it: the file goes to a new window
    assertFalse(EditController.openInCurrentWindow(true, 0));
    assertFalse(EditController.openInCurrentWindow(true, 12));
    // something was typed in the empty terminal: it is not thrown away
    assertFalse(EditController.openInCurrentWindow(false, 3));
  }

  @Test public void unsavedChangesNeverGetOverwritten() {
    // an empty window with pending edits keeps them: the file goes to a new window
    assertFalse(EditController.openInCurrentWindow(false, 0, true));
    assertTrue(EditController.openInCurrentWindow(false, 0, false));
    assertFalse(EditController.openInCurrentWindow(true, 0, false));
  }

  // ---- regola del tab sostituibile (EDIT/VIEW) ---------------------------

  @Test public void anEmptyCleanTabCanBeReplaced() {
    assertTrue(EditController.replaceableTab(new Buffer(), null));
    // una singola riga vuota non e' contenuto digitato
    Buffer oneEmpty = new Buffer();
    oneEmpty.getLines().add(new Line(""));
    assertTrue(EditController.replaceableTab(oneEmpty, null));
  }

  @Test public void aTabWithTextOrAFileIsNotReplaced() {
    Buffer text = new Buffer();
    text.getLines().add(new Line("hello"));
    assertFalse(EditController.replaceableTab(text, null));

    // una riga di spazi e' contenuto digitato, non una riga vuota
    Buffer spaces = new Buffer();
    spaces.getLines().add(new Line("   "));
    assertFalse(EditController.replaceableTab(spaces, null));

    // un tab con un file resta com'e', anche se il buffer e' vuoto
    assertFalse(EditController.replaceableTab(new Buffer(), Path.of("/tmp/f.txt")));

    // una modifica non salvata non si butta via
    Buffer dirty = new Buffer();
    dirty.touch();
    assertFalse(EditController.replaceableTab(dirty, null));
  }
}
