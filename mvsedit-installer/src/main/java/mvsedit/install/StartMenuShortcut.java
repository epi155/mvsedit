package mvsedit.install;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * La voce <b>ISPF Edit</b> nel menu Start di Windows (Windows only).
 *
 * <p>Windows non "scopre" le applicazioni: senza uno shortcut nel menu Start
 * l'unica cosa che la ricerca trova e' il {@code mvsedit.bat} nel {@code PATH},
 * cioe' un comando da terminale senza icona. Lo shortcut invece e' una voce
 * applicazione con nome e icona.
 *
 * <p>Il target e' {@code javaw.exe} del JRE in esecuzione (niente console,
 * niente dipendenza dal {@code PATH}); se non esiste si ripiega sul launcher
 * {@code mvsedit.bat}. Il file {@code .lnk} si crea con PowerShell e
 * {@code WScript.Shell} (presente su Windows 10/11): il testo dello script e'
 * puro e testabile headless, l'esecuzione no.
 */
public final class StartMenuShortcut {
  /** Descrizione mostrata nei tooltip e nelle proprieta' dello shortcut. */
  public static final String DESCRIPTION = "ISPF/PDF Editor";

  private StartMenuShortcut() {}

  /** Crea lo shortcut del menu Start; la cartella viene creata se manca. */
  public static void create(InstallLayout L) throws IOException, InterruptedException {
    if (L.startMenuShortcut == null || L.startMenuDir == null) return;
    Files.createDirectories(L.startMenuDir);

    Path javaw = javawExecutable(Paths.get(System.getProperty("java.home", "")));
    Path target = javaw != null ? javaw : L.scriptPath;
    String arguments = javaw != null ? "-jar \"" + L.appJarPath + "\"" : "";

    String script = render(L.startMenuShortcut, target, arguments, L.installDir, L.iconIcoPath);
    Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
        "-Command", script).redirectErrorStream(true).start();
    StringBuilder out = new StringBuilder();
    try (BufferedReader r = new BufferedReader(
        new InputStreamReader(p.getInputStream(), Charset.defaultCharset()))) {
      String line;
      while ((line = r.readLine()) != null) out.append(line).append('\n');
    }
    int code = p.waitFor();
    if (code != 0)
      throw new IOException("PowerShell failed (" + code + "): "
          + (out.length() == 0 ? "no output" : out.toString().trim()));
  }

  /**
   * {@code <java.home>\bin\javaw.exe} quando esiste, altrimenti {@code null}.
   * Separato e testabile: un JRE senza {@code javaw.exe} fa ripiegare sul
   * launcher {@code .bat}.
   */
  static Path javawExecutable(Path javaHome) {
    if (javaHome == null || javaHome.toString().isEmpty()) return null;
    Path p = javaHome.resolve("bin").resolve("javaw.exe");
    return Files.isRegularFile(p) ? p : null;
  }

  /** Lo script PowerShell che crea lo shortcut (puro: nessun side effect). */
  static String render(Path lnk, Path target, String arguments, Path workingDir, Path icon) {
    return "$s = (New-Object -ComObject WScript.Shell).CreateShortcut(" + psQuote(lnk.toString()) + ")\n"
        + "$s.TargetPath = " + psQuote(target.toString()) + "\n"
        + "$s.Arguments = " + psQuote(arguments) + "\n"
        + "$s.WorkingDirectory = " + psQuote(workingDir.toString()) + "\n"
        + "$s.IconLocation = " + psQuote(icon.toString() + ",0") + "\n"
        + "$s.Description = " + psQuote(DESCRIPTION) + "\n"
        + "$s.WindowStyle = 1\n"
        + "$s.Save()\n";
  }

  /**
   * Stringa PowerShell fra apici singoli: al suo interno tutto e' letterale
   * tranne l'apice, che si raddoppia. E' il motivo per cui i percorsi Windows
   * (che possono contenere spazi, {@code &}, {@code $}, ...) non hanno bisogno
   * di altre escape.
   */
  static String psQuote(String s) {
    return "'" + s.replace("'", "''") + "'";
  }
}
