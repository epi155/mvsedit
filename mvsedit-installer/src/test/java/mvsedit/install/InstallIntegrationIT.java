package mvsedit.install;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InstallIntegrationIT {
  @Test
  void installAndUninstall(@TempDir Path tmp) throws Exception {
    Path home = tmp.resolve("home");
    Files.createDirectories(home);
    String oldHome = System.getProperty("user.home");
    System.setProperty("user.home", home.toString());
    try {
      Path installDir = tmp.resolve("install");
      Files.createDirectories(installDir);
      Path old1 = installDir.resolve("mvsedit-clone-1.0.0-B1-SNAPSHOT.jar");
      Path old2 = installDir.resolve("mvsedit-clone-1.0.0-B1.jar");
      Path keep = installDir.resolve("user-note.txt");
      Files.writeString(old1, "old");
      Files.writeString(old2, "old");
      Files.writeString(keep, "keep me");
      Installer.run(new String[]{"--dir", installDir.toString(), "--yes", "--console"});
      assertTrue(Files.exists(installDir.resolve("mvsedit-clone-1.0.0-B2-SNAPSHOT.jar")));
      // le versioni precedenti non restano accanto alla nuova; gli altri file si'
      assertFalse(Files.exists(old1), "vecchio jar B1-SNAPSHOT rimosso");
      assertFalse(Files.exists(old2), "vecchio jar B1 rimosso");
      assertTrue(Files.exists(keep), "i file dell'utente restano");
      assertTrue(Files.exists(installDir.resolve("ispf-e-128.png")));
      Path script = home.resolve(".local/bin/mvsedit");
      assertTrue(Files.exists(script));
      assertTrue(script.toFile().canExecute());
      assertTrue(Files.exists(home.resolve(".local/share/applications/mvsedit.desktop")));
      String desktop = Files.readString(home.resolve(".local/share/applications/mvsedit.desktop"));
      assertTrue(desktop.contains("Name=ISPF Edit\n"), desktop);
      assertTrue(desktop.contains("Comment=ISPF/PDF Editor\n"), desktop);
      assertTrue(desktop.contains("Exec=" + script + " %F\n"), desktop);
      assertTrue(Files.exists(home.resolve(".local/share/icons/hicolor/128x128/apps/ispf-e-128.png")));
      Path mimeXml = home.resolve(".local/share/mime/packages/mvsedit.xml");
      assertTrue(Files.exists(mimeXml));
      String mime = Files.readString(mimeXml);
      for (String ext : new String[] {"cbl", "cob", "rexx", "jcl", "bms"})
        assertTrue(mime.contains("<glob pattern=\"*." + ext + "\"/>"), mime);
      String mimeapps = Files.readString(home.resolve(".local/share/applications/mimeapps.list"));
      for (String type : new String[] {"text/x-cobol", "text/x-rexx", "text/x-jcl", "text/x-bms"})
        assertTrue(mimeapps.contains(type + "=mvsedit.desktop"), mimeapps);
      assertTrue(Files.exists(installDir.resolve("install.properties")));

      // uninstall: solo i file dell'installazione spariscono; il file
      // dell'utente resta, quindi la cartella non viene cancellata
      Installer.run(new String[]{"--dir", installDir.toString(), "--yes", "--console", "--uninstall"});
      assertTrue(Files.exists(keep), "il file dell'utente non va toccato");
      assertFalse(Files.exists(installDir.resolve("mvsedit-clone-1.0.0-B2-SNAPSHOT.jar")));
      assertFalse(Files.exists(installDir.resolve("ispf-e-128.png")));
      assertFalse(Files.exists(installDir.resolve("install.properties")));
      assertFalse(Files.exists(script));
      assertFalse(Files.exists(home.resolve(".local/share/applications/mvsedit.desktop")));
    } finally {
      System.setProperty("user.home", oldHome);
    }
  }
}
