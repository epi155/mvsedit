package mvsedit.install;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lo script PowerShell e i percorsi dello shortcut del menu Start sono puri:
 * qui si fissano le stringhe, senza eseguire nulla (i test girano su Linux).
 */
class StartMenuShortcutTest {
  @Test void scriptTargetsJavawWithTheJarAndTheIcon() {
    Path lnk = Paths.get("C:\\Users\\U\\AppData\\Roaming\\Microsoft\\Windows\\Start Menu\\Programs\\ISPF Edit.lnk");
    Path javaw = Paths.get("C:\\Java\\bin\\javaw.exe");
    Path jar = Paths.get("C:\\Users\\U\\AppData\\Local\\mvsedit\\mvsedit-clone-1.0.0-B2-SNAPSHOT.jar");
    Path dir = Paths.get("C:\\Users\\U\\AppData\\Local\\mvsedit");
    Path ico = dir.resolve("ispf-e-128.ico");

    String s = StartMenuShortcut.render(lnk, javaw, "-jar \"" + jar + "\"", dir, ico);
    assertTrue(s.contains("CreateShortcut('" + lnk + "')"), s);
    assertTrue(s.contains("$s.TargetPath = '" + javaw + "'"), s);
    assertTrue(s.contains("$s.Arguments = '-jar \"" + jar + "\"'"), s);
    assertTrue(s.contains("$s.WorkingDirectory = '" + dir + "'"), s);
    assertTrue(s.contains("$s.IconLocation = '" + ico + ",0'"), s);
    assertTrue(s.contains("$s.Description = '" + StartMenuShortcut.DESCRIPTION + "'"), s);
    assertTrue(s.trim().endsWith("$s.Save()"), s);
  }

  @Test void psQuoteKeepsEverythingLiteralAndDoublesApostrophes() {
    assertEquals("'C:\\dir with space\\x'", StartMenuShortcut.psQuote("C:\\dir with space\\x"));
    assertEquals("'it''s'", StartMenuShortcut.psQuote("it's"));
    assertEquals("'$a & b'", StartMenuShortcut.psQuote("$a & b"));
  }

  @Test void javawComesFromTheJavaHomeOnlyWhenItExists() throws Exception {
    Path home = Files.createTempDirectory("mvsedit-javaw");
    assertNull(StartMenuShortcut.javawExecutable(home));
    Path bin = Files.createDirectories(home.resolve("bin"));
    Files.createFile(bin.resolve("javaw.exe"));
    assertEquals(bin.resolve("javaw.exe"), StartMenuShortcut.javawExecutable(home));
    assertNull(StartMenuShortcut.javawExecutable(null));
    assertNull(StartMenuShortcut.javawExecutable(Paths.get("")));
  }
}
