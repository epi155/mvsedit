package mvsedit.install;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ScriptWriter {
  private ScriptWriter() {}

  public static String renderBash(Path jarPath) {
    return "#!/bin/sh\nexec java -jar \"" + jarPath + "\" \"$@\"\n";
  }

  public static String renderBat(Path jarPath) {
    // javaw has no console and `start` detaches it, so cmd exits at once: with
    // a plain `java -jar` the .bat (always run by cmd.exe) kept a console
    // window open for the whole editor session. The empty "" is the window
    // title `start` expects before the command.
    return "@echo off\r\nstart \"\" javaw -jar \"" + jarPath + "\" %*\r\n";
  }

  public static void write(Os os, Path scriptPath, Path jarPath) throws IOException {
    String content = os.isWindows() ? renderBat(jarPath) : renderBash(jarPath);
    if (scriptPath.getParent() != null) Files.createDirectories(scriptPath.getParent());
    Files.writeString(scriptPath, content, StandardCharsets.UTF_8);
    if (!os.isWindows()) {
      File f = scriptPath.toFile();
      f.setExecutable(true, false);
      f.setReadable(true, false);
      f.setWritable(true, false);
    }
  }
}
