package mvsedit.control;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Dialog start directory: current file's dir -> user home -> JVM working dir. */
public class StartDirTest {
  @TempDir Path tmp;

  @Test public void currentFileDirectoryWins() throws Exception {
    Path work = Files.createDirectories(tmp.resolve("work"));
    assertEquals(work.toString(), StartDir.resolve(work.resolve("prog.cbl"), "/home/nobody", "/cwd"));
  }

  @Test public void homeWhenThereIsNoFileYet() throws Exception {
    Path home = Files.createDirectories(tmp.resolve("home"));
    assertEquals(home.toString(), StartDir.resolve(null, home.toString(), "/cwd"));
  }

  @Test public void homeWhenTheFilesDirectoryIsGone() throws Exception {
    Path home = Files.createDirectories(tmp.resolve("home"));
    Path gone = tmp.resolve("deleted"); // never created: open dir removed meanwhile
    assertEquals(home.toString(), StartDir.resolve(gone.resolve("old.txt"), home.toString(), "/cwd"));
  }

  @Test public void homeWhenTheParentIsNotADirectory() throws Exception {
    // the shape of the pre-fix default launch: parent of the path is the jar FILE
    Path home = Files.createDirectories(tmp.resolve("home"));
    Path jar = tmp.resolve("app.jar");
    Files.writeString(jar, "zip");
    assertEquals(home.toString(), StartDir.resolve(jar.resolve("sample.txt"), home.toString(), "/cwd"));
  }

  @Test public void fileInCwdStartsTheDialogInCwd() {
    // a file opened from the working directory keeps its dialogs there (parent exists)
    String cwd = Path.of("").toAbsolutePath().toString();
    assertEquals(cwd, StartDir.resolve(Path.of("somefile.txt"), "/home/nobody", "/cwd"));
  }

  @Test public void cwdWhenTheHomeIsUnusable() {
    assertEquals("/cwd", StartDir.resolve(null, tmp.resolve("no-home").toString(), "/cwd"));
  }

  @Test public void dotWhenNothingIsUsable() {
    assertEquals(".", StartDir.resolve(null, null, null));
    assertEquals(".", StartDir.resolve(null, "", ""));
    assertEquals(".", StartDir.resolve(null, null, ""));
    // an unusable (unencodable) home never breaks the dialog
    assertEquals(".", StartDir.resolve(null, "\u0000bad", null));
  }
}
